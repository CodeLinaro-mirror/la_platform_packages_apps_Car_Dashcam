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

package com.android.car.dashcam.recording;

import static com.android.car.dashcam.recording.RecordingState.GLOBAL_CLIENT;
import static com.android.car.dashcam.recording.RecordingState.STATE_ERROR;
import static com.android.car.dashcam.recording.RecordingState.STATE_ERROR_NO_STORAGE;
import static com.android.car.dashcam.recording.RecordingState.STATE_FINISHED;
import static com.android.car.dashcam.recording.RecordingState.STATE_READY;
import static com.android.car.dashcam.recording.RecordingState.STATE_RECORDING;
import static com.android.car.dashcam.recording.RecordingState.STATE_UNAVAILABLE;
import static com.android.car.dashcam.sink.frame.IFrameRecorder.BIT_RATE;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteException;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.car.dashcam.config.Config;
import com.android.car.dashcam.config.ConfigCamera;
import com.android.car.dashcam.config.ConfigReader;
import com.android.car.dashcam.recording.playlist.M3u8PlaylistReader;
import com.android.car.dashcam.recording.playlist.M3u8PlaylistWriter;
import com.android.car.dashcam.service.IStreamModule;
import com.android.car.dashcam.service.R;
import com.android.car.dashcam.sink.frame.FrameRecorderSink;
import com.android.car.dashcam.source.SensorGroup;
import com.android.car.dashcam.source.SensorSource;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.source.frame.SensorFrameSource;
import com.android.car.dashcam.utils.ExternalStorageUtils;
import com.android.car.dashcam.utils.FileUtils;
import com.android.car.dashcam.utils.FixedSizeCircularList;
import com.android.car.dashcam.utils.SensorUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Orchestrates recordings - Preroll, Recording Requests, snapshots.
 */
public class RecordingOrchestrator {

    private static final String TAG = RecordingOrchestrator.class.getSimpleName();
    private static final int PREROLL_SESSION_ID = 0;
    private static final long PREROLL_GROUP_ID = 0;
    private static final Long DEFAULT_PREROLL_LENGTH_MS = 15_000L;
    private static final Long DEFAULT_SEGMENT_LENGTH_MS = 5_000L;
    private static final String ENCODING = "video/avc";
    private static final String FILE_TIME_FORMAT = "yyyyMMddHHmmssSSS";
    private long mSegmentLengthMs = 5_000; // 5 seconds
    private long mMaxStorageUsageBytes = 500 * 1024 * 1024; // 500 MB
    private long mFileAgeThresholdMs = 7 * 24 * 60 * 60 * 1000; // 7 days
    private static final int LOOP_WHAT = 80085;
    //How many times can the recorder die before we consider it in a bad state.
    private static final int REBUILD_LIMIT = 5;
    private final Context mContext;
    private final IStreamModule mStreamService;
    private final Handler mHandler;
    //TODO: Make a map of mCameraStateMap to client.
    private final Map<CameraDescription, CameraRecordingState> mCameraStateMap = new HashMap<>();

    /** Maps a recording to the request that started the recording */
    private final Map<Recording, RecordingRequest> mRecordingToRequestsMap = new HashMap<>();
    private RecordingStateListener mRecordingStateListener;
    private final List<SensorGroup> mSensorGroups;

    /**
     * Recording Orchestrator that handles pre roll and recordings for default RecordingService
     *
     * @param context       Context for grabbing config xml.
     * @param sensorGroups  List of groups supported by Stream Service.
     * @param streamService Stream service implementation.
     */
    public RecordingOrchestrator(Context context, List<SensorGroup> sensorGroups,
            IStreamModule streamService) {
        this.mContext = context;
        this.mSensorGroups = sensorGroups;
        this.mStreamService = streamService;

        HandlerThread ht = new HandlerThread("RecordingOrchestrator");
        ht.start();
        mHandler = new Handler(ht.getLooper());
    }

    /** Initializes the recording orchestrator */
    public void init() {
        pruneRecordings();
        pruneOrphanedMP4Files();

        //Check if we have external to write to.
        boolean storageWritable = ExternalStorageUtils.isStorageWritable(mContext);

        if (!storageWritable) {
            RecordingState initialState = createInitialRecordingState(null);
            notifyRecordingState(initialState, GLOBAL_CLIENT, STATE_ERROR_NO_STORAGE);

            Log.e(TAG, "No storage available, can't record!!!");
            return;
        }

        setDefaults(mContext);

        Config config = loadConfig();
        buildSupportedCameras(config);

        RecordingState initialState = createInitialRecordingState(null);
        notifyRecordingState(initialState, GLOBAL_CLIENT, STATE_READY);

        // Start main loop for updating segment files and m3u8 and recordings.
        mHandler.postDelayed(this::onNewSegments, LOOP_WHAT, mSegmentLengthMs);
    }

    private void setDefaults(@NonNull Context context) {
        int maxAgeDays = context.getResources().getInteger(R.integer.max_age_days);
        mFileAgeThresholdMs = maxAgeDays * 24L * 60 * 60 * 1000; //Days to ms
        int segmentLengthSecs = context.getResources().getInteger(R.integer.segment_length_seconds);
        mSegmentLengthMs = segmentLengthSecs * 1000L; //seconds to ms
        int maxStorageMb = context.getResources().getInteger(R.integer.max_storage_mb);
        mMaxStorageUsageBytes = maxStorageMb * 1024L * 1024L; // mb to bytes
    }

    private Config loadConfig() {
        Config config = ConfigReader.readConfig(mContext);

        if (config == null) {
            Log.w(TAG, "No configuration found ");
            return null;
        }

        return ConfigReader.readConfig(mContext);
    }

    private void buildSupportedCameras(@Nullable Config config) {
        List<CameraDescription> cameras = mStreamService.getSupportedCameraDescriptions();
        cameras.forEach(it -> buildSink(it, config));
    }

    private void buildSink(CameraDescription camera, Config config) {
        long prerollLengthMs = getPreroll(config, camera);

        RecordingState state = createInitialRecordingState(camera);

        if (mRecordingStateListener != null) {
            mRecordingStateListener.onStateUpdate(state);
        }

        // Create initial file
        File file;
        try {
            file = getFileForSegment(camera);
        } catch (IOException e) {
            Log.e(TAG, "Failed to create initial recording file, aborting");
            return;
        }

        FrameRecorderSink sink = getSink(camera, file);
        int default_segments = (int) (DEFAULT_PREROLL_LENGTH_MS / DEFAULT_SEGMENT_LENGTH_MS);

        int segments = Math.max((int) (mSegmentLengthMs / prerollLengthMs), default_segments);

        CameraRecordingState cameraRecordingState =
                new CameraRecordingState(camera,
                        segments,
                        createInitialRecordingState(camera),
                        sink);

        mCameraStateMap.put(camera, cameraRecordingState);
    }

    private long getPreroll(Config prerollConfig, CameraDescription camera) {

        if (prerollConfig == null || prerollConfig.getPreroll() == null) {
            Log.w(TAG, "No preroll configuration found in config");
            return DEFAULT_PREROLL_LENGTH_MS;
        }

        return prerollConfig.getPreroll().getCameras().stream()
                .filter(it -> it.getCameraId().equals(camera.getSensorId()))
                .findAny()
                .filter(Objects::nonNull)
                .map(ConfigCamera::getPrerollLengthMs)
                .orElse(DEFAULT_PREROLL_LENGTH_MS);
    }

    private FrameRecorderSink getSink(CameraDescription camera, File initialFile) {
        // Set up source and sink and start recording.
        SensorFrameSource sensorSource = (SensorFrameSource) getSource(camera.getSensorId(),
                mSensorGroups);

        if (sensorSource == null) {
            Log.e(TAG, "buildSink-> Failed to get source: " + camera.getName());
            //Camera not supported, stop trying to build, add to error list
            return null;
        }

        FrameRecorderSink sensorSink = new FrameRecorderSink(sensorSource, initialFile);
        sensorSink.start();

        return sensorSink;
    }

    private Recording createInitialRecording(RecordingRequest request, CameraDescription camera,
            String clientId) {
        return new Recording(camera.getSensorId(), clientId, null, null, request.getTimeStamp(),
                String.format(Locale.getDefault(), "%d:%d", camera.getResolution()[0],
                        camera.getResolution()[1]), mSegmentLengthMs,
                request.getRecordingLength(), ENCODING, BIT_RATE,
                request.getLocation(), request.getSessionId(), getActiveGroupIdOrGenerate(),
                new HashMap<>(), new HashMap<>(), -1L);
    }

    private RecordingState createInitialRecordingState(@Nullable CameraDescription camera) {
        return new RecordingState(PREROLL_SESSION_ID, PREROLL_GROUP_ID,
                camera != null ? camera.getSensorId() : -1, null, STATE_READY);
    }

    /** Returns true if the sink is present and running, otherwise returns false and rebuilds */
    private boolean checkAndRebuildSinkIfNeeded(CameraRecordingState cameraRecordingState) {
        if (cameraRecordingState.getRecorderSink() != null
                && cameraRecordingState.getRecorderSink().isRunning()) {
            return true;
        } else {
            CameraDescription camera = cameraRecordingState.getCameraDescription();

            int rebuilds = cameraRecordingState.getRebuildCount() + 1;
            cameraRecordingState.setRebuildCount(rebuilds);

            if (rebuilds >= REBUILD_LIMIT) {
                //We reached limit, let's remove camera and cancel requests
                cameraRecordingState.setIsInErrorState(true);
                cameraRecordingState.setRecorderSink(null);

                List<Recording> recordingsForCamera =
                        new ArrayList<>(cameraRecordingState.getActiveRecordings());

                for (int i = 0; i < recordingsForCamera.size(); i++) {
                    cancelRecordingRequest(recordingsForCamera.get(i).getSessionId());
                }

                cameraRecordingState.getActiveRecordings().clear();
            } else {
                File file;
                try {
                    file = getFileForSegment(camera);
                } catch (IOException e) {
                    Log.e(TAG, "Failed to create initial recording file, aborting");
                    return false;
                }

                // Stop current bad sink.
                if (cameraRecordingState.getRecorderSink() != null) {
                    cameraRecordingState.getRecorderSink().stop();
                }

                // Start new sink.
                FrameRecorderSink sink = getSink(camera, file);
                cameraRecordingState.setRecorderSink(sink);
            }

            return false;
        }
    }

    /** Main recording loop. */
    private void onNewSegments() {
        for (CameraRecordingState cameraRecordingState : mCameraStateMap.values()) {
            //TODO: Check if camera is enabled.
            if (cameraRecordingState.isInErrorState()) continue;

            if (checkAndRebuildSinkIfNeeded(cameraRecordingState)) {
                onNewSegment(cameraRecordingState);
            }
        }

        mHandler.postDelayed(this::onNewSegments, LOOP_WHAT, mSegmentLengthMs);
    }

    /** Main lifting for recording. Updates state & files for recording, and metadata. */
    private void onNewSegment(CameraRecordingState cameraRecordingState) {
        RecordingState recordingState = cameraRecordingState.getRecordingState();
        FrameRecorderSink recorder = cameraRecordingState.getRecorderSink();
        CameraDescription camera = cameraRecordingState.getCameraDescription();

        // Recorder is dead or not init.
        if (recorder == null || !recorder.isRunning()) {
            Log.e(TAG, String.format(Locale.getDefault(),
                    "onNewSegment camera: %s error recorder = null",
                    camera.getName()));
            notifyRecordingState(recordingState, RecordingState.GLOBAL_CLIENT, STATE_ERROR);
            return;
        }

        // Update file for new segment
        File file;
        try {
            file = getFileForSegment(camera);
        } catch (IOException e) {
            Log.e(TAG, "onNewSegment getFileForSegment failed!" + e.getMessage());
            notifyRecordingState(recordingState, RecordingState.GLOBAL_CLIENT, STATE_ERROR);
            return;
        }

        if (file == null) {
            //Serious error here, we can't continue to record
            Log.e(TAG, "onNewSegment new file is null!");
            return;
        }

        //Add the file to list of files in the current recording.
        cameraRecordingState.getCurrentRecordingFiles().add(file);
        //Update the file with the sink. This file we will either hand to the pre roll or active
        // recording to be saved in the m3u8
        cameraRecordingState.getRecorderSink().updateFile(file);

        //Clean up recordings if needed.
        long totalStorageUsageBytes = calculateStorageUsage();
        while (totalStorageUsageBytes > mMaxStorageUsageBytes) {
            totalStorageUsageBytes = deleteOldestRecordings(totalStorageUsageBytes);
        }

        // Check if recording mode or pre roll mode for this camera.
        boolean hasActiveRecordings = !cameraRecordingState.getActiveRecordings().isEmpty()
                && cameraRecordingState.getActiveRecordings().stream()
                .allMatch(Recording::isActive);

        synchronized (this) {

            if (hasActiveRecordings) {
                Set<Recording> activeRecordings = cameraRecordingState.getActiveRecordings();

                // Update the recording length,
                //  we add until there are no active recordings for camera.
                recordingState.setCurrRecordingLengthSeconds(
                        recordingState.getCurrRecordingLengthSeconds() + (mSegmentLengthMs / 1000));
                for (Recording activeRecording : activeRecordings) {
                    if (activeRecording.isActive()) {
                        // Calculates with previous segments.
                        //  We don't add current to this if complete.
                        boolean isRecordingComplete = isRecordingComplete(activeRecording);

                        if (isRecordingComplete) {
                            //Cleans up the state, and recording group list.
                            completeRecording(cameraRecordingState, activeRecording);

                            //Notify we are ready for new recordings.
                            notifyRecordingState(recordingState, RecordingState.GLOBAL_CLIENT,
                                    STATE_READY);
                        } else {
                            try {
                                // Add new segments to active recording, which also writes to m3u8.
                                long now = getTimestampFromFile(file);
                                activeRecording.addSegment(file, now);
                                notifyRecordingState(recordingState, RecordingState.GLOBAL_CLIENT,
                                        STATE_RECORDING);
                            } catch (IOException e) {
                                Log.e(TAG, "Failed to add new segment to m3u8 playlist: " + e);
                                notifyRecordingState(recordingState, RecordingState.GLOBAL_CLIENT,
                                        STATE_ERROR);
                            }
                        }

                        // We pruned recordings before, now prune segments
                        while (totalStorageUsageBytes >= mMaxStorageUsageBytes) {
                            totalStorageUsageBytes = deleteOldestSegments(activeRecording,
                                    totalStorageUsageBytes);
                        }
                    } else {
                        // Remove the inactive recordings - should never be here, they get cleaned
                        // up when marked inactive.
                        activeRecordings.remove(activeRecording);
                    }
                }
            } else {
                // Update the pre roll.
                FixedSizeCircularList<File> queueFiles = cameraRecordingState.getPrerollQueue();

                // FixedSizeCircularList returns the overflow if present
                File overflowFile = queueFiles.add(file);

                if (overflowFile != null) {
                    try {
                        FileUtils.deleteFile(overflowFile);
                    } catch (IOException e) {
                        Log.e(TAG, "Failed to delete queue file");
                        notifyRecordingState(recordingState, RecordingState.GLOBAL_CLIENT,
                                STATE_ERROR);
                        // We gotta crash otherwise on disk buffer will fill up storage.
                        throw new RuntimeException(e);
                    }
                }
            }
        }
    }

    private void completeRecording(CameraRecordingState cameraRecordingState, Recording recording) {
        synchronized (this) {
            //End the session for the recording.
            recording.endSession();

            RecordingRequest request = mRecordingToRequestsMap.get(recording);

            // Notify listener we have completed this recording
            notifyRecordingState(cameraRecordingState.getRecordingState(),
                    RecordingState.GLOBAL_CLIENT, STATE_FINISHED);

            if (request != null) {
                try {
                    request.getRecordingRequestResultListener().onResult(recording, null);
                } catch (RemoteException remoteException) {
                    Log.w(TAG, "RecordingRequestResultListener Remote Exception");
                    notifyRecordingState(cameraRecordingState.getRecordingState(),
                            RecordingState.GLOBAL_CLIENT, STATE_ERROR);
                }
            }

            cameraRecordingState.getActiveRecordings().remove(recording);
            mRecordingToRequestsMap.remove(recording);

            if (!cameraRecordingState.getActiveRecordings().isEmpty()) {
                // Notify that there are still active recordings after this one finished.
                notifyRecordingState(cameraRecordingState.getRecordingState(),
                        RecordingState.GLOBAL_CLIENT, STATE_RECORDING);
            } else if (!cameraRecordingState.isInErrorState()) {
                // Start new fresh state.
                RecordingState state = createInitialRecordingState(
                        cameraRecordingState.getCameraDescription());
                cameraRecordingState.setRecordingState(state);
                mCameraStateMap.put(cameraRecordingState.getCameraDescription(),
                        cameraRecordingState);
            }
        }
    }

    private void notifyRecordingState(RecordingState recordingState, String clientId,
            int stateUpdate) {
        String oldClientId = recordingState.getClientId();
        int oldState = recordingState.getState();

        recordingState.setClientId(clientId);
        recordingState.setState(stateUpdate);

        if (mRecordingStateListener != null) {
            mRecordingStateListener.onStateUpdate(recordingState);
        }

        recordingState.setState(oldState);
        recordingState.setClientId(oldClientId);
    }

    /**
     * Handles a recording request.
     *
     * @param request  to be handled
     * @param clientId the calling client package
     * @return the recording session
     */
    public long handleNewRecordingRequest(@NonNull RecordingRequest request, String clientId) {
        CameraDescription camera;
        camera = mStreamService.getCameraDescription(request.getSensorId());
        CameraRecordingState cameraRecordingState = mCameraStateMap.get(camera);

        // Check if the requested camera is supported.
        if (camera == null
                || cameraRecordingState == null
                || cameraRecordingState.isInErrorState()) {
            Log.w(TAG, "Recording request camera not supported");
            return STATE_UNAVAILABLE; // Camera not supported
        }

        // Grab all recordings ongoing for this camera.
        Set<Recording> recordingsForCamera = cameraRecordingState.getActiveRecordings();

        // Check if we have a recording for same camera and client.
        Recording activeRecording = recordingsForCamera.stream()
                .filter(it -> it.getClientId().equals(clientId))
                .filter(Recording::isActive)
                .findAny()
                .orElse(null);

        RecordingRequest activeRequest = request;

        long newReqTimestamp = request.getTimeStamp();

        // Active recording means we have a recording for same camera same client.
        if (activeRecording != null && mRecordingToRequestsMap.containsKey(activeRecording)) {
            activeRequest = mRecordingToRequestsMap.get(activeRecording);
            activeRequest.setSessionId(activeRecording.getSessionId());
            calculateNewRecordingTime(activeRequest, request);
        } else {
            // We do not have an ongoing recording the same camera and client, so we make a new one.
            activeRecording = buildNewRecording(cameraRecordingState, request, clientId);
            cameraRecordingState.getActiveRecordings().add(activeRecording);
        }

        // Update the state - eventually the state will be mapped to client
        cameraRecordingState.getRecordingState().setSessionId(activeRequest.getSessionId());
        cameraRecordingState.getRecordingState().setGroupId(activeRecording.getGroupId());
        cameraRecordingState.getRecordingState().setState(STATE_RECORDING);

        // Trigger is always updated to the latest trigger, we can make this a set/list instead.
        cameraRecordingState.getRecordingState().setTrigger(activeRequest.getTrigger());
        cameraRecordingState.getRecordingState().setClientId(clientId);

        activeRecording.setSessionId(activeRequest.getSessionId());
        activeRecording.setLocation(activeRequest.getLocation());
        activeRecording.setClientId(clientId);

        //Write the meta data element for use in timelines, more fine-tuned that just segments.
        String triggerName = activeRequest.getTrigger().getTriggerName();
        try {
            activeRecording.addEvent(triggerName, newReqTimestamp);
        } catch (IOException e) {
            Log.w(TAG, "Failed to write playlist meta data element");
        }

        // Add mapping between recording and request
        mRecordingToRequestsMap.put(activeRecording, activeRequest);

        notifyRecordingState(cameraRecordingState.getRecordingState(), clientId, STATE_RECORDING);

        // Return either the previous session if same trigger, or the new session if new recording.
        return activeRequest.getSessionId();
    }

    private void calculateNewRecordingTime(RecordingRequest activeRequest,
            RecordingRequest newRequest) {
        if (activeRequest == null || newRequest == null) return;

        long newReqTimestamp = newRequest.getTimeStamp();

        // We need to update the length.
        if (activeRequest.getRecordingLength().getLengthType() != RecordingLength.INDEFINITE
                && newRequest.getRecordingLength().getLengthType() != RecordingLength.INDEFINITE) {
            long activeRecordingEndTime = activeRequest.getRecordingLength().getLengthMs()
                    + activeRequest.getTimeStamp();
            long newRequestEndTime = newRequest.getRecordingLength().getLengthMs()
                    + newReqTimestamp;
            if (newRequestEndTime > activeRecordingEndTime) {
                long diffToAdd = newRequestEndTime - activeRecordingEndTime;
                long newLength = newRequest.getRecordingLength().getLengthMs() + diffToAdd;
                activeRequest.getRecordingLength().setLengthMs(newLength);
            }
        } else {
            // We are indefinite.
            activeRequest.getRecordingLength().setLengthType(RecordingLength.INDEFINITE);
        }
    }

    private Recording buildNewRecording(CameraRecordingState cameraRecordingState,
            RecordingRequest request, String clientId) {

        Recording recording = createInitialRecording(request,
                cameraRecordingState.getCameraDescription(), clientId);

        int minSizePreRoll = cameraRecordingState.getPrerollQueue().capacity();

        //Get pre roll from pre roll queue
        FixedSizeCircularList<File> prerollQueue = new FixedSizeCircularList<>(minSizePreRoll);
        prerollQueue.addAll(
                cameraRecordingState.getPrerollQueue()
                .stream()
                .collect(Collectors.toList()));

        if (prerollQueue.size() < minSizePreRoll) {
            int diff = minSizePreRoll - prerollQueue.size();
            List<File> additionalFiles = cameraRecordingState.getCurrentRecordingFiles()
                    .stream()
                    .filter(file -> !prerollQueue.contains(file)) // Prevent adding duplicates
                    .limit(diff)
                    .collect(Collectors.toList());
            prerollQueue.addAll(additionalFiles);
        }

        //Add pre roll to current recording group files
        cameraRecordingState.getCurrentRecordingFiles()
                .addAll(prerollQueue.stream().collect(Collectors.toList()));

        //Creates thumbnail, adds file to state, need to make thumbnail before building playlist
        createThumbnail(recording, cameraRecordingState);

        // Create playlist, add preroll, add to recording, create thumbnail add to recording.
        buildPlaylist(cameraRecordingState, recording,
                prerollQueue.stream().collect(Collectors.toList()));

        // If we are in a new recording, we need to add to active recordings.
        cameraRecordingState.getActiveRecordings().add(recording);

        //Clear the pre roll, so we don't delete any of the renamed files.
        cameraRecordingState.getPrerollQueue().clear();

        return recording;
    }

    /**
     * Builds the thumbnail, the playlist from the pre roll and sets the start time from the
     * first pre roll file creation time.
     */
    private void buildPlaylist(CameraRecordingState cameraRecordingState,
            Recording recording, List<File> preroll) {
        if (recording.getM3u8File() == null || recording.getThumbnailUri() == null) {
            try {

                // This is default the request time but we need to set at the begin of pre roll.
                long startTimestamp = recording.getStartTimestampMs();
                for (File file : preroll) {
                    startTimestamp = Math.min(startTimestamp, getTimestampFromFile(file));
                }

                recording.setStartTimestampMs(startTimestamp);

                //Using state and preroll makes the m3u8 file and adds it to meta data
                createM3U8File(recording, cameraRecordingState);

                // Write header - start time, thumbnail, location, codec etc.
                recording.setHeader();

                // Add the pre roll to the playlist.
                for (File file : preroll) {
                    long timestamp = getTimestampFromFile(file);
                    recording.addSegment(file, timestamp);
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
    }

    private boolean isRecordingComplete(Recording recording) {
        if (recording.getRecordingLength().getLengthType() == RecordingLength.INDEFINITE) {
            return false;
        }

        long now = ZonedDateTime.now().toInstant().toEpochMilli();
        return (recording.getRecordingLength().getLengthMs() + recording.getStartTimestampMs())
                < now;
    }

    /** Returns recording associated with unique sessionId */
    public Recording getActiveRecording(@RecordingSession long sessionId) {

        Optional<Recording> activeRecording = mRecordingToRequestsMap.keySet()
                .stream()
                .filter((it) -> it.getSessionId() == sessionId)
                .findFirst();

        return activeRecording.orElse(null);
    }

    /** Cancels RecordingRequest for the specified session Id */
    public Recording cancelRecordingRequest(@RecordingSession long sessionId) {

        Optional<Recording> completedRecording = mRecordingToRequestsMap.keySet()
                .stream()
                .filter((it) -> it.getSessionId() == sessionId)
                .findFirst();

        if (completedRecording.isPresent()) {
            CameraDescription camera;

            camera = mStreamService.getCameraDescription(completedRecording.get().getSensorId());
            CameraRecordingState cameraRecordingState = mCameraStateMap.get(camera);
            RecordingState state = Objects.requireNonNull(cameraRecordingState).getRecordingState();

            if (state == null) {
                Log.w(TAG, "RecordingRequestResultListener null state for session");
                return completedRecording.get();
            }

            // State is handled here.
            completeRecording(cameraRecordingState, completedRecording.get());
        }

        return null;
    }

    public List<RecordingRequest> getActiveRecordingRequests() {
        return List.copyOf(mRecordingToRequestsMap.values());
    }

    private long generateNewGroupId() {
        return Math.abs(UUID.randomUUID().getLeastSignificantBits());
    }

    /** If there is not active groupId, generates a new one and returns it */
    private long getActiveGroupIdOrGenerate() {
        long groupId = getActiveGroupId();

        if (groupId == PREROLL_GROUP_ID) {
            groupId = generateNewGroupId();
        }

        return groupId;
    }

    /** If there is a current groupId, returns it, otherwise returns PREROLL_GROUP */
    private long getActiveGroupId() {
        return mCameraStateMap.values().stream()
                .map(CameraRecordingState::getActiveRecordings)
                .flatMap(Set::stream)
                .filter(Recording::isActive)
                .findAny()
                .map(Recording::getGroupId)
                .orElse(PREROLL_GROUP_ID);
    }

    private long calculateStorageUsage() {
        File storageDirectory = getExternalFileLocation();
        if (storageDirectory == null
                || !storageDirectory.exists()
                || !storageDirectory.isDirectory()) {
            Log.w(TAG, "Storage directory not available or not a directory.");
            return 0;
        }

        File[] files = storageDirectory.listFiles();
        if (files == null) {
            return 0; // No files to calculate size for
        }

        long totalSize = 0;
        for (File file : files) {
            if (file.isFile()) {
                totalSize += file.length();
            }
        }
        return totalSize;
    }

    private long calculateRecordingSize(Recording recording) {
        long size = 0;
        try {
            File m3u8File = new File(recording.getM3u8File());
            List<String> segmentFilePaths = M3u8PlaylistReader.parsePlaylistToFiles(m3u8File);
            if (segmentFilePaths == null) {
                return size;
            }
            for (String segmentFilePath : segmentFilePaths) {
                File segmentFile = new File(segmentFilePath);
                if (segmentFile.exists()) {
                    size += segmentFile.length();
                }
            }
            if (m3u8File.exists()) {
                size += m3u8File.length();
            }
            if (recording.getThumbnailUri() != null) {
                File thumbnailFile = new File(recording.getThumbnailUri());
                if (thumbnailFile.exists()) {
                    size += thumbnailFile.length();
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Error calculating recording size: " + e.getMessage());
            return size;
        }
        return size;
    }

    /** Retrieves a list of all M3U8 playlist files from the external video storage directory. */
    public List<Recording> getAllRecordings() {
        File externalVideoDirectory = getExternalFileLocation();

        if (externalVideoDirectory == null
                || !externalVideoDirectory.exists()
                || !externalVideoDirectory.isDirectory()) {
            Log.w(TAG, "External video directory not available or not a directory.");
            return Collections.emptyList(); // Return an empty list
        }

        File[] files = externalVideoDirectory.listFiles((dir, name) -> name.endsWith(".m3u8"));
        List<Recording> list = new ArrayList<>();

        if (files != null) {
            list.addAll(Arrays.stream(files)
                    .map(M3u8PlaylistReader::extractRecordingMetadata)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList()));
        }

        return list;
    }

    /** Deletes files on disk for specified recordingMetaData */
    public boolean deleteRecording(Recording recording) {
        synchronized (this) {
            if (recording == null) {
                Log.w(TAG, "Invalid recording metadata for deletion.");
                return false;
            }

            if (recording.isActive()) {
                Log.w(TAG, "Cannot delete an active recording.");
                return false;
            }

            try {
                File m3u8File = new File(recording.getM3u8File());

                // Parse the M3U8 playlist to get video segment file paths
                List<String> segmentFilePaths = M3u8PlaylistReader.parsePlaylistToFiles(m3u8File);

                //Delete the recording from mappings so we can calculate if there are any shared
                // files
                CameraDescription camera = mStreamService.getCameraDescription(
                        recording.getSensorId());

                CameraRecordingState cameraRecordingState = mCameraStateMap.get(camera);

                //Clean up state in the case it's still in the state and not active.
                if (cameraRecordingState != null) {
                    cameraRecordingState.getActiveRecordings().remove(recording);
                }

                //Remove from mapping
                mRecordingToRequestsMap.remove(recording);

                // Delete thumbnail file if it exists
                if (recording.getThumbnailUri() != null) {
                    if (!FileUtils.deleteFile(new File(recording.getThumbnailUri()))) {
                        Log.w(TAG, "Failed to delete thumbnail file.");
                        return false;
                    }
                }

                // Delete the M3U8 playlist file
                if (!FileUtils.deleteFile(m3u8File)) {
                    Log.w(TAG, "Failed to delete M3U8 file.");
                    return false;
                }

                if (segmentFilePaths == null) return true;

                // Delete segments.
                for (String filePath : segmentFilePaths) {
                    File file = new File(filePath);
                    if (!isFileInActiveRecording(file) && !isFileInSavedRecording(file)) {
                        boolean result = FileUtils.deleteFile(file);
                        if (!result) {
                            Log.w(TAG, "Failed to delete segment file: " + filePath);
                        }
                    } else {
                        Log.v(TAG, "Will not delete file, in another recording: " + filePath);
                    }
                }

            } catch (IOException e) {
                Log.e(TAG, "Error deleting recording: " + e.getMessage());
                return false;
            }

            // empty state to just trigger a UI refresh on delete.
            RecordingState state = new RecordingState(PREROLL_SESSION_ID, -1, -1, null,
                    RecordingState.STATE_DELETE);

            notifyRecordingState(state, recording.getClientId(), RecordingState.STATE_DELETE);
        }

        return true;
    }

    private boolean isFileInActiveRecording(File file) {
        for (CameraRecordingState cameraState : mCameraStateMap.values()) {
            Set<Recording> recordings = cameraState.getActiveRecordings();
            for (Recording recording : recordings) {
                if (recording.isActive()
                        && recording.getRecordedSegments().containsKey(file.getAbsolutePath())) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isFileInSavedRecording(File segmentFile) {
        List<Recording> recordings = getAllRecordings();
        for (Recording recording : recordings) {
            boolean fileInRecording = recording.getRecordedSegments().keySet()
                    .stream()
                    .anyMatch(segment -> new File(segment).getAbsolutePath()
                            .equals(segmentFile.getAbsolutePath()));
            if (fileInRecording) {
                return true;
            }
        }
        return false;
    }

    private long deleteOldestRecordings(long currentStorageUsageBytes) {
        List<Recording> recordings = new ArrayList<>(getAllRecordings());

        // Sort recordings by start time in ascending order (oldest first)
        recordings.sort(Comparator.comparingLong(Recording::getStartTimestampMs));

        for (Recording recording : recordings) {
            long delSize = calculateRecordingSize(recording);

            if (deleteRecording(recording)) {
                // Update current storage usage
                currentStorageUsageBytes -= delSize;
                if (currentStorageUsageBytes < mMaxStorageUsageBytes) {
                    break; // Stop deleting if the limit is no longer exceeded
                }
            } else {
                Log.e(TAG, "deleteOldestRecordings file delete failed");
            }
        }

        return currentStorageUsageBytes;
    }

    private long deleteOldestSegments(Recording recording, long totalStorageUsageBytes) {
        Log.e(TAG, "deleteOldestSegments called");

        List<String> segments = new ArrayList<>(recording.getRecordedSegments().keySet());
        List<File> segmentFilesToRemove = new ArrayList<>();

        for (String segment : segments) {
            File segmentFile = new File(segment);
            if (segmentFile.delete()) {
                Log.e(TAG, "deleteOldestSegments " + segmentFile + " deleted");

                totalStorageUsageBytes -= segmentFile.length();
                segmentFilesToRemove.add(segmentFile);

                if (totalStorageUsageBytes < mMaxStorageUsageBytes) {
                    break;
                }
            } else {
                // We have serious issue, will probably fill up storage and crash :(
                Log.e(TAG, "deleteOldestSegments file delete failed, aborting ");
                throw new RuntimeException("Failed to delete file, aborting.");
            }
        }

        segmentFilesToRemove.forEach(recording::removeSegment);

        // We removed all the segments from a recording or it's empty
        if (segmentFilesToRemove.size() == segments.size()) {
            long delSize = calculateRecordingSize(recording);
            if (deleteRecording(recording)) {
                totalStorageUsageBytes -= delSize;
            }
        }

        // empty state to just trigger a UI refresh on delete.
        RecordingState state = new RecordingState(PREROLL_SESSION_ID, -1, -1, null,
                RecordingState.STATE_DELETE);

        notifyRecordingState(state, recording.getClientId(), RecordingState.STATE_DELETE);

        return totalStorageUsageBytes;
    }

    /** Deletes files older than age threshold and then oldest files until at or under max size */
    private void pruneRecordings() {
        Instant now = Instant.now();
        long currentTime = now.toEpochMilli();

        //Close out recordings that were never closed.
        List<Recording> recordings = new ArrayList<>(getAllRecordings());
        recordings.forEach(recording -> {
            if (recording.isActive()) recording.endSession();
        });

        File storageDirectory = getExternalFileLocation();

        if (storageDirectory == null
                || !storageDirectory.exists()
                || !storageDirectory.isDirectory()) {
            Log.w(TAG, "Storage directory not available or not a directory.");
            return;
        }

        File[] files = storageDirectory.listFiles();
        if (files == null || files.length == 0) {
            return; // No files to clean up
        }

        long totalSize = calculateStorageUsage();

        // Delete files older than the age threshold
        for (File file : files) {
            if (file.isFile()
                    && !isFileInActiveRecording(file)
                    && (currentTime - file.lastModified()) > mFileAgeThresholdMs) {
                Log.v(TAG, "Deleting old file: " + file.getName());
                if (file.delete()) {
                    totalSize -= file.length();
                } else {
                    Log.w(TAG, "Failed to delete file: " + file.getName());
                }
            }
        }

        //Delete oldest recordings
        if (totalSize > mMaxStorageUsageBytes) {
            totalSize = deleteOldestRecordings(totalSize);
        }

        // Delete oldest files until total size is within limit
        if (totalSize > mMaxStorageUsageBytes) {
            // Sort files by last modified time in ascending order (oldest first), modified and
            // not created so m3u8 is deleted last as it will be modified last in a recording.
            Arrays.sort(files, Comparator.comparingLong(File::lastModified));

            for (File file : files) {
                if (file.isFile()
                        && file.exists()
                        && !isFileInActiveRecording(file)
                        && totalSize > mMaxStorageUsageBytes) {
                    Log.v(TAG, "Deleting file to free up space: " + file.getName());
                    if (file.delete()) {
                        totalSize -= file.length();
                    } else {
                        Log.w(TAG, "Failed to delete file: " + file.getName());
                    }
                }
            }
        }
    }

    /** Removes mp4 files that are not contained in a m3u8, most likely old pre roll */
    private void pruneOrphanedMP4Files() {
        File storageDirectory = getExternalFileLocation();

        if (storageDirectory == null
                || !storageDirectory.exists()
                || !storageDirectory.isDirectory()) {
            Log.w(TAG, "Storage directory not available or not a directory.");
            return;
        }

        File[] files = storageDirectory.listFiles((dir, name) -> name.endsWith(".mp4"));
        if (files == null) {
            return;
        }

        List<Recording> recordingMetaDataList = getAllRecordings();

        List<File> m3u8Files = recordingMetaDataList
                .stream()
                .map(it -> new File(it.getM3u8File()))
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        List<String> thumbnails = recordingMetaDataList
                .stream()
                .map(Recording::getThumbnailUri)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        for (File file : files) {
            String filePath = file.getAbsolutePath();
            boolean isReferencedInPlaylist = m3u8Files.stream().anyMatch(m3u8File -> {
                try {
                    return Objects.requireNonNull(
                            M3u8PlaylistReader.parsePlaylistToFiles(m3u8File)).contains(filePath);
                } catch (IOException e) {
                    Log.w(TAG, "Error parsing M3U8 playlist: " + e.getMessage());
                    return false;
                }
            }) || thumbnails.contains(filePath);

            if (!isReferencedInPlaylist) {
                Log.i(TAG, "Deleting orphaned MP4 file: " + file.getName());
                if (!file.delete()) {
                    Log.w(TAG, "Failed to delete file: " + file.getName());
                }
            }
        }

        //Lastly, we want to clean up json files
        File[] jsonFiles = storageDirectory.listFiles((dir, name) -> name.endsWith(".json"));
        for (File file : jsonFiles) {
            if (!file.delete()) {
                Log.w(TAG, "Failed to delete file: " + file.getName());
            }
        }
    }

    /**
     * Returns whether this RecordingOrchestrator is running.
     */
    public boolean isRunning() {
        boolean hasSinks = mCameraStateMap.values().stream()
                .anyMatch(it -> it.getRecorderSink().isRunning());
        return mHandler != null && mHandler.hasMessages(LOOP_WHAT) && hasSinks;
    }

    /** Restart the recordings. */
    public void restart() {
        Log.w(TAG, "restart called, this means something went down and we are recovering...");
        cleanup();
        init();
    }

    /** Cleanup recorder */
    public void cleanup() {
        mHandler.getLooper().quit();
        mRecordingToRequestsMap.clear();
        mCameraStateMap.clear();

        pruneOrphanedMP4Files();
        pruneRecordings();
    }

    public void setRecordingStateListener(RecordingStateListener recorderService) {
        mRecordingStateListener = recorderService;
    }

    /**
     * Creates the playlist file and then writes the first elements, thumbnail, resolution etc.
     * Uses state from mCameraToStateMap to get relevant data.
     */
    private void createM3U8File(Recording recording, CameraRecordingState cameraRecordingState)
            throws IOException {
        File m3U8File = getFileForPlaylist(cameraRecordingState.getCameraDescription(),
                recording.getSessionId());
        recording.setM3u8File(m3U8File.getAbsolutePath());
        recording.setPlaylistWriter(new M3u8PlaylistWriter(m3U8File));
    }

    /**
     * Creates a thumbnail from the supplied camera.
     * Adds it to the state.
     */
    private void createThumbnail(Recording recording, CameraRecordingState cameraRecordingState) {
        FrameRecorderSink sink = cameraRecordingState.getRecorderSink();
        if (recording == null || sink == null) return;

        File thumbnailfile = getFileForThumbnail(cameraRecordingState.getCameraDescription(),
                recording.getSessionId());

        if (thumbnailfile == null) return;

        recording.setThumbnailUri(thumbnailfile.getAbsolutePath());

        sink.captureThumbnail(bitmap -> {
            try (FileOutputStream out = new FileOutputStream(thumbnailfile)) {
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out);
            } catch (IOException | NullPointerException e) {
                Log.w(TAG, "createThumbnail saving failed! " + e.getMessage());
            }
        });
    }

    /** Creates file for segment */
    private File getFileForSegment(CameraDescription camera) throws IOException {
        String time = currentTimeString();
        String mp4File = String.format(Locale.getDefault(), "%s-%s.mp4",
                camera.getName().trim().toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-zA-Z0-9_-]", "_"), time);
        File file;
        try {
            file = FileUtils.getOrCreateFile(getExternalFileLocation(), mp4File);
        } catch (IOException e) {
            Log.e(TAG,
                    "getFileForSegment -> getOrCreateFile failed: "
                            + mp4File + " : " + e.getMessage());
            return null;
        }

        return file;
    }

    /** Creates file for m3u8 file, uses sessionId as identifier in filename */
    private File getFileForPlaylist(CameraDescription camera, long sessionId) {
        String time = currentTimeString();
        String m3u8File = String.format(Locale.getDefault(), "%s-%s-%d.m3u8",
                camera.getName().trim().toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-zA-Z0-9_-]", "_"), time, sessionId);
        File file;
        try {
            file = FileUtils.getOrCreateFile(getExternalFileLocation(), m3u8File);
        } catch (IOException e) {
            Log.e(TAG, "getFileForPlaylist -> getOrCreateFile failed: " + e.getMessage());
            return null;
        }
        return file;
    }

    /** Creates file for thumbnail file, uses sessionId as identifier in filename */
    private File getFileForThumbnail(CameraDescription camera, long sessionId) {
        String time = currentTimeString();
        String bmpFile = String.format(Locale.getDefault(), "%s-%s-%d.jpg",
                camera.getName().trim().toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-zA-Z0-9_-]", "_"), time, sessionId);
        File file;
        try {
            file = FileUtils.getOrCreateFile(getExternalFileLocation(), bmpFile);
        } catch (IOException e) {
            Log.e(TAG, "getFileForThumbnail -> getOrCreateFile failed: " + e.getMessage());
            return null;
        }
        return file;
    }

    private File getExternalFileLocation() {
        File externalStorage = ExternalStorageUtils.getRecordingDirectory(mContext);

        if (externalStorage == null || !externalStorage.exists()) {
            Log.e(TAG, "External storage not available, no recordings possible!");
            return null;
        }

        return externalStorage;
    }

    private String currentTimeString() {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.systemDefault());
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(FILE_TIME_FORMAT);
        return now.format(formatter);
    }

    private String extractTimeString(String fileName) {
        // Assuming the format is "cameraName-yyyyMMddHHmmssSSS.mp4"
        int startIndex = fileName.lastIndexOf("-") + 1;
        int endIndex = fileName.lastIndexOf(".");

        if (startIndex > 0 && endIndex > startIndex) {
            return fileName.substring(startIndex, endIndex);
        }

        return null;
    }

    private long getTimestampFromFile(File file) {
        String fileName = file.getName();
        String timeString = extractTimeString(fileName);

        if (timeString != null) {
            return parseTimeString(timeString);
        }

        return file.lastModified();
    }

    private long parseTimeString(String timeString) {
        try {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern(FILE_TIME_FORMAT);
            ZonedDateTime zonedDateTime = ZonedDateTime.parse(timeString,
                    formatter.withZone(ZoneId.systemDefault()));
            return zonedDateTime.toInstant().toEpochMilli();
        } catch (DateTimeParseException e) {
            Log.e(TAG, "Error parsing timestamp: " + timeString, e);
            return -1; // Indicate parsing failure
        }
    }

    /** Searches all passed in sensorGroups for supplied sensorId. */
    private SensorSource getSource(long sensorId, List<SensorGroup> sensorGroups) {
        // Find source group with ID.
        Optional<SensorGroup> sensorGroup = SensorUtils.getSensorGroupForId(sensorId, sensorGroups);

        // get or create source from group.
        SensorSource sensorSource;
        if (sensorGroup.isPresent()) {
            sensorSource = sensorGroup.get().getOrCreate(sensorId);
        } else {
            return null;
        }

        return sensorSource;
    }

    /** Searches all passed in sensorGroups for supplied sensorId. */
    private SensorGroup getSourceGroup(long sensorId, List<SensorGroup> sensorGroups) {
        Optional<SensorGroup> sensorGroup = SensorUtils.getSensorGroupForId(sensorId, sensorGroups);
        return sensorGroup.orElse(null);
    }
}
