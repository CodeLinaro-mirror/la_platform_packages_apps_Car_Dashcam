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

import com.android.car.dashcam.config.Camera;
import com.android.car.dashcam.config.Config;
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
    private static final Long DEFAULT_SEGMENT_LENGTH_MS = 5_000L;
    private static final Long DEFAULT_PREROLL_LENGTH_MS = 10_000L;

    private static final String ENCODING = "video/avc";
    private static final String FILE_TIME_FORMAT = "yyyyMMddHHmmssSSS";
    private long mSegmentLengthMs = DEFAULT_SEGMENT_LENGTH_MS;
    private Long mCurrentStorageUsageBytes = 0L;
    private long mMaxStorageUsageBytes;
    // 0-100
    private int mMaxStorageUsagePercent;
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

    /**
     * Recording Orchestrator that handles pre roll and recordings for default RecordingService
     *
     * @param context       Context for grabbing config xml.
     * @param streamService Stream service implementation.
     */
    public RecordingOrchestrator(Context context, IStreamModule streamService) {
        this.mContext = context;
        this.mStreamService = streamService;

        HandlerThread ht = new HandlerThread("RecordingOrchestrator");
        ht.start();
        mHandler = new Handler(ht.getLooper());
    }

    /**
     * Initializes the recording orchestrator
     * This method is blocking
     */
    public void init() {
        calculateInitialStorageUsage();
        closeOutRecordings();
        try {
            pruneRecordings();
            pruneOrphanedMP4Files();
        } catch (IOException e){
            Log.w(TAG, "Failed to prune files: " + e);
        }

        //Check if we have external to write to.
        boolean storageWritable = ExternalStorageUtils.isStorageWritable(mContext);

        if (!storageWritable) {
            RecordingState initialState = createInitialRecordingState(null);
            notifyRecordingState(initialState, GLOBAL_CLIENT, STATE_ERROR_NO_STORAGE);

            Log.e(TAG, "No storage available, can't record!!!");
            return;
        }

        setDefaults(mContext);

        buildSupportedCameras();

        RecordingState initialState = createInitialRecordingState(null);
        notifyRecordingState(initialState, GLOBAL_CLIENT, STATE_READY);

        // Start main loop for updating segment files and m3u8 and recordings.
        mHandler.postDelayed(this::onNewSegments, LOOP_WHAT, mSegmentLengthMs);
    }

    private void setDefaults(@NonNull Context context) {
        Config config = loadConfig();

        int maxAgeHours = config.getStorageConfig().getMaxAgeHoursBeforePrune();
        mFileAgeThresholdMs = (long) maxAgeHours * 60L * 60L * 1000L; //Hours to ms
        long segmentLengthSecs =
                context.getResources().getInteger(R.integer.segment_length_seconds);
        mSegmentLengthMs = segmentLengthSecs * 1000L; //seconds to ms
        if (mSegmentLengthMs == 0L) {
            mSegmentLengthMs = DEFAULT_SEGMENT_LENGTH_MS;
        }
        long maxStorageMb = config.getStorageConfig().getMaxUsageMegabytes();
        mMaxStorageUsageBytes = maxStorageMb * 1024L * 1024L; // mb to bytes
        mMaxStorageUsagePercent = config.getStorageConfig().getMaxUsagePercentage();
    }

    private Config loadConfig() {
        return ConfigReader.readConfig(mContext);
    }

    private void buildSupportedCameras() {
        List<CameraDescription> cameras = mStreamService.getSupportedCameraDescriptions();
        cameras.forEach(this::buildSink);
    }

    private void buildSink(CameraDescription camera) {
        long prerollLengthMs = getPreroll(loadConfig(), camera);

        RecordingState state = createInitialRecordingState(camera);

        // Create initial file
        File file;
        try {
            file = getFileForSegment(camera);
        } catch (IOException e) {
            Log.e(TAG, "Failed to create initial recording file, aborting");
            return;
        }

        FrameRecorderSink sink = getSink(camera, file);
        int segments = (int) (prerollLengthMs / mSegmentLengthMs) + 1;

        CameraRecordingState cameraRecordingState =
                new CameraRecordingState(camera,
                        segments,
                        state,
                        sink);

        if (mRecordingStateListener != null) {
            mRecordingStateListener.onStateUpdate(state);
        }

        mCameraStateMap.put(camera, cameraRecordingState);
    }

    private void errorSink(CameraRecordingState cameraRecordingState) {
        cameraRecordingState.setIsInErrorState(true);
        cameraRecordingState.setRecorderSink(null);

        List<Recording> recordingsForCamera =
                new ArrayList<>(cameraRecordingState.getActiveRecordings());

        for (int i = 0; i < recordingsForCamera.size(); i++) {
            cancelRecordingRequest(recordingsForCamera.get(i).getSessionId());
        }

        cameraRecordingState.getActiveRecordings().clear();
    }

    private long getPreroll(Config cameraConfig, CameraDescription camera) {
        return cameraConfig.getCameraConfig().getCameras().stream()
                .filter(it -> it.getId().equals(camera.getSensorId()))
                .findAny()
                .filter(Objects::nonNull)
                .map(Camera::getPrerollLengthMs)
                .orElse(DEFAULT_PREROLL_LENGTH_MS);
    }

    private FrameRecorderSink getSink(CameraDescription camera, File initialFile) {
        // Set up source and sink and start recording.
        SensorFrameSource sensorSource = (SensorFrameSource) getSource(camera.getSensorId(),
                mStreamService.getSensorGroups());

        if (sensorSource == null) {
            Log.e(TAG, "buildSink-> Failed to get source: " + camera.getSensorId());
            //Camera not supported, stop trying to build, add to error list
            return null;
        }

        int fps = mContext.getResources().getInteger(R.integer.recording_frame_rate);
        FrameRecorderSink sensorSink = new FrameRecorderSink(sensorSource, initialFile, fps);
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
                camera != null ? camera.getSensorId() : CameraDescription.NO_SENSOR,
                null, STATE_READY);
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
                errorSink(cameraRecordingState);
            } else {
                // Stop current bad sink.
                if (cameraRecordingState.getRecorderSink() != null) {
                    cameraRecordingState.getRecorderSink().stop();
                    cameraRecordingState.getRecorderSink().cleanup();
                    cameraRecordingState.setRecorderSink(null);
                }
                buildSink(camera);
            }

            return false;
        }
    }

    /**
     * Main recording loop.
     */
    private void onNewSegments() {
        for (CameraRecordingState cameraRecordingState : mCameraStateMap.values()) {
            //TODO: Check if camera is enabled from clients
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
            notifyRecordingState(recordingState, GLOBAL_CLIENT, STATE_ERROR);
            return;
        }

        // Update file for new segment
        File file;
        try {
            file = getFileForSegment(camera);
        } catch (IOException e) {
            Log.e(TAG, "onNewSegment getFileForSegment failed!" + e.getMessage());
            notifyRecordingState(recordingState, GLOBAL_CLIENT, STATE_ERROR);
            return;
        }

        if (file == null) {
            //Serious error here, we can't continue to record
            Log.e(TAG, "onNewSegment new file is null!");
            return;
        }

        //Add the file to list of files in the current recording.
        cameraRecordingState.getCurrentRecordingFiles().add(file);

        // Tell sink to use NEW file, get back the COMPLETED file
        File prevFile = recorder.updateFile(file);
        addToTally(prevFile.length());

        //Clean up recordings if needed.
       while (isStorageOverLimit(getExternalFileLocation())) {
           try {
               // This is blocking but we have to prune or we can't record.
               pruneRecordings();
           } catch (IOException e) {
               Log.w(TAG, "Failed to prune recordings while making new segment!");
           }
       }

        // Check if recording mode or pre roll mode for this camera.
        boolean hasActiveRecordings = !cameraRecordingState.getActiveRecordings().isEmpty()
                && cameraRecordingState.getActiveRecordings().stream()
                .anyMatch(Recording::isActive);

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
                            notifyRecordingState(recordingState, GLOBAL_CLIENT,
                                    STATE_READY);
                        } else {
                            try {
                                // Add new segments to active recording, which also writes to m3u8.
                                long now = getTimestampFromFile(file);
                                activeRecording.addSegment(file, now);
                                notifyRecordingState(recordingState, GLOBAL_CLIENT,
                                        STATE_RECORDING);
                            } catch (IOException e) {
                                Log.e(TAG, "Failed to add new segment to m3u8 playlist: " + e);
                                notifyRecordingState(recordingState, GLOBAL_CLIENT,
                                        STATE_ERROR);
                            }
                        }

                        // We pruned recordings before, now prune segments
                        // This is blocking but we have to prune or we can't record.
                        while (isStorageOverLimit(getExternalFileLocation())) {
                            if (!deleteOldestSegments(activeRecording)){
                                Log.w(TAG, "Failed to delete oldest recording");
                                break;
                            }
                        }
                    } else {
                        // Remove the inactive recordings - should never be here, they get cleaned
                        // up when marked inactive.
                        activeRecordings.remove(activeRecording);
                    }
                }
            } else {
                updatePreroll(cameraRecordingState, file);
            }
        }
    }

    private void updatePreroll(CameraRecordingState cameraRecordingState, File file) {
        RecordingState recordingState = cameraRecordingState.getRecordingState();

        // Update the pre roll.
        FixedSizeCircularList<File> queueFiles = cameraRecordingState.getPrerollQueue();

        // FixedSizeCircularList returns the overflow if present
        File overflowFile = queueFiles.add(file);

        if (overflowFile != null) {
            long size = overflowFile.length();
            try {
                if(FileUtils.deleteFile(overflowFile)) {
                    subtractFromTally(size);
                } else {
                    Log.e(TAG, "Failed to delete queue file");
                }
            } catch (IOException e) {
                Log.e(TAG, "Failed to delete queue file");
                notifyRecordingState(recordingState, RecordingState.GLOBAL_CLIENT,
                        STATE_ERROR);
                // We gotta crash otherwise on disk buffer will fill up storage.
                throw new RuntimeException(e);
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
                    GLOBAL_CLIENT, STATE_FINISHED);

            if (request != null && request.getRecordingRequestResultListener() != null) {
                try {
                    request.getRecordingRequestResultListener().onResult(recording, null);
                } catch (RemoteException remoteException) {
                    Log.w(TAG, "RecordingRequestResultListener Remote Exception");
                    notifyRecordingState(cameraRecordingState.getRecordingState(),
                            GLOBAL_CLIENT, STATE_ERROR);
                }
            }

            cameraRecordingState.getActiveRecordings().remove(recording);
            mRecordingToRequestsMap.remove(recording);

            if (!cameraRecordingState.getActiveRecordings().isEmpty()) {
                // Notify that there are still active recordings after this one finished.
                notifyRecordingState(cameraRecordingState.getRecordingState(),
                        GLOBAL_CLIENT, STATE_RECORDING);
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

    /**
     * Does not mutate recordingState - uses supplied client and state for update only.
     * <br>
     * We change the state back because this is often used to signal a state change with 1 client
     * but then revert back to a previous state with a different client. This pattern can be cleaned
     * up as it is confusing.
     */
    private void notifyRecordingState(RecordingState recordingState, String clientId,
            @RecordingState.State int state) {
        recordingState.setClientId(clientId);
        recordingState.setState(state);
        if (mRecordingStateListener != null) {
            mRecordingStateListener.onStateUpdate(recordingState);
        }
    }

    /**
     * Handles a recording request.
     *
     * @param request  to be handled
     * @param clientId the calling client package
     * @return the recording session
     */
    public long handleNewRecordingRequest(@NonNull RecordingRequest request, String clientId) {
        if (request.getSensorId() == null) return ErrorStatus.INVALID_SENSOR;

        CameraDescription camera;
        camera = mStreamService.getCameraDescription(request.getSensorId());
        CameraRecordingState cameraRecordingState = mCameraStateMap.get(camera);

        // Check if the requested camera is supported and running
        if (camera == null
                || cameraRecordingState == null
                || cameraRecordingState.isInErrorState()
                || cameraRecordingState.getRecorderSink() == null
                || !cameraRecordingState.getRecorderSink().isRunning()) {
            Log.w(TAG, "Recording request camera not supported");
            return ErrorStatus.SENSOR_UNAVAILABLE; // Camera not supported
        }

        // Grab all recordings ongoing for this camera.
        Set<Recording> recordingsForCamera = cameraRecordingState.getActiveRecordings();

        // Check if we have a recording for same camera and client.
        Recording activeRecording = recordingsForCamera.stream()
                .filter(it -> it.getClientId().equals(clientId))
                .filter(Recording::isActive)
                .findAny()
                .orElse(null);

        RecordingRequest activeRequest = mRecordingToRequestsMap.get(activeRecording);
        if(activeRecording == null || !activeRecording.isActive()) {
            activeRequest = request;
        }

        updateOrCreateNewRecording(clientId, activeRequest, activeRecording, cameraRecordingState);

        notifyRecordingState(cameraRecordingState.getRecordingState(), clientId, STATE_RECORDING);

        // Return either the previous session if same trigger, or the new session if new recording.
        return activeRequest.getSessionId();
    }

    // Given a new recording request, update or create a new recording. If previous recording
    // exists we update the previous recording with the new trigger and recording length and
    // update the ongoing sessionId.
    private void updateOrCreateNewRecording(String clientId, RecordingRequest request,
            @Nullable Recording activeRecording, CameraRecordingState cameraRecordingState) {
        long newReqTimestamp = request.getTimeStamp();

        // Active recording means we have a recording for same camera same client.
        if (activeRecording != null && mRecordingToRequestsMap.containsKey(activeRecording)) {
            // Overwrite SessionId since we already have a recording.
            request.setSessionId(activeRecording.getSessionId());
            calculateNewRecordingTime(request, request);
        } else {
            // We do not have an ongoing recording the same camera and client, so we make a new one.
            activeRecording = buildNewRecording(cameraRecordingState, request, clientId);
            cameraRecordingState.getActiveRecordings().add(activeRecording);
        }

        // Update the state - eventually the state will be mapped to client
        cameraRecordingState.getRecordingState().setSessionId(request.getSessionId());
        cameraRecordingState.getRecordingState().setGroupId(activeRecording.getGroupId());
        cameraRecordingState.getRecordingState().setState(STATE_RECORDING);

        // Trigger is always updated to the latest trigger, we can make this a set/list instead.
        cameraRecordingState.getRecordingState().setTrigger(request.getTrigger());
        cameraRecordingState.getRecordingState().setClientId(clientId);

        // Update the active recording.
        activeRecording.setSessionId(request.getSessionId());
        activeRecording.setLocation(request.getLocation());
        activeRecording.setClientId(clientId);

        //Write the meta data element for use in timelines, more fine-tuned than just segments.
        String triggerName = request.getTrigger().getTriggerName();
        try {
            activeRecording.addEvent(triggerName, newReqTimestamp);
        } catch (IOException e) {
            Log.w(TAG, "Failed to write playlist meta data element");
        }

        // Add mapping between recording and request
        mRecordingToRequestsMap.put(activeRecording, request);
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

                long size = new File(recording.getM3u8File()).length();
                addToTally(size);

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
        // SessionId should be unique for each camera recording. GroupId groups different camera
        //  recordings into a multi camera recording.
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

    /**
     * Checks if storage limits (absolute size OR percentage) are currently exceeded.
     *
     * @param storageDirectory The root directory where recordings are stored.
     * @return true if pruning is needed, false otherwise.
     */
    private boolean isStorageOverLimit(@Nullable File storageDirectory) {
        if (storageDirectory == null || !storageDirectory.isDirectory()) {
            Log.e(TAG, "checkStorageLimits: Invalid storage directory provided.");
            return false;
        }

        boolean needsPruning = false;
        String triggerReason = "None";

        // Check Percentage Limit
        if (mMaxStorageUsagePercent >= 1 && mMaxStorageUsagePercent <= 100) {
            long totalVolumeBytes = storageDirectory.getTotalSpace();
            long usableVolumeBytes = storageDirectory.getUsableSpace();

            if (totalVolumeBytes > 0) {
                long usedVolumeBytes = totalVolumeBytes - usableVolumeBytes;
                // Calculate threshold based on total space and percentage
                long percentageThresholdBytes = (totalVolumeBytes * mMaxStorageUsagePercent) / 100;
                if (usedVolumeBytes > percentageThresholdBytes) {
                    int currentUsagePercentage = (int) (100L * usedVolumeBytes / totalVolumeBytes);
                    Log.i(TAG, String.format(Locale.US,
                            "Storage Limit Check: NEED PRUNE (PERCENTAGE). Used=%d%% > "
                                    + "Target=%d%% (Volume Used: %.2f GB / %.2f GB)",
                            currentUsagePercentage, mMaxStorageUsagePercent,
                            usedVolumeBytes / (1024.0 * 1024.0 * 1024.0),
                            totalVolumeBytes / (1024.0 * 1024.0 * 1024.0)));
                    needsPruning = true;
                    triggerReason = "Percentage";
                }
            } else {
                Log.w(TAG,
                        "checkStorageLimits: Cannot calculate percentage usage, total space "
                                + "reported as 0 for "
                                + storageDirectory.getPath());
            }
        }

        // Check Absolute Size Limit (only if not already triggered by percentage)
        if (!needsPruning && mMaxStorageUsageBytes > 0) {
            if (mCurrentStorageUsageBytes > mMaxStorageUsageBytes) {
                needsPruning = true;
                triggerReason = "Size";
            }
        }

        if (needsPruning) {
            Log.v(TAG, "Storage Limit Check: Oversize (Reason: " + triggerReason + ")");
        }

        return needsPruning;
    }

    /**
     * Calculates the initial storage usage by scanning the recording directory once.
     * This should be called during initialization after any initial pruning.
     */
    private void calculateInitialStorageUsage() {
        File storageDirectory = getExternalFileLocation();
        if (storageDirectory == null || !storageDirectory.isDirectory()) {
            Log.e(TAG, "calculateInitialStorageUsage: Invalid storage directory.");
            mCurrentStorageUsageBytes = 0L;
            return;
        }

        long totalSize = 0L;
        File[] files = storageDirectory.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile()) {
                    totalSize += file.length();
                }
            }
        }
        mCurrentStorageUsageBytes = totalSize;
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

    /** Adds the given size to the storage usage tally. */
    private void addToTally(long size) {
        if (size > 0) {
            mCurrentStorageUsageBytes += size;
        }
    }

    /** Subtracts the given size from the storage usage tally. */
    private void subtractFromTally(long size) {
        if (size > 0) {
            mCurrentStorageUsageBytes -= size;
            if (mCurrentStorageUsageBytes < 0) {
                mCurrentStorageUsageBytes = 0L; // Avoid negative tally
            }
        }
    }

    private boolean isFileInActiveRecording(File file) {
        if (file == null) return false;
        String absolutePathToMatch = file.getAbsolutePath();
        for (CameraRecordingState cameraState : mCameraStateMap.values()) {
            Set<Recording> recordings = cameraState.getActiveRecordings();
            for (Recording recording : recordings) {
                if (recording.isActive()
                        && recording.getRecordedSegments().containsKey(absolutePathToMatch)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isFileInSavedRecording(List<Recording> recordings, File segmentFile) {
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

    private void closeOutRecordings() {
        //Close out recordings that were never closed.
        List<Recording> recordings = new ArrayList<>(getAllRecordings());
        recordings.forEach(recording -> {
            if (recording.isActive()) recording.endSession();
        });
    }

    /**
     * Deletes files on disk for the specified recording metadata.
     * It ensures that segments are only deleted if they are not referenced by any other
     * saved recordings or any currently active recordings.
     *
     * @param recordingToDelete The Recording object (containing direct file paths) to delete.
     * @return true if the M3U8 file and thumbnail (if present) were successfully deleted,
     * and an attempt was made to delete segments. False if critical deletion steps failed
     * or the input was invalid.
     */
    public boolean deleteRecording(@NonNull Recording recordingToDelete) {
        synchronized (this) {
            if (recordingToDelete == null || TextUtils.isEmpty(recordingToDelete.getM3u8File())) {
                Log.w(TAG, "Invalid recording metadata: null recording or empty M3U8 path for "
                        + "deletion: " + (recordingToDelete != null
                        ? recordingToDelete.getM3u8File() : "m3u8 null"));
                return false;
            }

            if (recordingToDelete.isActive()) {
                Log.w(TAG, "Attempted to delete an active recording: "
                        + recordingToDelete.getM3u8File());
                return false;
            }

            boolean allCriticalFilesDeleted = true; // Track if M3U8 & Thumbnail are handled
            File m3u8File = new File(recordingToDelete.getM3u8File());
            List<String> segmentFilePathsToDelete = Collections.emptyList();

            try {
                if (m3u8File.exists() && m3u8File.isFile()) {
                    segmentFilePathsToDelete = M3u8PlaylistReader.parsePlaylistToFiles(m3u8File);
                } else {
                    Log.w(TAG,
                            "M3U8 file for recording to delete does not exist or is not a file: "
                            + m3u8File.getAbsolutePath());
                    allCriticalFilesDeleted = false;
                }

                CameraDescription camera = mStreamService.getCameraDescription(
                        recordingToDelete.getSensorId());
                if (camera != null) {
                    CameraRecordingState cameraRecordingState = mCameraStateMap.get(camera);
                    if (cameraRecordingState != null) {
                        // We shouldn't have an active recording here, we return above if active,
                        // but just in case the recording wasn't cleaned up properly.
                        cameraRecordingState.getActiveRecordings().remove(recordingToDelete);
                    }
                }

                //Remove from mapping in the case it still in mapping.
                mRecordingToRequestsMap.remove(recordingToDelete);

                // Looks at all recordings for this camera to check if this segment is in there.
                List<Recording> recordings = getAllRecordings().stream()
                        .filter(recording -> recording.getSensorId().equals(
                                recordingToDelete.getSensorId()))
                        .collect(Collectors.toList());

                for (String segmentFilePath : segmentFilePathsToDelete) {
                    if (TextUtils.isEmpty(segmentFilePath)) continue;

                    File segmentFile = new File(segmentFilePath);
                    if (!segmentFile.exists()) {
                        Log.w(TAG, "Segment file listed in M3U8 not found on disk: "
                                + segmentFilePath);
                        continue;
                    }

                    if (!isFileInActiveRecording(segmentFile)
                            && !isFileInSavedRecording(recordings, segmentFile)) {

                        long segmentSize = segmentFile.length();
                        if (FileUtils.deleteFile(segmentFile)) {
                            subtractFromTally(segmentSize);
                        } else {
                            Log.w(TAG, "Failed to delete segment file: "
                                    + segmentFile.getAbsolutePath());
                        }
                    } else {
                        Log.i(TAG, "Segment " + segmentFile.getName()
                                + " is still referenced by another active or saved recording. "
                                + "Skipping deletion.");
                    }
                }

                if (!TextUtils.isEmpty(recordingToDelete.getThumbnailUri())) {
                    File thumbnailFile = new File(recordingToDelete.getThumbnailUri());
                    if (thumbnailFile.exists()) {
                        long thumbnailSize = thumbnailFile.length();
                        if (FileUtils.deleteFile(thumbnailFile)) {
                            subtractFromTally(thumbnailSize);
                        } else {
                            Log.w(TAG, "Failed to delete thumbnail file: "
                                    + thumbnailFile.getAbsolutePath());
                            allCriticalFilesDeleted = false;
                        }
                    } else {
                        Log.w(TAG, "Thumbnail file not found for deletion: "
                                + thumbnailFile.getAbsolutePath());
                    }
                }

                if (m3u8File.exists()) {
                    long m3u8Size = m3u8File.length();
                    if (FileUtils.deleteFile(m3u8File)) {
                        subtractFromTally(m3u8Size);
                    } else {
                        Log.w(TAG, "Failed to delete M3U8 file: " + m3u8File.getAbsolutePath());
                        allCriticalFilesDeleted = false;
                    }
                }

            } catch (IOException e) {
                Log.e(TAG, "IOException during deletion of recording: " + (
                        recordingToDelete.getM3u8File() != null ? recordingToDelete.getM3u8File()
                                : "UNKNOWN M3U8"), e);
                return false;
            } catch (Exception e) {
                Log.e(TAG, "Unexpected exception during deletion of recording: " + (
                        recordingToDelete.getM3u8File() != null ? recordingToDelete.getM3u8File()
                                : "UNKNOWN M3U8"), e);
                return false;
            }

            RecordingState state = new RecordingState(recordingToDelete.getSessionId(),
                    recordingToDelete.getGroupId(), recordingToDelete.getSensorId(), null,
                    RecordingState.STATE_DELETE);
            notifyRecordingState(state, recordingToDelete.getClientId(),
                    RecordingState.STATE_DELETE);

            return allCriticalFilesDeleted;
        }
    }

    private boolean deleteOldestRecording() {
        List<Recording> recordings = new ArrayList<>(getAllRecordings());
        if (recordings.isEmpty()) return false;

        // Sort recordings by start time in ascending order (oldest first)
        recordings.sort(Comparator.comparingLong(Recording::getStartTimestampMs));

        Recording recodingToDelete = recordings.get(0);
        return deleteRecording(recodingToDelete);
    }

    private boolean deleteOldestSegments(Recording recording) {
        List<String> segments = new ArrayList<>(recording.getRecordedSegments().keySet());

        if (segments.isEmpty()) {
            if(deleteRecording(recording)) {
                RecordingState state = new RecordingState(PREROLL_SESSION_ID, -1,
                        CameraDescription.NO_SENSOR, null, RecordingState.STATE_DELETE);
                notifyRecordingState(state, recording.getClientId(), RecordingState.STATE_DELETE);
            }
            return false;
        } else {
            File fileToRemove = new File(segments.get(0));
            recording.removeSegment(fileToRemove);
            long size = fileToRemove.length();
            if (fileToRemove.delete()) {
                subtractFromTally(size);
                return true;
            } else {
                Log.w(TAG, "Failed to delete file: " + fileToRemove.getName());
                return false;
            }
        }
    }

    /**
     * Deletes files older than age threshold and then oldest files until at or under max size
     * This method is blocking on file deletes.
     */
    private void pruneRecordings() throws IOException {
        Instant now = Instant.now();
        long currentTime = now.toEpochMilli();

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

        // Delete files older than the age threshold
        for (File file : files) {
            if (file.isFile()
                    && !isFileInActiveRecording(file)
                    && (currentTime - file.lastModified()) > mFileAgeThresholdMs) {
                long size = file.length();
                if (file.delete()) {
                    subtractFromTally(size);
                } else {
                    Log.w(TAG, "Failed to delete file: " + file.getName());
                }
            }
        }

        //Delete oldest recordings if oversize
        while (isStorageOverLimit(storageDirectory)) {
            if (!deleteOldestRecording()) {
                Log.w(TAG, "Failed to delete oldest recording while pruning.");
                break;
            }
        }

        // Delete oldest files until total size is within limit
        while (isStorageOverLimit(storageDirectory)) {
            // Sort files by last modified time in ascending order (oldest first), modified and
            // not created so m3u8 is deleted last as it will be modified last in a recording.
            Arrays.sort(files, Comparator.comparingLong(File::lastModified));
            for (File file : files) {
                if (file.isFile()
                        && file.exists()
                        && !isFileInActiveRecording(file)) {
                    long size = file.length();
                    if (FileUtils.deleteFile(file)) {
                        subtractFromTally(size);
                    } else {
                        Log.w(TAG, "Failed to delete file: " + file.getName());
                    }
                }
            }
        }
    }

    /**
     * Removes mp4 files that are not contained in a m3u8, most likely old pre roll
     * This method is blocking.
     */
    private void pruneOrphanedMP4Files() throws IOException {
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
                long size = file.length();
                if (FileUtils.deleteFile(file)) {
                    subtractFromTally(size);
                } else {
                    Log.w(TAG, "Failed to delete file: " + file.getName());
                }
            }
        }

        //Lastly, we want to clean up json files
        File[] jsonFiles = storageDirectory.listFiles((dir, name) -> name.endsWith(".json"));
        for (File file : jsonFiles) {
            long size = file.length();
            if (FileUtils.deleteFile(file)) {
                subtractFromTally(size);
            } else {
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

    /**
     * Restart the recordings.
     * This is blocking on cleaning up and initing.
     */
    public void restart() {
        Log.w(TAG, "restart called, this means something went down and we are recovering...");
        cleanup();
        init();
    }

    /**
     * Cleanup recorder
     * This method is blocking on file clean up.
     */
    public void cleanup() {
        mHandler.getLooper().quit();
        mRecordingToRequestsMap.clear();
        mCameraStateMap.clear();

        try {
            pruneRecordings();
            pruneOrphanedMP4Files();
        } catch (IOException e){
            Log.w(TAG, "Failed to prune files: " + e);
        }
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
                addToTally(bitmap.getByteCount());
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
    private SensorSource getSource(String sensorId, List<SensorGroup> sensorGroups) {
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
}
