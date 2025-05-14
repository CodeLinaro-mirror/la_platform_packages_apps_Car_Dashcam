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
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.IntDef;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.android.car.dashcam.recording.IRecordingStateListener;
import com.android.car.dashcam.recording.RecordingStateListener;
import com.android.car.dashcam.recording.RecordingState;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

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
    private final int DASHCAM_STATUS_NOTIFICATION_ID = 80085;
    private final int DASHCAM_FOREGROUND_NOTIFICATION_ID = 80084;
    private static final String NOTIFICATION_CHANNEL_ID_HIGH = "android.car.dashcam.service.high";
    private static final String NOTIFICATION_CHANNEL_ID_LOW = "android.car.dashcam.service.low";
    private static final String NOTIFICATION_CHANNEL_NAME = "Dashcam";
    public static final String CATEGORY_CAR_WARNING = "car_warning";
    public static final String CATEGORY_CAR_INFORMATION = "car_information";
    private IStreamModule mStreamModule;
    private IRecorderModule mRecorderModule;
    private ITriggerModule mTriggerModule;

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
    private static CarDashcamServiceApi1 mCarDashcamServiceApi;

    private final IRecordingStateListener mRecordingStateListener = new RecordingStateListener() {
        private RecordingState mRecordingState;
        private RecordingState mErrorState;
        private RecordingState mUnavailableState;
        private final Map<String, RecordingState> mCameraStates = new ConcurrentHashMap<>();
        private int mCurrentAggregateNotificationState = RecordingState.STATE_UNAVAILABLE;

        private synchronized void updateAggregateNotificationState() {
            int newAggregateState = RecordingState.STATE_READY;
            boolean anyRecording = false;
            boolean anyError = false;
            boolean anyUnavailable = false;

            if (mCameraStates.isEmpty()) {
                newAggregateState = RecordingState.STATE_UNAVAILABLE;
            } else {
                for (RecordingState cameraState : mCameraStates.values()) {
                    if (cameraState.getState() == RecordingState.STATE_RECORDING) {
                        mRecordingState = cameraState;
                        anyRecording = true;
                        break;
                    }
                    if (cameraState.getState() == RecordingState.STATE_ERROR) {
                        mErrorState = cameraState;
                        anyError = true;
                    }
                    if (cameraState.getState() == RecordingState.STATE_UNAVAILABLE) {
                        mUnavailableState = cameraState;
                        anyUnavailable = true;
                    }
                }
            }

            if (anyRecording) {
                newAggregateState = RecordingState.STATE_RECORDING;
            } else if (anyError) {
                newAggregateState = RecordingState.STATE_ERROR;
            } else if (anyUnavailable && mCameraStates.values().stream().allMatch(
                    s -> s.getState() == RecordingState.STATE_UNAVAILABLE)) {
                newAggregateState = RecordingState.STATE_UNAVAILABLE;
            }

            if (newAggregateState != mCurrentAggregateNotificationState) {
                if (newAggregateState == RecordingState.STATE_RECORDING) {
                    updateNotification(mRecordingState);
                } else if (newAggregateState == RecordingState.STATE_ERROR) {
                    updateNotification(mErrorState);
                } else if (newAggregateState == RecordingState.STATE_UNAVAILABLE){
                    updateNotification(mUnavailableState);
                }
                mCurrentAggregateNotificationState = newAggregateState;
            }
        }

        @Override
        public void onStateUpdate(RecordingState newState) {
            if (newState == null || newState.getSensorId() == null) {
                return;
            }
            mCameraStates.put(newState.getSensorId(), newState);
            updateAggregateNotificationState();
        }
    };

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

        return mCarDashcamServiceApi;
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
                .setSmallIcon(R.drawable.ic_icon)
                .setContentTitle(
                        getResources().getString(R.string.notification_start_service_title))
                .setContentText(getResources().getString(R.string.notification_start_service_text))
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(DASHCAM_FOREGROUND_NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
        } else {
            startForeground(DASHCAM_FOREGROUND_NOTIFICATION_ID, notification);
        }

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
                    initModules(car);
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

    private void initModules(Car car) {
        Log.d(TAG, "initModules");
        if (isInit() || isIniting()) return;

        String mClientAppPackage = Objects.requireNonNull(ComponentName.unflattenFromString(
                getResources().getString(R.string.default_app_component))).getPackageName();

        String streamComponentName = getResources().getString(R.string.streaming_module);
        sInitStateStreamService = INITING;
        Log.d(TAG, "init Stream module");

        mStreamModule = instantiateModule(streamComponentName);
        if (mStreamModule == null) {
            Log.e(TAG, "Stream module failed to instantiate, using default");
            sInitStateStreamService = ERROR;
            mStreamModule = new StreamModule();
        }
        int streamResult = mStreamModule.init(this, car);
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

        int recordingResult = mRecorderModule.init(this, mStreamModule, mClientAppPackage);
        if (recordingResult >= 0) sInitStateRecorderService = INITED;
        //TODO recover from failed init.
        mRecorderModule.addRecordingStateListener(mRecordingStateListener);

        String triggerComponentName = getResources().getString(R.string.trigger_module);
        sInitStateTriggerService = INITING;
        Log.d(TAG, "init trigger module");

        mTriggerModule = instantiateModule(triggerComponentName);
        if (mTriggerModule == null) {
            Log.e(TAG, "Trigger module failed to instantiate, using default");
            mTriggerModule = new TriggerModule();
        }

        int triggerResult = mTriggerModule.init(this, car, mRecorderModule, mClientAppPackage);
        if (triggerResult >= 0) sInitStateTriggerService = INITED;
        //TODO recover from failed init.

        mCarDashcamServiceApi = new CarDashcamServiceApi1(this, mRecorderModule, mStreamModule,
                mTriggerModule);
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
        channel = new NotificationChannel(NOTIFICATION_CHANNEL_ID_LOW, name, importanceMin);
        channel.setDescription(description);
        mNotificationManager.createNotificationChannel(channel);
    }

    private void updateNotification(RecordingState state) {
        if (state == null) return;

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
                .setSmallIcon(R.drawable.ic_icon)
                .setContentTitle(newTitle)
                .setContentText(newText)
                .setTicker(newTitle)
                .setOngoing(state.getState() == RecordingState.STATE_RECORDING)
                .setAutoCancel(state.getState() != RecordingState.STATE_RECORDING)
                .setContentInfo(NOTIFICATION_CHANNEL_NAME)
                .setCategory(category)
                .setContentIntent(pendingIntent)
                .build();

        mNotificationManager.cancel(DASHCAM_STATUS_NOTIFICATION_ID);
        mNotificationManager.notify(DASHCAM_STATUS_NOTIFICATION_ID, notification);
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
        if (sIsForeground) {
            stopForeground(true);
            sIsForeground = false;
        }

        if (mStreamModule != null) mStreamModule = null;
        if (mRecorderModule != null) mRecorderModule = null;
        if (mTriggerModule != null) mTriggerModule = null;

        if (mCar != null) {
            Log.d(TAG, "Disconnecting from Car service.");
            mCar.disconnect();
            mCar = null;
        }

        sInitStateCar = UN_INIT;
        sInitStateStreamService = UN_INIT;
        sInitStateRecorderService = UN_INIT;
        sInitStateTriggerService = UN_INIT;
        mCarDashcamServiceApi = null;

        mNotificationManager.cancel(DASHCAM_STATUS_NOTIFICATION_ID);

        super.onDestroy();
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
