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
import android.app.Service;
import android.car.Car;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.hardware.camera2.CameraManager;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;

import androidx.annotation.IntDef;
import androidx.core.app.NotificationCompat;

import com.android.car.dashcam.config.Config;
import com.android.car.dashcam.config.ConfigReader;
import com.android.car.dashcam.recording.RecordingOrchestrator;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.recording.RecordingStateListener;
import com.android.car.dashcam.source.SensorGroup;
import com.android.car.dashcam.source.data.SensorManagerDataGroup;
import com.android.car.dashcam.source.data.VHALSensorDataGroup;
import com.android.car.dashcam.source.frame.Camera2SensorFrameGroup;
import com.android.car.dashcam.source.frame.EVSSensorFrameGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Facade service that binds to Stream, Recording, and Trigger services and hands off their
 * bindings to CarDashcamManager.
 *
 * @hide
 */
public final class CarDashcamService extends Service implements ICarDashcamServiceBase {

    private static final String TAG = CarDashcamService.class.getSimpleName();

    private static final int FOREGROUND_NOTIFICATION_ID = 1;
    private static final String NOTIFICATION_CHANNEL_ID = "android.car.dashcam.service";
    private static final String NOTIFICATION_CHANNEL_NAME = "Dashcam";
    private static IRecorderService sRecorderBinder;
    private static IStreamService sStreamBinder;
    private static ITriggerService sTriggerBinder;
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
    private final ReentrantLock mLock = new ReentrantLock();
    private Car mCar;
    private Notification mNotification;
    private NotificationManager mNotificationManager;
    private String mChannelId;
    private int mCurrentRecordingState = RecordingState.STATE_UNAVAILABLE;
    private final ServiceConnection mRecoderServiceConnection = new ServiceConnection() {
        @Override
        public void onBindingDied(ComponentName name) {
            Log.v(TAG, "onBindingDied to Recording service");
            ServiceConnection.super.onBindingDied(name);
            sInitStateRecorderService = UN_INIT;
        }

        @Override
        public void onNullBinding(ComponentName name) {
            Log.v(TAG, "onNullBinding to Recording service");
            ServiceConnection.super.onNullBinding(name);
            sInitStateRecorderService = ERROR;
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            sRecorderBinder = IRecorderService.Stub.asInterface(service);
            sInitStateRecorderService = INITED;
            try {
                sRecorderBinder.startForeground();
            } catch (RemoteException e) {
                Log.e(TAG, "Error starting foreground in bound service", e);
            }
            onRecorderInitialized();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            Log.v(TAG, "Disconnected to Recording service");
            sRecorderBinder = null;
            sInitStateRecorderService = UN_INIT;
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
        Log.d(TAG, "onBind called with action: " + intent.getAction());

        /*
         * We will return null binding when we are initializing.
         * Client will need to reconnect with unbindService to clear cached null bind and
         * bindService again to get real binder.
         *
         * If this is too hard to sync properly on the client side, we can return a messenger
         * immediately and send the binders once they are ready. But since DashcamManager is the
         * only client, it's easy for us to handle retrying when we get a null binder.
         */
        if (!isInit()) {
            Log.d(TAG, "onBind before services isInit()");
            return null;
        }

        if ("android.intent.action.dashcam.stream_service".equals(intent.getAction())) {
            enforcePermissions(getBaseContext(), "android.car.permission.USE_DASHCAM_STREAM");
            Log.d(TAG, "Returning streamBinder: " + sStreamBinder);
            return (IBinder) sStreamBinder;
        } else if ("android.intent.action.dashcam.recorder_service".equals(intent.getAction())) {
            Log.d(TAG, "Returning recorderBinder: " + sRecorderBinder);
            enforcePermissions(getBaseContext(), "android.car.permission.USE_DASHCAM_RECORDER");
            return (IBinder) sRecorderBinder;
        } else if ("android.intent.action.dashcam.trigger_service".equals(intent.getAction())) {
            Log.d(TAG, "Returning triggerBinder: " + sTriggerBinder);
            enforcePermissions(getBaseContext(), "android.car.permission.USE_DASHCAM_TRIGGER");
            return (IBinder) sTriggerBinder;
        } else {
            Log.d(TAG, "Invalid action");
            return null;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    private void startForeground() {

        if (sIsForeground) {
            return;
        }

        mNotificationManager = getSystemService(
                NotificationManager.class);

        mNotification = new NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_camera)
                .setContentTitle(getResources().getString(R.string.service_notification_title))
                .build();

        startForeground(FOREGROUND_NOTIFICATION_ID, mNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);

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
                    initServices();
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

    private void initServices() {
        Log.d(TAG, "initServices");
        if (isInit() || isIniting()) return;

        Log.d(TAG, "initSources");
        initSources(mCar);

        sInitStateStreamService = INITING;
        Log.d(TAG, "init Stream");
        sStreamBinder = new StreamService(getBaseContext(), mFrameSensorGroups);
        sInitStateStreamService = INITED;

        Log.d(TAG, "init config");
        sInitStateRecorderService = INITING;
        Config config = ConfigReader.readConfig(getBaseContext());
        if (config != null && config.getRecord() != null) {
            try {
                String recorder = config.getRecord().getRecorderService();
                if (isValidComponentName(getBaseContext(), recorder)) {
                    bindToRecorderService(getBaseContext(), recorder);
                } else {
                    Log.d(TAG, "No OEM recorder set, going default recorder");
                    bindDefaultRecorder();
                }
            } catch (NullPointerException e) {
                Log.d(TAG, "Failed to read OEM recorder, going default recorder");
                bindDefaultRecorder();
                mLock.unlock();
            }
        } else {
            Log.d(TAG, "Can't read config for recorder, going default recorder");
            bindDefaultRecorder();
        }
    }

    private void initTriggerService() {
        Log.d(TAG, "initTriggerService");
        sInitStateTriggerService = INITING;

        sTriggerBinder = new TriggerService(getBaseContext(), mCar, sRecorderBinder,
                mDataSensorGroups, TriggerService.OEM_TRIGGER_SESSION_ID);

        sInitStateTriggerService = INITED;
    }

    private void bindToRecorderService(Context context, String componentName) {
        Intent intent = new Intent();
        intent.setComponent(ComponentName.unflattenFromString(componentName));
        intent.setAction("android.intent.action.recorder_service");
        boolean canBind = context.bindService(intent, mRecoderServiceConnection,
                Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);

        if (canBind) {
            sInitStateRecorderService = INITING;
            Log.d(TAG, "can Bind to recording service");
        } else {
            sInitStateRecorderService = ERROR;
            Log.d(TAG, "can not Bind to recording service");
        }
    }

    private void bindDefaultRecorder() {
        sRecorderBinder = new RecorderService(this,
                new RecordingOrchestrator(getBaseContext(), mFrameSensorGroups, sStreamBinder));
        sInitStateRecorderService = INITED;
        Log.d(TAG, "onRecorderInitialized");
        onRecorderInitialized();
    }

    private void onRecorderInitialized() {
        initTriggerService();

        boolean showNotifications = getBaseContext().getResources().getBoolean(
                R.bool.notifications_on);

        // Setup notification updates.
        try {
            sRecorderBinder.addRecordingStateListener(new RecordingStateListener() {
                @Override
                public void onStateUpdate(RecordingState state) {
                    if (state.getState() == mCurrentRecordingState) {
                        return;
                    }

                    mCurrentRecordingState = state.getState();

                    if (!showNotifications) return;

                    // Update notification based on the state
                    String newTitle = "Dashcam Service"; // Default title
                    String newText = "Not recording"; // Default text

                    switch (state.getState()) {
                        case RecordingState.STATE_READY:
                            newText = "Ready to record";
                            break;
                        case RecordingState.STATE_RECORDING:
                            newTitle = "Dashcam Recording";
                            newText = "Recording in progress...";
                            break;
                        case RecordingState.STATE_FINISHED:
                            newText = "Recording finished";
                            break;
                        // Handle other states if needed (e.g., ERROR)
                    }

                    if (mNotificationManager != null) {
                        // Update the notification
                        mNotification.contentIntent = null;
                        Notification updatedNotification = new NotificationCompat.Builder(
                                CarDashcamService.this, mChannelId).setSmallIcon(
                                R.drawable.ic_camera).setContentTitle(newTitle).setContentText(
                                newText).build();

                        mNotificationManager.notify(FOREGROUND_NOTIFICATION_ID,
                                updatedNotification);
                    }
                }

            });
        } catch (RemoteException e) {
            Log.e(TAG, "Failed to register for recording status updates.", e);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mCar != null) {
            mCar.disconnect();
        }
    }

    private boolean isValidComponentName(Context context, String componentName) {
        PackageManager packageManager = context.getPackageManager();
        Intent intent = new Intent();
        intent.setComponent(ComponentName.unflattenFromString(componentName));
        List<ResolveInfo> resolveInfo = packageManager.queryIntentServices(intent, 0);
        return !resolveInfo.isEmpty();
    }

    private void createNotificationChannel() {
        CharSequence name = NOTIFICATION_CHANNEL_NAME;
        String description = String.valueOf(name);
        int importance = NotificationManager.IMPORTANCE_LOW;

        NotificationChannel channel = new NotificationChannel(NOTIFICATION_CHANNEL_ID, name,
                importance);
        channel.setDescription(description);
        mChannelId = channel.getId();
        // Register the channel with the system (don't create again if it already exists)
        NotificationManager notificationManager = getSystemService(NotificationManager.class);
        notificationManager.createNotificationChannel(channel);
    }

    @Override
    public long recordSessionId() {
        return -1;
    }
}
