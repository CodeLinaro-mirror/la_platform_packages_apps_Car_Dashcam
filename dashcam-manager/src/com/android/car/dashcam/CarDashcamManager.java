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

package com.android.car.dashcam;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;
import android.view.Surface;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;

import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingRequest;
import com.android.car.dashcam.recording.RecordingStateListener;
import com.android.car.dashcam.renderer.FrameRenderer;
import com.android.car.dashcam.service.IRecorderService;
import com.android.car.dashcam.service.IStreamService;
import com.android.car.dashcam.service.ITriggerService;
import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.SnapshotCallback;
import com.android.car.dashcam.source.SnapshotRequest;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.source.frame.SensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.utils.ShareUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Car Dashcam manager - Handles talking to Dashcam services */
public final class CarDashcamManager implements ICarDashcamManager{
    public static final String TAG = CarDashcamManager.class.getSimpleName();
    private static final int RETRY_MAX = 10;
    private static final long RETRY_TIMEOUT = 25L;
    private final Context mContext;
    int mStreamRetry = 0, mRecorderRetry = 0, mTriggerRetry = 0;

    private IStreamService mStreamService;
    private IRecorderService mRecorderService;
    private ITriggerService mTriggerService;

    private final Handler mHandler;
    private final Map<Integer, SensorFrameCallback> mCameraTypeCallbackMap = new HashMap<>();

    /** Status for a dashcam service */
    public static class ServiceConnectionStatus {
        public static final int NOT_CONNECTED = 0;
        public static final int CONNECTING = 1;
        public static final int CONNECTED = 2;
        public static final int READY = 3;
        public static final int ERROR = -1;
        public static final int DISCONNECTED = -2;
        public final int status;

        public ServiceConnectionStatus(int status) {
            this.status = status;
        }

        @NonNull
        @Override
        public String toString() {
            return "ServiceConnectionStatus{" + "status=" + statusToString(status) + '}';
        }

        private String statusToString(int status) {
            String text;

            switch (status) {
                case NOT_CONNECTED:
                    text = "NOT_CONNECTED";
                    break;
                case CONNECTING:
                    text = "CONNECTING";
                    break;
                case CONNECTED:
                    text = "CONNECTED";
                    break;
                case READY:
                    text = "READY";
                    break;
                case ERROR:
                    text = "ERROR";
                    break;
                case DISCONNECTED:
                    text = "DISCONNECTED";
                    break;
                default:
                    text = "UNKNOWN";
                    break;
            }
            return text;
        }
    }

    public static class ConnectionState {
        public ServiceConnectionStatus mStreamStatus = new ServiceConnectionStatus(
                ServiceConnectionStatus.NOT_CONNECTED);
        public ServiceConnectionStatus mRecorderStatus =
                new ServiceConnectionStatus(ServiceConnectionStatus.NOT_CONNECTED);
        public ServiceConnectionStatus mTriggerStatus = new ServiceConnectionStatus(
                ServiceConnectionStatus.NOT_CONNECTED);

        public ConnectionState() {
        }

        public boolean isConnected() {
            return mStreamStatus.status == ServiceConnectionStatus.CONNECTED
                    && mRecorderStatus.status == ServiceConnectionStatus.CONNECTED
                    && mTriggerStatus.status == ServiceConnectionStatus.CONNECTED;
        }

        public boolean isReady() {
            return mStreamStatus.status == ServiceConnectionStatus.READY
                    && mRecorderStatus.status == ServiceConnectionStatus.READY
                    && mTriggerStatus.status == ServiceConnectionStatus.READY;
        }

        @Override
        public String toString() {
            return "ConnectionState{" + "mStreamStatus=" + mStreamStatus + ", mRecorderStatus="
                    + mRecorderStatus + ", mTriggerStatus=" + mTriggerStatus + '}';
        }
    }

    private final ConnectionState mConnectionState = new ConnectionState();
    private final MutableLiveData<ConnectionState> mConnectionStateMutableLiveData =
            new MutableLiveData<>();

    public CarDashcamManager(Context context, Observer<ConnectionState> connectionStateObserver) {
        mContext = context;
        HandlerThread ht = new HandlerThread("DashcamManager");
        ht.start();
        mHandler = new Handler(ht.getLooper());

        mConnectionStateMutableLiveData.observeForever(connectionStateObserver);

        startDashcamService();

        connectToStreamService();
        connectToRecorderService();
        connectToTriggerService();
    }

    private void startDashcamService() {
        Intent dashcamService = new Intent();
        dashcamService.setAction("android.intent.action.dashcam.dashcam_service");
        dashcamService.setPackage("com.android.car.dashcam.service");
        mContext.startForegroundService(dashcamService);
    }

    ServiceConnection mStreamServiceConnection = new ServiceConnection() {
        @Override
        public void onNullBinding(ComponentName name) {
            // Most likely trying to bind before service is ready;
            Log.d(TAG, "onNullBinding to stream service, retrying...");
            mContext.unbindService(mStreamServiceConnection); // Unbind previous attempts
            if (mStreamRetry > RETRY_MAX) {
                updateState(STREAM_SERVICE, new ServiceConnectionStatus(
                        ServiceConnectionStatus.ERROR));
                Toast.makeText(mContext, "mStreamServiceConnection max retry, giving up.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            mStreamRetry++;
            mHandler.postDelayed(() -> connectToStreamService(), RETRY_TIMEOUT);
        }

        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            Log.d(TAG, "Connected to stream service");
            mStreamService = IStreamService.Stub.asInterface(iBinder);
            updateState(STREAM_SERVICE, new ServiceConnectionStatus(
                    ServiceConnectionStatus.CONNECTED));
            checkIfReady();
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            Log.d(TAG, "Disconnected to stream service");
            updateState(STREAM_SERVICE, new ServiceConnectionStatus(
                    ServiceConnectionStatus.DISCONNECTED));
            mStreamService = null;
        }
    };

    private void connectToStreamService() {
        Log.d(TAG, "connecting to stream service");
        Intent streamServiceIntent = new Intent();
        streamServiceIntent.setAction("android.intent.action.dashcam.stream_service");
        streamServiceIntent.setPackage("com.android.car.dashcam.service");

        updateState(STREAM_SERVICE, new ServiceConnectionStatus(
                ServiceConnectionStatus.CONNECTING));

        boolean canBind = mContext.bindService(streamServiceIntent, mStreamServiceConnection,
                Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);

        if (canBind) {
            Log.d(TAG, "canBind to stream service");
        } else {
            Log.w(TAG, "can not Bind to stream service");
        }
    }

    private void connectToRecorderService() {
        Log.d(TAG, "connecting to recorder service");
        Intent recorderServiceIntent = new Intent();
        recorderServiceIntent.setAction("android.intent.action.dashcam.recorder_service");
        recorderServiceIntent.setPackage("com.android.car.dashcam.service");

        boolean canBind = mContext.bindService(recorderServiceIntent, mRecordingServiceConnection,
                Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);

        if (canBind) {
            Log.d(TAG, "canBind to stream service");
        } else {
            Log.w(TAG, "can not Bind to stream service");
        }
    }

    ServiceConnection mRecordingServiceConnection = new ServiceConnection() {
        @Override
        public void onNullBinding(ComponentName name) {
            // Most likely trying to bind before service is ready;
            Log.d(TAG, "onNullBinding to recorder service, retrying...");
            mContext.unbindService(mRecordingServiceConnection); // Unbind previous attempts
            if (mRecorderRetry > RETRY_MAX) {
                updateState(RECORDING_SERVICE, new ServiceConnectionStatus(
                        ServiceConnectionStatus.ERROR));
                Toast.makeText(mContext, "mRecordingServiceConnection max retry, giving up.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            mRecorderRetry++;
            mHandler.postDelayed(() -> connectToRecorderService(), RETRY_TIMEOUT);
        }

        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            Log.d(TAG, "Connected to recorder service");
            mRecorderService = IRecorderService.Stub.asInterface(iBinder);
            updateState(RECORDING_SERVICE, new ServiceConnectionStatus(
                    ServiceConnectionStatus.CONNECTED));
            checkIfReady();
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            Log.d(TAG, "Disconnected to recorder service");
            updateState(RECORDING_SERVICE, new ServiceConnectionStatus(
                    ServiceConnectionStatus.DISCONNECTED));
            mRecorderService = null;
        }
    };

    private void connectToTriggerService() {
        Log.d(TAG, "connecting to trigger service");
        Intent triggerServiceIntent = new Intent();
        triggerServiceIntent.setAction("android.intent.action.dashcam.trigger_service");
        triggerServiceIntent.setPackage("com.android.car.dashcam.service");

        updateState(TRIGGER_SERVICE, new ServiceConnectionStatus(
                ServiceConnectionStatus.CONNECTING));

        //Bind
        boolean canBind = mContext.bindService(triggerServiceIntent, mTriggerServiceConnection,
                Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);
        if (canBind) {
            Log.d(TAG, "canBind to trigger service");
        } else {
            Log.w(TAG, "can not Bind to trigger service");
        }
    }

    ServiceConnection mTriggerServiceConnection = new ServiceConnection() {
        @Override
        public void onNullBinding(ComponentName name) {
            // Most likely trying to bind before service is ready;
            Log.d(TAG, "onNullBinding to trigger service, retrying...");
            mContext.unbindService(mTriggerServiceConnection); // Unbind previous attempts
            if (mTriggerRetry > RETRY_MAX) {
                updateState(TRIGGER_SERVICE, new ServiceConnectionStatus(
                        ServiceConnectionStatus.ERROR));
                Toast.makeText(mContext, "mStreamServiceConnection max retry, giving up.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            mTriggerRetry++;
            mHandler.postDelayed(() -> connectToTriggerService(), RETRY_TIMEOUT);
        }

        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            Log.d(TAG, "Connected to trigger service");
            mTriggerService = ITriggerService.Stub.asInterface(iBinder);
            updateState(TRIGGER_SERVICE, new ServiceConnectionStatus(
                    ServiceConnectionStatus.CONNECTED));
            checkIfReady();
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            Log.d(TAG, "Disconnected to trigger service");
            updateState(TRIGGER_SERVICE, new ServiceConnectionStatus(
                    ServiceConnectionStatus.DISCONNECTED));
            mTriggerService = null;
        }
    };

    private void checkIfReady() {
        if (mConnectionState.isConnected()) {
            updateState(RECORDING_SERVICE,
                    new ServiceConnectionStatus(ServiceConnectionStatus.READY));
            updateState(STREAM_SERVICE,
                    new ServiceConnectionStatus(ServiceConnectionStatus.READY));
            updateState(TRIGGER_SERVICE,
                    new ServiceConnectionStatus(ServiceConnectionStatus.READY));
        }
    }

    private void updateState(@ServiceModule int serviceModule,
            ServiceConnectionStatus connectionState) {
        switch (serviceModule) {
            case RECORDING_SERVICE:
                mConnectionState.mRecorderStatus = connectionState;
                break;
            case STREAM_SERVICE:
                mConnectionState.mStreamStatus = connectionState;
                break;
            case TRIGGER_SERVICE:
                mConnectionState.mTriggerStatus = connectionState;
                break;
        }
        mConnectionStateMutableLiveData.postValue(mConnectionState);
    }

    /**
     * Creates a stream ID to be used with future stream API calls. This is mapped to package and
     * should be kept for the life of an app.
     * @return Unique session Id.
     */
    public long createStreamSessionId() {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return mStreamService.createSession();
        } catch (RemoteException remoteException) {
            Log.e(TAG, "createSession: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int getCameraCount() {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return mStreamService.getSupportedCameraCount();
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getCameraCount: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public List<CameraDescription> getSupportedCameras() {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return null;
        }

        try {
            return mStreamService.getSupportedCameraDescriptions();
        } catch (RemoteException e) {
            Log.e(TAG, "getSupportedCameras: RemoteException" + e.getLocalizedMessage());
            return null;
        }
    }


    @Override
    public CameraDescription getCameraDescription(int sensorId) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return null;
        }

        try {
            return mStreamService.getCameraDescription(sensorId);
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getSupportedCameras: RemoteException");
            return null;
        }
    }

    @Override
    public int startCameraPreview(OutputSurface outputSurface, int cameraType,
            long sessionId) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            mStreamService.previewStartCameraSurface(outputSurface, cameraType, sessionId);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int stopCameraPreview(int cameraType, long sessionId) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            mStreamService.previewStopCameraSurface(cameraType, sessionId);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int startCameraPreviewLocalRenderer(Surface surface, int cameraType, long sessionId) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        FrameRenderer frameRenderer = new FrameRenderer(surface,
                buffer -> buffer.close());

        mCameraTypeCallbackMap.put(cameraType, frameRenderer);
        setVideoStreamCallback(cameraType, sessionId, frameRenderer);
        return startVideoStream(cameraType, sessionId);
    }

    @Override
    public int stopCameraPreviewLocalRenderer(int cameraType, long sessionId) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        SensorFrameCallback callback = mCameraTypeCallbackMap.remove(cameraType);
        if (callback != null) {
            ((FrameRenderer) callback).stop();
            removeVideoStreamCallback(cameraType, sessionId, callback);
        }
        return stopVideoStream(cameraType, sessionId);
    }

    @Override
    public int setVideoStreamCallback(int cameraType, long sessionId,
            @NonNull SensorFrameCallback streamCallback) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            mStreamService.setStreamCallback(cameraType, sessionId, streamCallback);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int removeVideoStreamCallback(int cameraType, long sessionId,
            @NonNull SensorFrameCallback streamCallback) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            mStreamService.removeStreamCallback(cameraType, sessionId,
                    streamCallback);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int startVideoStream(int cameraType, long sessionId) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            mStreamService.startStream(cameraType, sessionId);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int stopAllVideoStreams(long sessionId) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            if (mStreamService.getSupportedCameraDescriptions().isEmpty()) {
                return SensorFrameCallback.ERROR_UNAVAILABLE;
            }

            List<CameraDescription> cameras = mStreamService.getSupportedCameraDescriptions();
            for (CameraDescription camera : cameras) {
                stopVideoStream(camera.getSensorId(), sessionId);
            }
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int stopVideoStream(int cameraType, long sessionId) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            mStreamService.stopStream(cameraType, sessionId);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int returnFrameBuffer(int cameraType,
            SensorFrameDescriptor carDashcamBufferDescriptor) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            mStreamService.returnFrameBuffer(cameraType, carDashcamBufferDescriptor);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            Log.e(TAG, "returnFrameBuffer fails! " + carDashcamBufferDescriptor.getId());
            return ERROR_REMOTE_ERROR;
        }
    }

    public static final int ONE_SHOT_SESSION_ID = 0;

    /**
     * Requests a snapshot, returns on callback
     *
     * @param request Capture request
     * @param callback The callback to receive the snapshots.
     */
    public long captureSnapshot(SnapshotRequest request, SnapshotCallback callback) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return mStreamService.captureSnapshot(request, callback);
        } catch (RemoteException e) {
            Log.e(TAG, "captureSnapshot fails! " + e);
            return ERROR_REMOTE_ERROR;
        }
    }

    /**
     * Unregisters a previously registered snapshot callback.
     *
     * @param snapshotSessionId SessionId returned in captureSnapshot
     */
    public int cancelSnapshotRequest(long snapshotSessionId) {
        if (mStreamService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return mStreamService.cancelSnapshotRequest(snapshotSessionId);
        } catch (RemoteException e) {
            Log.e(TAG, "cancelSnapshotRequest fails! " + e);
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int addRecordingStateListener(RecordingStateListener listener) {
        if (mRecorderService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            mRecorderService.addRecordingStateListener(listener);
            return ERROR_NONE;
        } catch (RemoteException remoteException) {
            Log.d(TAG, "addRecordingStateListener: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int removeRecordingStateListener(RecordingStateListener listener) {
        if (mRecorderService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            mRecorderService.removeRecordingStateListener(listener);
            return ERROR_NONE;
        } catch (RemoteException remoteException) {
            Log.e(TAG, "removeRecordingStateListener: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public long startRecordings(RecordingRequest recordingRequest) {
        if (mRecorderService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return mRecorderService.startRecording(recordingRequest);
        } catch (RemoteException remoteException) {
            Log.e(TAG, "startRecording: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public long[] startRecordings(@NonNull List<RecordingRequest> recordingRequests) {

        if (mRecorderService == null || !mConnectionState.isReady()) {
            return new long[]{ERROR_DISCONNECTED};
        }

        try {
            return mRecorderService.startRecordings(recordingRequests);
        } catch (RemoteException remoteException) {
            Log.e(TAG, "startRecording: RemoteException");
            return new long[]{ERROR_REMOTE_ERROR};
        }
    }

    @Override
    public Recording stopRecording(long sessionId) {
        if (mRecorderService == null || !mConnectionState.isReady()) {
            return null;
        }

        try {
            return mRecorderService.stopRecording(sessionId);
        } catch (RemoteException remoteException) {
            Log.e(TAG, "stopRecording: RemoteException");
            return null;
        }
    }

    @Override
    public List<RecordingRequest> getActiveRecordings() {
        if (mRecorderService == null || !mConnectionState.isReady()) {
            return null;
        }

        try {
            return new ArrayList<>(mRecorderService.getActiveRecordings());
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getActiveRecordings: RemoteException");
            return null;
        }
    }

    @Override
    public List<Recording> getRecordings() {
        if (mRecorderService == null || !mConnectionState.isReady()) {
            return null;
        }

        try {
            return mRecorderService.getRecordings();
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getRecordings: RemoteException");
            return null;
        }
    }

    @Override
    public int deleteRecording(Recording recordingMetaData) {
        if (mRecorderService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return mRecorderService.deleteRecording(recordingMetaData) ? ERROR_NONE
                    : ERROR_OPERATION_FAILED;
        } catch (RemoteException remoteException) {
            Log.e(TAG, "deleteRecording: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public long createTriggerSessionId() {
        if (mTriggerService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return mTriggerService.createSession();
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getActiveTriggers: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public List<TriggerDesc> getActiveTriggers() {
        if (mTriggerService == null || !mConnectionState.isReady()) {
            return null;
        }

        try {
            return new ArrayList<>(mTriggerService.getTriggers());
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getActiveTriggers: RemoteException");
            return null;
        }
    }

    @Override
    public int addTrigger(TriggerDesc triggerDesc, int sessionId) {
        if (mTriggerService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            mTriggerService.addTrigger(triggerDesc, sessionId);
            return ERROR_NONE;
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getActiveTriggers: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int removeTrigger(TriggerDesc triggerDesc, long sessionId) {
        if (mTriggerService == null || !mConnectionState.isReady()) {
            return ERROR_DISCONNECTED;
        }

        try {
            mTriggerService.removeTrigger(triggerDesc, sessionId);
            return ERROR_NONE;
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getActiveTriggers: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public void generateSharableRecordings(List<Recording> recordings,
            RecordingsReadyCallback callback) {
        File externalStoragePublicDirectory = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_RECORDINGS);
        List<SharableRecording> sharableRecordings = new ArrayList<>();
        for (Recording recording : recordings) {
            File videoFile = new File(externalStoragePublicDirectory,
                    recording.getSessionId() + ".mp4");
            String combinedVideoPath = ShareUtils.combineMp4Segments(mContext,
                    recording.getM3u8File(), videoFile.getAbsolutePath());
            String jsonTimeline = ShareUtils.convertM3u8ToJson(recording.getM3u8File());
            sharableRecordings.add(new SharableRecording(combinedVideoPath, jsonTimeline));
        }
        callback.onRecordingsReady(sharableRecordings);
    }
}
