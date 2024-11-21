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

package com.android.car.dashcam.app.viewmodels;

import static com.android.car.dashcam.CarDashcamManager.ONE_SHOT_SESSION_ID;

import android.Manifest;
import android.app.Application;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.util.Log;
import android.view.Surface;

import androidx.core.app.ActivityCompat;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.android.car.dashcam.CarDashcamManager;
import com.android.car.dashcam.ICarDashcamManager;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingDeleteResultListener;
import com.android.car.dashcam.recording.RecordingLength;
import com.android.car.dashcam.recording.RecordingRequest;
import com.android.car.dashcam.recording.RecordingRequestBuilder;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.recording.RecordingStateListener;
import com.android.car.dashcam.recording.playlist.M3u8PlaylistReader;
import com.android.car.dashcam.recording.playlist.PlaylistMetaData;
import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.SnapshotCallback;
import com.android.car.dashcam.source.SnapshotRequest;
import com.android.car.dashcam.source.frame.CameraDescription;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** View model for dashcam app */
public class DashcamViewModel extends AndroidViewModel {
    private static final String TAG = DashcamViewModel.class.getSimpleName();
    private final CarDashcamManager mDashcamManager;
    private final LocationManager mLocationManager;
    private final MutableLiveData<List<Recording>> mRecordings = new MutableLiveData<>(
            new ArrayList<>());
    private final MutableLiveData<RecordingState> mRecordingState = new MutableLiveData<>(
            new RecordingState(-1, -1, -1, 0, null, RecordingState.STATE_UNAVAILABLE));
    private final Map<Integer, RecordingState> mRecordingStateMap = new HashMap<>();
    private final Map<Recording, PlaylistMetaData> mRecordingMetadataMap = new HashMap<>();
    private long mSessionId = -1;
    private CameraDescription mSelectedCamera = null;
    private long mSnapshotSessionId = ONE_SHOT_SESSION_ID;
    private long mSnapshotInterval = -1;
    private final MutableLiveData<Long> mSnapshotIdLiveData = new MutableLiveData<>(0L);
    private boolean mIsLocalRendering = false;
    private List<ICarDashcamManager.SharableRecording> mSharableRecordings;

    RecordingStateListener mRecordingStateListener = new RecordingStateListener() {
        @Override
        public void onStateUpdate(RecordingState state) {
            mRecordingState.postValue(state);
            if (state.getState() == RecordingState.STATE_FINISHED
                    || state.getState() == RecordingState.STATE_DELETE) {
                fetchRecordings();
            }
            mRecordingStateMap.put(state.getCameraId(), state);
        }
    };

    public DashcamViewModel(Application application, CarDashcamManager dashcamManager) {
        super(application);
        mDashcamManager = dashcamManager;
        mLocationManager = application.getSystemService(LocationManager.class);
    }

    /** Call when recorder is connected */
    public void onRecorderConnected() {
        Log.d(TAG, "onRecorderConnected");
        mDashcamManager.addRecordingStateListener(mRecordingStateListener);
    }

    /** Creates and stores a stream session */
    public void createStreamSession() {
        this.mSessionId = mDashcamManager.createStreamSessionId();
    }

    /** Returns the current Stream Session Id, -1 indicates no session  */
    public long getSession() {
        return mSessionId;
    }

    /** Set the current camera type to preview */
    public void setCurrentCamera(CameraDescription selectedCamera) {
        this.mSelectedCamera = selectedCamera;
    }

    /** Returns the current camera type to preview */
    public CameraDescription getCurrentCameraPreview() {
        return mSelectedCamera;
    }

    /** Returns a list of supported cameras */
    public List<CameraDescription> getCameras() {
        List<CameraDescription> cameras = this.mDashcamManager.getSupportedCameras();
        return cameras == null ? new ArrayList<>() : cameras;
    }

    /** returns the camera with the provided ID */
    public CameraDescription getCamera(int cameraId) {
        return getCameras().stream()
                .filter(it -> it.getSensorId() == cameraId)
                .findFirst()
                .orElse(null);
    }

    /** Gets the currently selected camera */
    public CameraDescription getSelectedCamera() {
        return getCameras().stream()
                .filter(it -> it.getSensorId() == getCurrentCameraPreview().getSensorId())
                .findFirst()
                .orElse(null);
    }

    /** Preview with OutputSurface*/
    public void startPreview(OutputSurface outputSurface) {
        if (mSelectedCamera == null) return;

        int result = this.mDashcamManager.startCameraPreview(outputSurface,
                mSelectedCamera.getSensorId(),
                mSessionId);
        if (result != CarDashcamManager.ERROR_NONE) {
            Log.w(TAG, "startPreview failed -> " + result);
        }
    }

    /** Stops preview started with startPreview */
    public void stopPreview() {
        if (mSelectedCamera == null) return;

        int result = this.mDashcamManager.stopCameraPreview(mSelectedCamera.getSensorId(),
                mSessionId);
        if (result != CarDashcamManager.ERROR_NONE) {
            Log.w(TAG, "stopPreview failed-> " + result);
        }
    }

    /** Start camera preview with a local renderer*/
    public void startPreviewLocalRenderer(Surface surface) {
        if (mSelectedCamera == null) return;

        int result = mDashcamManager.startCameraPreviewLocalRenderer(surface,
                mSelectedCamera.getSensorId(), mSessionId);
        if (result != CarDashcamManager.ERROR_NONE) {
            Log.w(TAG, "startPreviewLocalRenderer failed-> " + result);
        }
    }

    /** Stops preview started in startPreviewLocalRenderer */
    public void stopPreviewLocalRenderer() {
        if (mSelectedCamera == null) return;
        int result = mDashcamManager.stopCameraPreviewLocalRenderer(mSelectedCamera.getSensorId(),
                mSessionId);
        if (result != CarDashcamManager.ERROR_NONE) {
            Log.w(TAG, "stopPreviewLocalRenderer failed-> " + result);
        }
    }

    /** Render local or remote */
    public void setUseLocalRendering(boolean isChecked) {
        mIsLocalRendering = isChecked;
    }

    /** Render local or remote */
    public boolean isUsingLocalRendering() {
        return mIsLocalRendering;
    }

    /**
     * Requests a snapshot.
     * @param callback callback to receive the snapshot
     */
    public void requestSnapshot(SnapshotCallback callback) {
        if (mSelectedCamera == null) return;

        boolean isRepeating = mSnapshotInterval > 0;

        SnapshotRequest request = new SnapshotRequest(mSelectedCamera.getSensorId(),
                mSnapshotInterval, isRepeating);

        setSnapshotSessionId(mDashcamManager.captureSnapshot(request, callback));
    }

    /**
     * Cancels the repeating snapshot request if set.
     */
    public void cancelSnapshotRequest() {
        if (mSnapshotSessionId > ONE_SHOT_SESSION_ID) {
            mDashcamManager.cancelSnapshotRequest(mSnapshotSessionId);
            setSnapshotSessionId(ONE_SHOT_SESSION_ID);
        }
    }

    public long getSnapshotSessionId() {
        return mSnapshotSessionId;
    }

    /** Sets snapshot session ID and triggers livedata */
    public void setSnapshotSessionId(long snapshotSessionId) {
        mSnapshotSessionId = snapshotSessionId;
        mSnapshotIdLiveData.postValue(mSnapshotSessionId);
    }

    public LiveData<Long> getSnapshotSessionIdLiveData() {
        return mSnapshotIdLiveData;
    }

    public void setSnapshotInterval(long snapshotInterval) {
        mSnapshotInterval = snapshotInterval;
    }

    public long getSnapshotInterval() {
        return mSnapshotInterval;
    }

    /** Starts a manual recording returns the sessionID associated with the recording */
    public List<Long> startRecording(List<String> cameraNames, RecordingLength length) {

        TriggerDesc triggerDesc = TriggerDesc.createManualTrigger(cameraNames);

        Location location = null;
        if (ActivityCompat.checkSelfPermission(getApplication(),
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission(getApplication(),
                Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            location =
                    mLocationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
        }

        List<RecordingRequest> requests = new RecordingRequestBuilder(triggerDesc)
                .setRecordingLength(length)
                .setSensorNames(cameraNames)
                .setLocation(location)
                .build();

        Log.e(TAG, "startRecording Requests:" + requests.size());

        return Arrays.stream(mDashcamManager.startRecordings(requests))
                .boxed()
                .collect(Collectors.toList());
    }

    /** Stops the recording associated with the session ID. */
    public void stopRecording(long mSessionId) {
        mDashcamManager.stopRecording(mSessionId);
    }

    public LiveData<List<Recording>> getRecordings() {
        return mRecordings;
    }

    public MutableLiveData<RecordingState> getRecordingState() {
        return mRecordingState;
    }

    public Map<Recording, PlaylistMetaData> getRecordingsMetadata() {
        return mRecordingMetadataMap;
    }

    /** Returns the m3u8 playlist for the passed in recording */
    public PlaylistMetaData getRecordingsMetadata(Recording recordingMetaData) {
        return mRecordingMetadataMap.get(recordingMetaData);
    }

    /** returns the recording state for the indicated camera type */
    public RecordingState getRecordingStateForCamera(int cameraType) {
        return mRecordingStateMap.get(cameraType);
    }

    /** returns a list of recording states */
    public List<RecordingState> getRecordingStates() {
        return List.copyOf(mRecordingStateMap.values());
    }

    /** Fetches and stores a list of recordings saved to disk */
    public void fetchRecordings() {
        List<Recording> recordings = mDashcamManager.getRecordings();
        if (recordings != null) {
            for (Recording recording : recordings) {
                PlaylistMetaData playlistMetaData = M3u8PlaylistReader.extractPlaylistMetadata(
                        recording.getM3u8File());
                mRecordingMetadataMap.put(recording, playlistMetaData);
            }
        }
        mRecordings.postValue(recordings);
    }

    /** Deletes the indicated recording */
    public int deleteRecording(Recording recording, RecordingDeleteResultListener listener) {
        return mDashcamManager.deleteRecording(recording, listener);
    }

    /** Returns a list of active triggers */
    public List<TriggerDesc> getTriggers() {
        return mDashcamManager.getActiveTriggers();
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        mDashcamManager.removeRecordingStateListener(mRecordingStateListener);
    }

    public List<ICarDashcamManager.SharableRecording> getSharableRecordings() {
        return mSharableRecordings;
    }

    public void setSharableRecordings(
            List<ICarDashcamManager.SharableRecording> sharableRecordings) {
        mSharableRecordings = sharableRecordings;
    }

    /** Generates sharable recordings */
    public void generateSharableRecordings(List<Recording> recordings,
            ICarDashcamManager.RecordingsReadyCallback recordingsReadyCallback) {
        mDashcamManager.generateSharableRecordings(recordings,
                sharableRecordings -> {
                    setSharableRecordings(sharableRecordings);
                    recordingsReadyCallback.onRecordingsReady(sharableRecordings);
                });
    }
}
