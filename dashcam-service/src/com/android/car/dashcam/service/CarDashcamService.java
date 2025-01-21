/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.car.dashcam.service;

import static com.android.car.dashcam.service.CarDashcamService.InitState.ERROR;
import static com.android.car.dashcam.service.CarDashcamService.InitState.INITED;
import static com.android.car.dashcam.service.CarDashcamService.InitState.INITING;
import static com.android.car.dashcam.service.CarDashcamService.InitState.UN_INIT;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.car.Car;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.hardware.camera2.CameraManager;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.IntDef;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.android.car.dashcam.recording.IRecordingStateListener;
import com.android.car.dashcam.recording.RecordingOrchestrator;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.recording.RecordingStateListener;
import com.android.car.dashcam.source.SensorGroup;
import com.android.car.dashcam.source.data.SensorManagerDataGroup;
import com.android.car.dashcam.source.data.VHALSensorDataGroup;
import com.android.car.dashcam.source.frame.Camera2SensorFrameGroup;
import com.android.car.dashcam.source.frame.EVSSensorFrameGroup;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Facade service that binds to Stream, Recording, and Trigger services and hands off their
 * bindings to CarDashcamManager.
 *
 * @hide
 */
public final class CarDashcamService extends Service {

    private static final String TAG = CarDashcamService.class.getSimpleName();
    private static final String ACTION_RECORDING_TRIGGERED =
            "com.android.car.dashcam.app.ACTION_RECORDING_TRIGGERED";
    private int mNotificationId = 1;
    private static final String NOTIFICATION_CHANNEL_ID_HIGH = "android.car.dashcam.service.high";
    private static final String NOTIFICATION_CHANNEL_ID_LOW = "android.car.dashcam.service.low";
    private static final String NOTIFICATION_CHANNEL_NAME = "Dashcam";
    public static final String CATEGORY_CAR_WARNING = "car_warning";
    public static final String CATEGORY_CAR_INFORMATION = "car_information";
    private String mClientAppPackage;
    private IRecorderModule mRecorderModule;
    private IStreamModule mStreamModule;
    private ITriggerModule mTriggerModule;
    List<SensorGroup> mFrameSensorGroups;
    List<SensorGroup> mDataSensorGroups;

    @IntDef(value = {UN_INIT, INITING, INITED, ERROR})
    public @interface InitState {
        int ERROR = -1;
        int UN_INIT = 0;
        int INITING = 1;
        int INITED = 2;
    }

    @InitState
    private static int sInitStateStreamService = UN_INIT;
    @InitState
    private static int sInitStateRecorderService = UN_INIT;
    @InitState
    private static int sInitStateTriggerService = UN_INIT;
    @InitState
    private static int sInitStateCar = UN_INIT;
    private static boolean sIsForeground = false;
    private Car mCar;
    private NotificationManager mNotificationManager;
    private RecordingState mCurrentRecordingState = new RecordingState(-1, -1, -1, null,
            RecordingState.STATE_UNAVAILABLE);

    private CarDashcamServiceApi1 mCarDashcamServiceApi;

    public CarDashcamService() {
        super();
    }

    @Override
    public void onCreate() {
        Thread currentThread = Thread.currentThread();
        currentThread.setPriority(Thread.MAX_PRIORITY);
        createNotificationChannel();
        startForeground();
        initCar();
    }

    @Override
    public IBinder onBind(Intent intent) {
        Log.d(TAG, "onBind called with action: " + intent.getAction());

        /*
         * We will return null binding when we are initializing.
         * Client will need to reconnect after unbindService to clear cached null bind and
         * bindService again to get real binder.
         *
         * If this is too hard to sync properly on the client side, we can return a messenger
         * immediately and send the binders once they are ready. But since DashcamManager is the
         * only client, it's easy for us to handle retrying when we get a null binder.
         */
        if (!isInit()) {
            Log.d(TAG, "onBind before modules are initialized()");
            return null;
        }

        return (IBinder) mCarDashcamServiceApi;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    private void startForeground() {

        if (sIsForeground) {
            return;
        }

        Notification notification = new NotificationCompat
                .Builder(getBaseContext(), NOTIFICATION_CHANNEL_ID_LOW)
                .setSmallIcon(R.drawable.ic_camera)
                .setContentTitle(
                        getResources().getString(R.string.notification_start_service_title))
                .setContentText(getResources().getString(R.string.notification_start_service_text))
                .build();

        startForeground(mNotificationId++, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);

        sIsForeground = true;
    }

    private boolean isIniting() {
        return sInitStateRecorderService == INITING || sInitStateStreamService == INITING
                || sInitStateTriggerService == INITING;
    }

    private boolean isInit() {
        return sInitStateRecorderService == INITED && sInitStateStreamService == INITED
                && sInitStateTriggerService == INITED && sInitStateCar == INITED;
    }

    private void initSources(Car car) {
        //TODO: Dynamically build these from Stream Service
        mFrameSensorGroups = new ArrayList<>();
        if (this.getResources().getBoolean(R.bool.evs_enabled)) {
            mFrameSensorGroups.add(new EVSSensorFrameGroup(car));
        }
        if (this.getResources().getBoolean(R.bool.camera2_enabled)) {
            mFrameSensorGroups.add(
                    new Camera2SensorFrameGroup(this.getSystemService(CameraManager.class)));
        }
        mDataSensorGroups = new ArrayList<>();
        if (this.getResources().getBoolean(R.bool.vhal_enabled)) {
            mDataSensorGroups.add(new VHALSensorDataGroup(mCar));
        }
        if (this.getResources().getBoolean(R.bool.sensor_manager_enabled)) {
            mDataSensorGroups.add(new SensorManagerDataGroup(this));
        }
    }

    private void initCar() {
        if (sInitStateCar == INITED || sInitStateCar == INITING) {
            return;
        }

        sInitStateCar = INITING;
        Car.createCar(this, null, Car.CAR_WAIT_TIMEOUT_WAIT_FOREVER, (Car car, boolean ready) -> {
            if (ready) {
                Log.d(TAG, "Car Ready!");
                mCar = car;
                Objects.requireNonNull(mCar);
                // Car service is ready we can make calls to property manager and evs
                sInitStateCar = INITED;

                if (!isInit() && !isIniting()) {
                    initModules();
                } else {
                    Log.i(TAG, "createCar callback ready but already initializing");
                }

            } else {
                if (isInit()) {
                    Log.w(TAG, "createCar callback not ready but already initialized, "
                            + "most likely car service has died.");
                }
            }
        });
    }

    private void initModules() {
        Log.d(TAG, "initModules");
        if (isInit() || isIniting()) return;

        mClientAppPackage =
                Objects.requireNonNull(ComponentName.unflattenFromString(
                        getResources().getString(R.string.default_app_component))).getPackageName();

        Log.d(TAG, "initSources");
        initSources(mCar);

        String streamComponentName = getResources().getString(R.string.streaming_module);
        sInitStateStreamService = INITING;
        Log.d(TAG, "init Stream module");

        mStreamModule = instantiateModule(streamComponentName);
        if (mStreamModule == null) {
            Log.e(TAG, "Stream module failed to instantiate, using default");
            sInitStateStreamService = ERROR;
            mStreamModule = new StreamModule();
        }
        int streamResult = mStreamModule.init(this, mFrameSensorGroups);
        if (streamResult >= 0) sInitStateStreamService = INITED;
        //TODO recover from failed init.

        String recordingComponentName = getResources().getString(R.string.recording_module);
        sInitStateRecorderService = INITING;
        Log.d(TAG, "init recording module");

        mRecorderModule = instantiateModule(recordingComponentName);
        if (mRecorderModule == null) {
            Log.e(TAG, "Recording module failed to instantiate, using default");
            mRecorderModule = new RecorderModule();
        }
        RecordingOrchestrator recordingOrchestrator = new RecordingOrchestrator(this,
                mFrameSensorGroups, mStreamModule);
        recordingOrchestrator.init();

        int recordingResult = mRecorderModule.init(this, recordingOrchestrator,
                mClientAppPackage);
        mRecorderModule.addRecordingStateListener(
                (IRecordingStateListener) new RecordingStateListener() {
                    @Override
                    public void onStateUpdate(RecordingState state) {
                        if (state.equals(mCurrentRecordingState)) {
                            return;
                        }
                        mCurrentRecordingState = state;
                        updateNotification(state);
                    }
                });

        if (recordingResult >= 0) sInitStateRecorderService = INITED;
        //TODO recover from failed init.

        String triggerComponentName = getResources().getString(R.string.trigger_module);
        sInitStateTriggerService = INITING;
        Log.d(TAG, "init trigger module");

        mTriggerModule = instantiateModule(triggerComponentName);
        if (mTriggerModule == null) {
            Log.e(TAG, "Trigger module failed to instantiate, using default");
            mTriggerModule = new TriggerModule();
        }

        int triggerResult = mTriggerModule.init(this, mRecorderModule, mDataSensorGroups,
                mClientAppPackage);
        if (triggerResult >= 0) sInitStateTriggerService = INITED;
        //TODO recover from failed init.

        mCarDashcamServiceApi = new CarDashcamServiceApi1(getBaseContext(), mRecorderModule,
                mStreamModule, mTriggerModule);
    }

    private void createNotificationChannel() {
        CharSequence name = NOTIFICATION_CHANNEL_NAME;
        String description = String.valueOf(name);
        int importanceHigh = NotificationManager.IMPORTANCE_HIGH;
        int importanceMin = NotificationManager.IMPORTANCE_MIN;


        mNotificationManager = getSystemService(NotificationManager.class);

        //High importance channel for recording.
        NotificationChannel channel = new NotificationChannel(NOTIFICATION_CHANNEL_ID_HIGH, name,
                importanceHigh);
        channel.setDescription(description);
        mNotificationManager.createNotificationChannel(channel);

        //Low importance channel for status.
        channel = new NotificationChannel(NOTIFICATION_CHANNEL_ID_LOW, name,
                importanceMin);
        channel.setDescription(description);
        mNotificationManager.createNotificationChannel(channel);
    }

    private void updateNotification(RecordingState state) {

        String newTitle = getResources().getString(R.string.notification_default_title);
        String newText = getResources().getString(R.string.notification_ready_text);
        String channelId = NOTIFICATION_CHANNEL_ID_LOW;
        String category = CATEGORY_CAR_INFORMATION;

        switch (state.getState()) {
            case RecordingState.STATE_ACCESSED:
            case RecordingState.STATE_READY:
                break;
            case RecordingState.STATE_RECORDING:
                newTitle = getResources().getString(R.string.notification_recording_started_title);
                newText = getResources().getString(R.string.notification_recording_started_text,
                        state.getTrigger().getDescription());
                channelId = NOTIFICATION_CHANNEL_ID_HIGH;
                category = CATEGORY_CAR_WARNING;
                break;
            case RecordingState.STATE_FINISHED:
                newTitle = getResources().getString(R.string.notification_recording_complete_title);
                newText = getResources().getString(R.string.notification_recording_complete_text);
                break;
            case RecordingState.STATE_ERROR:
            case RecordingState.STATE_UNAVAILABLE:
                newTitle = getResources().getString(R.string.notification_error_title);
                newText = getResources().getString(R.string.notification_error_text);
                category = CATEGORY_CAR_WARNING;
                break;
        }

        PendingIntent pendingIntent = createPendingIntent(this);

        Notification notification = new NotificationCompat
                .Builder(getBaseContext(), channelId)
                .setSmallIcon(R.drawable.ic_camera)
                .setContentTitle(newTitle)
                .setContentText(newText)
                .setTicker(newTitle)
                .setOngoing(state.getState() == RecordingState.STATE_RECORDING)
                .setAutoCancel(state.getState() != RecordingState.STATE_RECORDING)
                .setContentInfo(NOTIFICATION_CHANNEL_NAME)
                .setCategory(category)
                .setContentIntent(pendingIntent)
                .build();

        //Remove all previous notifications - we only hit this method if new status.
        mNotificationManager.cancelAll();

        mNotificationManager.notify(mNotificationId++, notification);
    }

    private PendingIntent createPendingIntent(Context context) {
        ComponentName componentName = ComponentName.unflattenFromString(
                context.getString(R.string.default_app_component));

        if (componentName == null) return null;

        Intent intent = new Intent();
        intent.setPackage(componentName.getPackageName());
        intent.setAction(ACTION_RECORDING_TRIGGERED);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mCar != null) {
            mCar.disconnect();
        }
    }

    private boolean isValidServiceComponentName(Context context, String componentName) {
        PackageManager packageManager = context.getPackageManager();
        Intent intent = new Intent();
        intent.setComponent(ComponentName.unflattenFromString(componentName));
        List<ResolveInfo> resolveInfo = packageManager.queryIntentServices(intent, 0);
        return !resolveInfo.isEmpty();
    }

    private boolean isValidComponentName(@Nullable ComponentName componentName) {
        if (componentName == null) return false;

        try {
            Class.forName(componentName.getClassName());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private <T> T instantiateModule(String componentNameString) {
        try {
            ComponentName componentName = ComponentName.unflattenFromString(componentNameString);

            if (componentName == null) {
                Log.e(TAG, "instantiateModule componentName null");
                return null;
            }


            if (!isValidComponentName(componentName)) {
                Log.e(TAG, "instantiateModule invalid component name" + componentNameString);
                return null;
            }

            Class<T> clazz = (Class<T>) Class.forName(componentName.getClassName());
            Constructor<T> constructor = clazz.getConstructor();
            return constructor.newInstance();
        } catch (ClassNotFoundException
                 | NoSuchMethodException | InstantiationException
                 | IllegalAccessException | InvocationTargetException e) {
            Log.e(TAG, "instantiateModule failed default constructor");
            return null;
        }
    }
}
