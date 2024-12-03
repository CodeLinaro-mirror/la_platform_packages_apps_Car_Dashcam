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
import com.android.car.dashcam.recording.RecordingDeleteResultListener;
import com.android.car.dashcam.recording.RecordingRequest;
import com.android.car.dashcam.recording.RecordingStateListener;
import com.android.car.dashcam.recording.playlist.M3u8PlaylistReader;
import com.android.car.dashcam.recording.playlist.PlaylistMetaDataElement;
import com.android.car.dashcam.renderer.FrameRenderer;
import com.android.car.dashcam.service.ICarDashcamServiceApi1;
import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.SnapshotCallback;
import com.android.car.dashcam.source.SnapshotRequest;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.source.frame.SensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.utils.ShareUtils;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Car Dashcam manager - Handles talking to Dashcam services */
public final class CarDashcamManager implements ICarDashcamManager{
    public static final String TAG = CarDashcamManager.class.getSimpleName();
    private static final int RETRY_MAX = 10;
    private static final long RETRY_TIMEOUT = 25L;
    private static final String ACTION = "android.car.intent.action.dashcam.dashcam_service_api1";
    private static final String PACKAGE = "com.android.car.dashcam.service";
    private final Context mContext;
    int mServiceConnectRetryCount = 0;
    private static ICarDashcamServiceApi1 sCarDashcamService;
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
        public ServiceConnectionStatus mServiceConnectionStatus = new ServiceConnectionStatus(
                ServiceConnectionStatus.NOT_CONNECTED);

        public ConnectionState() {
        }

        public boolean isConnected() {
            return mServiceConnectionStatus.status == ServiceConnectionStatus.CONNECTED;
        }

        public boolean isReady() {
            return mServiceConnectionStatus.status == ServiceConnectionStatus.READY;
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
        connectToService();
    }

    private void startDashcamService() {
        Intent dashcamService = new Intent();
        dashcamService.setAction(ACTION);
        dashcamService.setPackage(PACKAGE);
        mContext.startForegroundService(dashcamService);
    }

    ServiceConnection mServiceConnection = new ServiceConnection() {
        @Override
        public void onNullBinding(ComponentName name) {
            // Most likely trying to bind before service is ready;
            Log.d(TAG, "onNullBinding to stream service, retrying...");
            mContext.unbindService(mServiceConnection); // Unbind previous attempts
            if (mServiceConnectRetryCount > RETRY_MAX) {
                updateState(new ServiceConnectionStatus(ServiceConnectionStatus.ERROR));
                Toast.makeText(mContext, "Service connections max retry, giving up.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            mServiceConnectRetryCount++;
            mHandler.postDelayed(() -> connectToService(), RETRY_TIMEOUT);
        }

        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            Log.d(TAG, "Connected to stream service");
            sCarDashcamService = ICarDashcamServiceApi1.Stub.asInterface(iBinder);
            updateState(new ServiceConnectionStatus(ServiceConnectionStatus.CONNECTED));
            updateIfReady();
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            Log.d(TAG, "Disconnected to stream service");
            updateState(new ServiceConnectionStatus(ServiceConnectionStatus.DISCONNECTED));
            sCarDashcamService = null;
        }
    };

    private void connectToService() {
        Log.d(TAG, "connecting to service");
        Intent dashcamServiceIntent = new Intent();
        dashcamServiceIntent.setAction(ACTION);
        dashcamServiceIntent.setPackage(PACKAGE);

        updateState(new ServiceConnectionStatus(ServiceConnectionStatus.CONNECTING));

        boolean canBind = mContext.bindService(dashcamServiceIntent, mServiceConnection,
                Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);

        if (canBind) {
            Log.d(TAG, "canBind to service");
        } else {
            Log.w(TAG, "can not Bind to service");
        }
    }

    private void updateIfReady() {
        if (mConnectionState.isConnected()) {
            updateState(new ServiceConnectionStatus(ServiceConnectionStatus.READY));
        }
    }

    private void updateState(ServiceConnectionStatus connectionState) {
        mConnectionState.mServiceConnectionStatus = connectionState;
        mConnectionStateMutableLiveData.postValue(mConnectionState);
    }

    /**
     * Creates a stream ID to be used with future stream API calls. This is mapped to package and
     * should be kept for the life of an app.
     * @return Unique session Id.
     */
    public long createStreamSessionId() {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return sCarDashcamService.createStreamSession();
        } catch (RemoteException remoteException) {
            Log.e(TAG, "createSession: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public List<CameraDescription> getSupportedCameras() {
        if (!isRemoteAvailable()) {
            return null;
        }

        try {
            return sCarDashcamService.getSupportedCameraDescriptions();
        } catch (RemoteException e) {
            Log.e(TAG, "getSupportedCameras: RemoteException" + e.getLocalizedMessage());
            return null;
        }
    }


    @Override
    public CameraDescription getCameraDescription(int sensorId) {
        if (!isRemoteAvailable()) {
            return null;
        }

        try {
            return sCarDashcamService.getCameraDescription(sensorId);
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getSupportedCameras: RemoteException");
            return null;
        }
    }

    @Override
    public int startCameraPreview(OutputSurface outputSurface, int cameraType,
            long sessionId) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.previewStartCameraSurface(outputSurface, cameraType, sessionId);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int stopCameraPreview(int cameraType, long sessionId) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.previewStopCameraSurface(cameraType, sessionId);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int startCameraPreviewLocalRenderer(Surface surface, int cameraType, long sessionId) {
        if (!isRemoteAvailable()) {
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
        if (!isRemoteAvailable()) {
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
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.setStreamCallback(cameraType, sessionId, streamCallback);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int removeVideoStreamCallback(int cameraType, long sessionId,
            @NonNull SensorFrameCallback streamCallback) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.removeStreamCallback(cameraType, sessionId,
                    streamCallback);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int startVideoStream(int cameraType, long sessionId) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.startStream(cameraType, sessionId);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int stopAllVideoStreams(long sessionId) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            if (sCarDashcamService.getSupportedCameraDescriptions().isEmpty()) {
                return SensorFrameCallback.ERROR_UNAVAILABLE;
            }

            List<CameraDescription> cameras = sCarDashcamService.getSupportedCameraDescriptions();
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
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.stopStream(cameraType, sessionId);
            return ERROR_NONE;
        } catch (RemoteException exception) {
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int returnFrameBuffer(int cameraType,
            SensorFrameDescriptor carDashcamBufferDescriptor) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.returnFrameBuffer(cameraType, carDashcamBufferDescriptor);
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
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return sCarDashcamService.captureSnapshot(request, callback);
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
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return sCarDashcamService.cancelSnapshotRequest(snapshotSessionId);
        } catch (RemoteException e) {
            Log.e(TAG, "cancelSnapshotRequest fails! " + e);
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int addRecordingStateListener(RecordingStateListener listener) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.addRecordingStateListener(listener);
            return ERROR_NONE;
        } catch (RemoteException remoteException) {
            Log.d(TAG, "addRecordingStateListener: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int removeRecordingStateListener(RecordingStateListener listener) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.removeRecordingStateListener(listener);
            return ERROR_NONE;
        } catch (RemoteException remoteException) {
            Log.e(TAG, "removeRecordingStateListener: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public long startRecordings(RecordingRequest recordingRequest) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return sCarDashcamService.startRecording(recordingRequest);
        } catch (RemoteException remoteException) {
            Log.e(TAG, "startRecording: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public long[] startRecordings(@NonNull List<RecordingRequest> recordingRequests) {
        if (!isRemoteAvailable()) {
            return new long[]{ERROR_DISCONNECTED};
        }

        try {
            return sCarDashcamService.startRecordings(recordingRequests);
        } catch (RemoteException remoteException) {
            Log.e(TAG, "startRecording: RemoteException");
            return new long[]{ERROR_REMOTE_ERROR};
        }
    }

    @Override
    public Recording stopRecording(long sessionId) {
        if (!isRemoteAvailable()) {
            return null;
        }

        try {
            return sCarDashcamService.stopRecording(sessionId);
        } catch (RemoteException remoteException) {
            Log.e(TAG, "stopRecording: RemoteException");
            return null;
        }
    }

    @Override
    public List<RecordingRequest> getActiveRecordings() {
        if (!isRemoteAvailable()) {
            return null;
        }

        try {
            return new ArrayList<>(sCarDashcamService.getActiveRecordings());
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getActiveRecordings: RemoteException");
            return null;
        }
    }

    @Override
    public List<Recording> getRecordings() {
        if (!isRemoteAvailable()) {
            return null;
        }

        try {
            return sCarDashcamService.getRecordings();
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getRecordings: RemoteException");
            return null;
        }
    }

    @Override
    public int deleteRecording(Recording recordingMetaData,
                               RecordingDeleteResultListener listener) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.deleteRecording(recordingMetaData, listener);
            return ERROR_NONE;
        } catch (RemoteException remoteException) {
            Log.e(TAG, "deleteRecording: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public long createTriggerSessionId() {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            return sCarDashcamService.createTriggerSession();
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getActiveTriggers: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public List<TriggerDesc> getActiveTriggers() {
        if (!isRemoteAvailable()) {
            return null;
        }

        try {
            return new ArrayList<>(sCarDashcamService.getTriggers());
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getActiveTriggers: RemoteException");
            return null;
        }
    }

    @Override
    public int addTrigger(TriggerDesc triggerDesc, int sessionId) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.addTrigger(triggerDesc, sessionId);
            return ERROR_NONE;
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getActiveTriggers: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    @Override
    public int removeTrigger(TriggerDesc triggerDesc, long sessionId) {
        if (!isRemoteAvailable()) {
            return ERROR_DISCONNECTED;
        }

        try {
            sCarDashcamService.removeTrigger(triggerDesc, sessionId);
            return ERROR_NONE;
        } catch (RemoteException remoteException) {
            Log.e(TAG, "getActiveTriggers: RemoteException");
            return ERROR_REMOTE_ERROR;
        }
    }

    private boolean isRemoteAvailable() {
        return sCarDashcamService != null && mConnectionState.isReady();
    }

    @Override
    public void generateSharableRecordings(List<Recording> recordings,
            RecordingsReadyCallback callback) {
        File externalStoragePublicDirectory = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_RECORDINGS);
        List<SharableRecording> sharableRecordings = new ArrayList<>();

        Map<Integer, List<String>> cameraSegments = new HashMap<>();
        Map<Integer, List<PlaylistMetaDataElement>> cameraMetadata = new HashMap<>();

        for (Recording recording : recordings) {
            int cameraId = recording.getSensorId();
            cameraSegments.computeIfAbsent(cameraId, k -> new ArrayList<>())
                    .addAll(recording.getRecordedSegments());
            cameraMetadata.computeIfAbsent(cameraId, k -> new ArrayList<>())
                    .addAll(M3u8PlaylistReader.extractPlaylistMetadata(recording.getM3u8File())
                            .getPlaylistMetaDataElements());
        }

        for (Map.Entry<Integer, List<String>> entry : cameraSegments.entrySet()) {
            int cameraId = entry.getKey();
            List<String> segmentPaths = entry.getValue();
            List<String> uniqueSegmentPaths = segmentPaths.stream().distinct().toList();

            SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss",
                    Locale.getDefault());
            String dateString =
                    dateFormat.format(new Date(recordings.get(0).getStartTimestampMs()));

            String firstTrigger = !cameraMetadata.get(cameraId).isEmpty()
                    ? cameraMetadata.get(cameraId).get(0).getEventName()
                    : "";

            File videoFile = new File(new File(externalStoragePublicDirectory, "dashcam"),
                    dateString + "-" + firstTrigger + "_" + cameraId + ".mp4");
            String combinedVideoPath = ShareUtils.combineMp4Segments(mContext, uniqueSegmentPaths,
                    videoFile.getAbsolutePath());

            // Metadata to Json
            String json = ShareUtils.convertM3u8ToJson(cameraMetadata.get(cameraId));

            File jsonFile = new File(new File(externalStoragePublicDirectory, "dashcam"),
                    dateString + "-" + firstTrigger + "_" + cameraId + ".json");
            try (FileWriter fileWriter = new FileWriter(jsonFile)) {
                fileWriter.write(json);
            } catch (IOException e) {
                Log.e(TAG, "Error writing meta data to SharableRecording", e);
            }

            sharableRecordings.add(new SharableRecording(combinedVideoPath,
                    jsonFile.getAbsolutePath()));
        }

        callback.onRecordingsReady(sharableRecordings);
    }
}
