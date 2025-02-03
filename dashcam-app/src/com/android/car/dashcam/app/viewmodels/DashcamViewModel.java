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

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.storage.StorageVolume;
import android.util.Log;
import android.util.Pair;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;

import com.android.car.dashcam.DashcamManager;
import com.android.car.dashcam.IDashcamManager;
import com.android.car.dashcam.app.player.PlaybackState;
import com.android.car.dashcam.app.settings.ISettingsRepository;
import com.android.car.dashcam.app.storage.IStorageRepository;
import com.android.car.dashcam.app.storage.Storage;
import com.android.car.dashcam.app.storage.StorageUpdateReceiver;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingDeleteResultListener;
import com.android.car.dashcam.recording.RecordingLength;
import com.android.car.dashcam.recording.RecordingRequest;
import com.android.car.dashcam.recording.RecordingRequestBuilder;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.recording.RecordingStateListener;
import com.android.car.dashcam.recording.playlist.M3u8PlaylistReader;
import com.android.car.dashcam.recording.playlist.PlaylistMetaData;
import com.android.car.dashcam.recording.playlist.PlaylistMetaDataElement;
import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.frame.CameraDescription;

import dagger.hilt.android.lifecycle.HiltViewModel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javax.inject.Inject;

/** View model for dashcam app */
@HiltViewModel
public class DashcamViewModel extends AndroidViewModel {
    private static final String TAG = DashcamViewModel.class.getSimpleName();
    private final DashcamManager mDashcamManager;
    private final LocationManager mLocationManager;
    private final ISettingsRepository mSettingsRepo;
    private final IStorageRepository mStorageRepo;
    private StorageUpdateReceiver mStorageUpdateReceiver;
    private final MutableLiveData<List<Storage>> mStorageDevices = new MutableLiveData<>(
            new ArrayList<>());
    private final MutableLiveData<List<Recording>> mRecordings = new MutableLiveData<>(
            new ArrayList<>());
    private final MutableLiveData<RecordingState> mRecordingState = new MutableLiveData<>(
            new RecordingState(-1L, -1L, -1L, null, RecordingState.STATE_READY));
    private final Map<Long, RecordingState> mRecordingStateMap = new HashMap<>();
    private final Map<Recording, PlaylistMetaData> mRecordingMetadataMap = new HashMap<>();
    private final MutableLiveData<PlaybackState> mPlaybackState =
            new MutableLiveData<>(new PlaybackState());
    private final MutableLiveData<Recording> mPlayingRecordingLiveData = new MutableLiveData<>();
    private PlaybackState mLastPlayingPlaybackState = null;
    private long mStreamSessionId = -1;
    private CameraDescription mSelectedCamera = null;
    private boolean mIsLocalRendering = false;
    private List<IDashcamManager.SharableRecording> mSharableRecordings;

    RecordingStateListener mRecordingStateListener = new RecordingStateListener() {
        @Override
        public void onStateUpdate(RecordingState state) {
            mRecordingStateMap.put(state.getCameraId(), state);
            mRecordingState.postValue(state);
            if (state.getState() == RecordingState.STATE_FINISHED
                    || state.getState() == RecordingState.STATE_DELETE) {
                fetchRecordings();
            }
        }
    };

    @Inject
    public DashcamViewModel(Application application, DashcamManager dashcamManager,
            IStorageRepository storageRepo, ISettingsRepository settingsRepo) {
        super(application);
        mDashcamManager = dashcamManager;
        mLocationManager = application.getSystemService(LocationManager.class);
        mStorageRepo = storageRepo;
        mSettingsRepo = settingsRepo;
        mStorageUpdateReceiver = new StorageUpdateReceiver(mStorageDevices);
        registerStorageReceiver();

        observeCameraSettings().observeForever(settings -> settings.forEach((setting) -> {
            if (mSelectedCamera == null) {
                // We have no selected camera but we have enabled one
                if (setting.second) {
                    mSelectedCamera = setting.first;
                }
            } else if (mSelectedCamera.equals(setting.first)) {
                // Our selected camera was disabled so we pick any other camera.
                if (!setting.second) {
                    mSelectedCamera = getEnabledCameras().stream().findAny().orElse(null);
                }
            }
        }));
    }

    /** Initialize dashcammanager and listen to ready state */
    public void initDashcamManager(
            Observer<DashcamManager.ConnectionState> connectionStateObserver) {
        mDashcamManager.init(connectionStateObserver);
    }

    /** Call when recorder is connected */
    public void onRecorderConnected() {
        Log.d(TAG, "onRecorderConnected");
        mDashcamManager.addRecordingStateListener(mRecordingStateListener);
    }

    /** Creates and stores a stream session */
    public void createStreamSession() {
        this.mStreamSessionId = mDashcamManager.createStreamSessionId();
    }

    /** Returns the current Stream Session Id, -1 indicates no session  */
    public long getSession() {
        return mStreamSessionId;
    }

    /** Set the current camera type to preview */
    public void setSelectedCamera(CameraDescription selectedCamera) {
        mSelectedCamera = selectedCamera;
    }

    /** Returns the current camera type to preview */
    public CameraDescription getSelectedCamera() {
        return mSelectedCamera;
    }

    /** Returns a list of supported cameras */
    public List<CameraDescription> getCameras() {
        return new ArrayList<>(this.mDashcamManager.getSupportedCameras());
    }

    /** Filters cameras based on which are enabled */
    public List<CameraDescription> getEnabledCameras() {
        List<CameraDescription> enabledCameras = new ArrayList<>();
        List<CameraDescription> cameras = this.mDashcamManager.getSupportedCameras();
        if (cameras == null) return enabledCameras;

        for (CameraDescription camera : cameras) {
            if (mSettingsRepo.isCameraEnabled(camera)) {
                enabledCameras.add(camera);
            }
        }

        return enabledCameras;
    }

    /** returns the camera with the provided ID */
    public CameraDescription getCamera(long cameraId) {
        return getCameras().stream()
                .filter(it -> it.getSensorId() == cameraId)
                .findFirst()
                .orElse(null);
    }

    /** Toggles if camera is enabled - will we show the camera. */
    public void toggleCameraEnabled(CameraDescription camera, boolean isEnabled) {
        mSettingsRepo.setCameraEnabled(camera, isEnabled);
    }

    /** Returns enablement state of camera */
    public boolean isCameraEnabled(CameraDescription camera) {
        return mSettingsRepo.isCameraEnabled(camera);
    }

    /** Observe changes to camera enable. */
    public MutableLiveData<List<Pair<CameraDescription, Boolean>>> observeCameraSettings() {
        return mSettingsRepo.observeCameraSettings();
    }

    /** Starts camera preview on supplied surface */
    public void startPreview(@NonNull OutputSurface outputSurface, CameraDescription camera) {
        if (camera == null) {
            Log.w(TAG, "No camera selected to start preview");
            return;
        }

        int result = this.mDashcamManager.startCameraPreview(outputSurface,
                camera.getSensorId(),
                mStreamSessionId);

        if (result != DashcamManager.ERROR_NONE) {
            Log.w(TAG, "startPreview failed -> " + result);
        }
    }

    /** Stops preview started with startPreview */
    public void stopPreview(CameraDescription cameraDescription) {
        if (cameraDescription == null) return;

        int result = this.mDashcamManager.stopCameraPreview(cameraDescription.getSensorId(),
                mStreamSessionId);
        if (result != DashcamManager.ERROR_NONE) {
            Log.w(TAG, "stopPreview failed-> " + result);
        }
    }

    /** Start camera preview with a local renderer*/
    public void startPreviewLocalRenderer(Surface surface, CameraDescription cameraDescription) {
        if (cameraDescription == null) return;

        int result = mDashcamManager.startCameraPreviewLocalRenderer(surface,
                cameraDescription.getSensorId(), mStreamSessionId);
        if (result != DashcamManager.ERROR_NONE) {
            Log.w(TAG, "startPreviewLocalRenderer failed-> " + result);
        }
    }

    /** Stops preview started in startPreviewLocalRenderer */
    public void stopPreviewLocalRenderer(CameraDescription cameraDescription) {
        if (cameraDescription == null) return;
        int result = mDashcamManager.stopCameraPreviewLocalRenderer(cameraDescription.getSensorId(),
                mStreamSessionId);
        if (result != DashcamManager.ERROR_NONE) {
            Log.w(TAG, "stopPreviewLocalRenderer failed-> " + result);
        }
    }

    /** Render local or remote */
    public void setUseLocalRendering(boolean useLocal) {
        mIsLocalRendering = useLocal;
    }

    /** Render local or remote */
    public boolean isUsingLocalRendering() {
        return mIsLocalRendering;
    }

    /** Starts a manual recording returns the sessionID associated with the recording */
    public List<Long> startRecording(List<Long> cameraIds, RecordingLength length) {

        TriggerDesc triggerDesc = TriggerDesc.createManualTrigger(getApplication(), cameraIds);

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
                .setSensorIds(cameraIds)
                .setLocation(location)
                .build();

        return Arrays.stream(mDashcamManager.startRecordings(requests))
                .boxed()
                .collect(Collectors.toList());
    }

    /** Stops the recording associated with the session ID. */
    public void stopRecording(long mSessionId) {
        mDashcamManager.stopRecording(mSessionId);
    }

    /** Observe recordings */
    public LiveData<List<Recording>> observeRecordingList() {
        return mRecordings;
    }

    @NonNull
    public List<Recording> getRecordingList() {
        return mRecordings.getValue() != null ? mRecordings.getValue() : new ArrayList<>();
    }

    /** Observe Recording state */
    public MutableLiveData<RecordingState> observeRecordingState() {
        return mRecordingState;
    }

    public Map<Recording, PlaylistMetaData> getRecordingsMetadata() {
        return mRecordingMetadataMap;
    }

    /** Returns the m3u8 playlist for the passed in recording */
    public PlaylistMetaData getRecordingsMetadata(Recording recordingMetaData) {
        return mRecordingMetadataMap.get(recordingMetaData);
    }

    /** Returns a mapping of recordings to trigger timestamps. */
    public Map<Recording, List<Long>> getTriggerTimestamps(List<Recording> recordings) {
        Map<Recording, List<Long>> recordingTimestamps = new HashMap<>();
        if (recordings != null) {
            for (Recording recording : recordings) {
                PlaylistMetaData metadata = getRecordingsMetadata(recording);
                if (metadata != null) {
                    List<Long> timestamps = metadata.getPlaylistMetaDataElements().stream()
                            .map(PlaylistMetaDataElement::getEventTimestampMs)
                            .collect(Collectors.toList());
                    recordingTimestamps.put(recording, timestamps);
                }
            }
        }
        return recordingTimestamps;
    }

    /** returns the recording state for the indicated camera type */
    public RecordingState getRecordingStateForCamera(long cameraType) {
        return mRecordingStateMap.get(cameraType);
    }

    /** returns a list of recording states */
    public List<RecordingState> getRecordingStates() {
        return List.copyOf(mRecordingStateMap.values());
    }

    /** returns the playbackstate livedata. */
    public LiveData<PlaybackState> observePlaybackState() {
        return mPlaybackState;
    }

    public PlaybackState getPlaybackState() {
        return mPlaybackState.getValue();
    }

    /** Returns the last playback state where playing */
    public PlaybackState getLastPlayingPlaybackState() {
        return mLastPlayingPlaybackState;
    }

    /** Updates playback state */
    public void updatePlaybackState(PlaybackState playbackState) {
        mPlaybackState.postValue(playbackState);

        // We need to update the last playing state so we can continue if we switch cameras.
        if (playbackState.getPlaybackMode() == PlaybackState.PlaybackMode.PLAYING) {
            updateLastPlaybackState(playbackState);
        }
    }

    /** Updates the last playback state */
    public void updateLastPlaybackState(PlaybackState playbackState) {
        mLastPlayingPlaybackState = playbackState;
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

    /** Sets trigger module enable */
    public void setTriggerModuleEnabled(boolean enable) {
        mDashcamManager.setTriggerModuleEnabled(enable);
    }

    /** Sets the currently playing recording */
    public void setPlayingRecording(Recording recording) {
        mPlayingRecordingLiveData.postValue(recording);
    }

    /** Observe the currently playing recording */
    public LiveData<Recording> observePlayingRecording() {
        return mPlayingRecordingLiveData;
    }

    /** Returns trigger module enable state */
    public boolean isTriggerModuleEnabled() {
        return mDashcamManager.isTriggerModuleEnabled();
    }

    /** Returns a list of active triggers */
    public List<TriggerDesc> getTriggers() {
        return mDashcamManager.getActiveTriggers();
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        mDashcamManager.removeRecordingStateListener(mRecordingStateListener);
        unregisterStorageReceiver();
        mSettingsRepo.unregisterSettingsObserver();
    }

    private void registerStorageReceiver() {
        getApplication().registerReceiver(mStorageUpdateReceiver,
                StorageUpdateReceiver.getIntentFilter(), Context.RECEIVER_EXPORTED);
    }

    private void unregisterStorageReceiver() {
        if (mStorageUpdateReceiver != null) {
            getApplication().unregisterReceiver(mStorageUpdateReceiver);
            mStorageUpdateReceiver = null;
        }
    }

    /** fetches and observes removable storage devices */
    public LiveData<List<Storage>> observeStorageDevices() {
        List<Storage> storages = fetchStorageDevices();
        mStorageDevices.postValue(storages);
        return mStorageDevices;
    }

    /** Fetches removable storage devices. */
    public List<Storage> fetchStorageDevices() {
        return mStorageRepo.getRemovableStorageDevices(getApplication());
    }

    public List<IDashcamManager.SharableRecording> getSharableRecordings() {
        return mSharableRecordings;
    }

    public void setSharableRecordings(
            List<IDashcamManager.SharableRecording> sharableRecordings) {
        mSharableRecordings = sharableRecordings;
    }

    /** Generates sharable recordings */
    public void generateSharableRecordings(List<Recording> recordings,
            IDashcamManager.RecordingsReadyCallback recordingsReadyCallback) {
        mDashcamManager.generateSharableRecordings(recordings,
                sharableRecordings -> {
                    setSharableRecordings(sharableRecordings);
                    recordingsReadyCallback.onRecordingsReady(sharableRecordings);
                });
    }

    /** Attempts to eject drive. Callback returns success boolean */
    public void ejectDrive(StorageVolume volume, Consumer<Boolean> callback) {
        mStorageRepo.ejectVolume(getApplication(), volume, callback);
    }

    /** Returns bool isStorageAvailable */
    public boolean hasStorageAvailable() {
        return mDashcamManager.isStorageAvailable();
    }
}
