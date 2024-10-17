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

import static com.android.car.dashcam.recording.RecordingState.STATE_ERROR;
import static com.android.car.dashcam.recording.RecordingState.STATE_FINISHED;
import static com.android.car.dashcam.recording.RecordingState.STATE_READY;
import static com.android.car.dashcam.recording.RecordingState.STATE_RECORDING;
import static com.android.car.dashcam.recording.RecordingState.STATE_UNAVAILABLE;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteException;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.car.dashcam.config.Config;
import com.android.car.dashcam.config.ConfigReader;
import com.android.car.dashcam.config.Record;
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
import com.android.car.dashcam.utils.SensorUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Orchestrates recordings - Preroll, Recording Requests, snapshots.
 */
public class RecordingOrchestrator {

    private static final String TAG = RecordingOrchestrator.class.getSimpleName();
    private static final int PREROLL_SESSION = 0;
    private static final long PREROLL_GROUP = 0;
    private long mSegmentLengthSec = 5_000; // 5 seconds
    private long mMaxStorageUsageBytes = 500 * 1024 * 1024; // 500 MB
    private long mCurrentStorageUsageBytes = 0;
    private long mFileAgeThresholdMs = 7 * 24 * 60 * 60 * 1000; // 7 days
    private static final Long DEFAULT_PREROLL = 15_000L;
    private static final int LOOP_WHAT = 80085;
    //How many times can the recorder die before we consider it in a bad state.
    private static final int REBUILD_LIMIT = 5;
    private final Context mContext;
    private final IStreamModule mStreamService;
    private final Handler mHandler;
    /** List of cameras that are in an unrecoverable error state or are unsupported */
    Set<CameraDescription> mErrorStateCameras = new HashSet<>();
    Map<CameraDescription, Integer> mCameraRebuildCountMap = new HashMap<>();
    /** pre roll length */
    private final Map<CameraDescription, Long> mCameraToPrerollLength = new HashMap<>();
    /** Pre roll files */
    private final Map<CameraDescription, Queue<File>> mCameraToPrerollQueue = new HashMap<>();
    /** State of a recording for each camera. */
    private final Map<CameraDescription, RecordingState> mCameraToStateMap = new HashMap<>();
    /** Active recordings for each camera */
    private final Map<CameraDescription, List<Recording>> mCameraToActiveRecordingsMap =
            new HashMap<>();
    /** Camera to sink map. */
    private final Map<CameraDescription, FrameRecorderSink> mCameraToSensorSinks = new HashMap<>();
    /** Maps a recording to the request that started the recording */
    private final Map<Recording, RecordingRequest> mRecordingToRequestsMap = new HashMap<>();
    private RecordingStateListener mRecordingStateListener;
    private List<CameraDescription> mSupportedCameras;
    private final List<SensorGroup> mSensorGroups;

    /**
     * Recording Orchestrator that handles pre roll and recordings for default RecordingService
     * @param context Context for grabbing config xml.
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
        boolean hasExternal = ExternalStorageUtils.canWriteToExternal(mContext);

        // Create initial recording state.
        RecordingState initialState = new RecordingState(PREROLL_SESSION, PREROLL_GROUP,
                -1, 0, null,
                hasExternal ? STATE_READY : STATE_UNAVAILABLE);
        if (mRecordingStateListener != null) {
            mRecordingStateListener.onStateUpdate(initialState);
        }

        if (!hasExternal) {
            Log.e(TAG, "No external storage available, can't record!!!");
            return;
        }

        buildSupportedCameras();
        Config config = loadConfig();
        setDefaults(config);
        createPrerolls(config);
        buildStates();
        buildSinks();

        // Start main loop for updating segment files and m3u8 and recordings.
        mHandler.postDelayed(this::onNewSegments, LOOP_WHAT, mSegmentLengthSec);
    }

    private void setDefaults(@Nullable Config config) {
        if (config == null) return;
        Record recordConfig = config.getRecord();
        mFileAgeThresholdMs = recordConfig.getMaxAgeDays() * 24L * 60 * 60 * 1000; //Days to ms
        mSegmentLengthSec = recordConfig.getSegmentLengthSeconds() * 1000L; //seconds to ms
        mMaxStorageUsageBytes = recordConfig.getMaxStorageMb() * 1024L * 1024L; // mb to bytes
    }

    private Config loadConfig() {
        Config config = ConfigReader.readConfig(mContext);

        if (config == null) {
            Log.w(TAG, "No configuration found ");
            return null;
        }

        return ConfigReader.readConfig(mContext);
    }

    private void buildSupportedCameras() {
        List<CameraDescription> cameras = mStreamService.getSupportedCameraDescriptions();
        mSupportedCameras = cameras.stream()
                .filter(it -> !mErrorStateCameras.contains(it))
                .collect(Collectors.toList());
    }

    private void createPrerolls(Config prerollConfig) {


        if (prerollConfig == null || prerollConfig.getPreroll() == null) {
            Log.w(TAG, "No preroll configuration found in config");
            return;
        }

        prerollConfig.getPreroll().getCameras().forEach(camera -> mSupportedCameras.stream()
                .filter(camDesc -> camera.getCameraType().name().equals(camDesc.getName()))
                .findAny()
                .ifPresent(
                        cameraDescription ->  {
                            mCameraToPrerollLength.put(cameraDescription, camera.getLength());
                            mCameraToPrerollQueue.put(cameraDescription, new LinkedList<>());
                        }));
    }

    private void buildSinks() {
        for (CameraDescription camera : mSupportedCameras) {
            buildSink(camera);
        }
    }

    private void buildSink(CameraDescription camera) {
        // Create initial file
        File file;
        try {
            file = getFileForSegment(camera, PREROLL_SESSION);
        } catch (IOException e) {
            Log.e(TAG, "Failed to create file for recording.");
            return;
        }

        // Set up source and sink and start recording.
        SensorFrameSource sensorSource = (SensorFrameSource) getSource(camera.getSensorId(),
                mSensorGroups);

        if (sensorSource == null) {
            Log.e(TAG, "buildSink-> Failed to get source: " + camera.getName());
            //Camera not supported, stop trying to build, add to error list
            mErrorStateCameras.add(camera);
            return;
        }

        boolean isNative = mContext.getResources().getBoolean(R.bool.native_recorder);
        FrameRecorderSink sensorSink = new FrameRecorderSink(sensorSource,
                buffer -> mStreamService.returnFrameBuffer(
                        camera.getSensorId(), buffer), file, isNative);
        mCameraToSensorSinks.put(camera, sensorSink);
        sensorSink.start();

        // Add fd to circular queue
        Queue<File> queue = mCameraToPrerollQueue.computeIfAbsent(camera, it -> new LinkedList<>());
        queue.add(file);
    }

    private void buildStates() {
        for (CameraDescription camera : mSupportedCameras) {
            buildState(camera);
        }
    }

    private void buildState(CameraDescription camera) {
        RecordingState state = createInitialRecordingState(camera);

        if (mRecordingStateListener != null) {
            mRecordingStateListener.onStateUpdate(state);
        }

        mCameraToStateMap.put(camera, state);
        mCameraToActiveRecordingsMap.computeIfAbsent(camera,  it -> new ArrayList<>());
    }

    private Recording createInitialRecording(RecordingRequest request, CameraDescription camera,
            String clientId) {
        return new Recording(camera.getSensorId(), clientId, null, null,
                ZonedDateTime.now().toInstant().toEpochMilli(),
                String.format(Locale.getDefault(), "%d:%d", camera.getResolution()[0],
                        camera.getResolution()[1]), mSegmentLengthSec,
                request.getRecordingLength(), "video/avc", 6_000_000,
                request.getTrigger(), request.getLocation(),
                request.getSessionId(), getActiveGroupIdOrGenerate(), new ArrayList<>());
    }

    private RecordingState createInitialRecordingState(CameraDescription camera) {
        return new RecordingState(PREROLL_SESSION, PREROLL_GROUP, camera.getSensorId(),
                mSegmentLengthSec, null, STATE_READY);
    }

    /** Returns true if the sink is present and running, otherwise returns false and rebuilds */
    private boolean checkAndRebuildSinkIfNeeded(CameraDescription camera) {
        if (!mCameraToSensorSinks.containsKey(camera)
                || !mCameraToSensorSinks.get(camera).isRunning()) {

            Log.w(TAG, "Attemping top rebuild sink: " + camera.getName());

            int rebuilds = mCameraRebuildCountMap.merge(camera, 1, Integer::sum);

            //We reached limit, let's remove camera.
            if (rebuilds >= REBUILD_LIMIT) {
                mErrorStateCameras.add(camera);
                return false;
            } else {
                buildSink(camera);
            }
        }
        return true;
    }

    /** Main recording loop. */
    private void onNewSegments() {
        buildSupportedCameras();
        for (CameraDescription camera : mSupportedCameras) {
            if (checkAndRebuildSinkIfNeeded(camera)) {
                onNewSegment(camera);
            }
        }

        //Prune if needed based off new files from onNewSegment
        pruneRecordings();

        mHandler.postDelayed(this::onNewSegments, LOOP_WHAT, mSegmentLengthSec);
    }

    /** Main lifting for recording. Updates state & files for recording, and metadata. */
    private void onNewSegment(CameraDescription camera) {
        RecordingState recordingState = mCameraToStateMap.computeIfAbsent(camera,
                it -> createInitialRecordingState(camera));

        FrameRecorderSink recorder = mCameraToSensorSinks.get(camera);

        // Recorder is dead or not init.
        if (recorder == null || !recorder.isRunning()) {
            Log.e(TAG, String.format(Locale.getDefault(),
                    "onNewSegment camera: %s error recorder = null",
                    camera.getName()));
            //Remove from sensor sinks, so we rebuild.
            mCameraToSensorSinks.remove(camera);
            notifyRecordingState(recordingState, STATE_ERROR);
            return;
        }

        // Update file for new segment
        File file;
        try {
            file = getFileForSegment(camera, getActiveGroupId());
        } catch (IOException e) {
            Log.e(TAG, "onNewSegment getFileForSegment failed!" + e.getMessage());
            notifyRecordingState(recordingState, STATE_ERROR);
            return;
        }

        if (file == null) {
            //Serious error here
            Log.e(TAG, "onNewSegment new file is null!");
            return;
        }

        // Have recorder swap which file it's recording to.
        File previousFile = recorder.updateFile(file);

        // Update current storage usage
        mCurrentStorageUsageBytes += previousFile.length();

        // Check storage usage before adding a new segment.
        if (mCurrentStorageUsageBytes >= mMaxStorageUsageBytes) {
            deleteOldestRecordings();
        }

        if (hasActiveRecording(camera)) {
            List<Recording> activeRecordings = mCameraToActiveRecordingsMap.computeIfAbsent(camera,
                    key -> new ArrayList<>());

            // Update the recording length, we add until there are no active recordings for camera.
            recordingState.setCurrRecordingLength(recordingState.getCurrRecordingLength()
                    + mSegmentLengthSec);

            for (Recording activeRecording : activeRecordings) {
                if (activeRecording.isActive()) {
                    boolean isRecordingComplete = isRecordingComplete(activeRecording);

                    if (mCurrentStorageUsageBytes >= mMaxStorageUsageBytes) {
                        //We are still oversize after deleteOldestRecordings above, which must
                        // mean we are in a very large recording and we need to drop early segments
                        deleteOldestSegments(activeRecording);
                    }

                    try {
                        // Add new segments to active recording, which also writes to m3u8.
                        activeRecording.addSegment(file);
                    } catch (IOException e) {
                        Log.e(TAG, "Failed to add new segment to m3u8 playlist: " + e);
                        notifyRecordingState(recordingState, STATE_ERROR);
                    }

                    if (isRecordingComplete) {
                        completeRecording(camera, activeRecording);

                        //Notify we are ready for new recordings.
                        notifyRecordingState(recordingState, STATE_READY);
                    }
                } else {
                    // Remove the inactive recordings - should never be here, they get cleaned up
                    // when marked inactive.
                    activeRecordings.remove(activeRecording);
                }
            }
        }

        // Update the pre roll.
        Queue<File> queueFiles = mCameraToPrerollQueue.computeIfAbsent(camera,
                it -> new LinkedList<>());

        long queueDuration = queueFiles.size() * mSegmentLengthSec;
        long prerollDuration = mCameraToPrerollLength.computeIfAbsent(camera,
                it -> DEFAULT_PREROLL);

        //Clean up pre roll queue
        while (queueDuration > prerollDuration) {
            Log.d(TAG, "Queue full of : " + queueFiles
                    .stream()
                    .map(File::getAbsolutePath)
                    .collect(Collectors.joining()));
            File oldFile = queueFiles.remove();
            if (!isFileInSavedRecording(oldFile) && !isFileInActiveRecording(oldFile)) {
                try {
                    FileUtils.deleteFile(oldFile);
                    mCurrentStorageUsageBytes -= oldFile.length();
                } catch (IOException e) {
                    Log.e(TAG, "Failed to delete queue file");
                    notifyRecordingState(recordingState, STATE_ERROR);
                    // We gotta crash otherwise on disk buffer will fill up storage.
                    throw new RuntimeException(e);
                }
            }
            queueDuration = queueFiles.size() * mSegmentLengthSec;
        }

        //Add current file we are recording to the queue list.
        queueFiles.add(file);
    }

    private void completeRecording(CameraDescription camera, Recording recording) {
        recording.endSession();

        // Clean up state so we go back to pre roll flow
        RecordingState state = createInitialRecordingState(camera);
        mCameraToStateMap.put(camera, state);

        RecordingRequest request = mRecordingToRequestsMap.get(recording);

        if (request != null) {
            try {
                request.getRecordingRequestResultListener().onResult(recording, null);
            } catch (RemoteException remoteException) {
                Log.w(TAG, "RecordingRequestResultListener Remote Exception");
                notifyRecordingState(state, STATE_ERROR);
            }
        }

        mCameraToActiveRecordingsMap
                .computeIfAbsent(camera, it -> new ArrayList<>())
                .remove(recording);
        mRecordingToRequestsMap.remove(recording);

        notifyRecordingState(state, STATE_FINISHED);
    }

    private void notifyRecordingState(RecordingState recordingState, int stateUpdate) {
        recordingState.setState(stateUpdate);
        if (mRecordingStateListener != null) {
            mRecordingStateListener.onStateUpdate(recordingState);
        }
    }

    /**
     * Handles a recording request.
     * @param request to be handled
     * @param clientId the calling client package
     * @return the recording session
     */
    public long handleNewRecordingRequest(RecordingRequest request, String clientId) {
        Log.i(TAG, "handleNewRecordingRequest: " + request);

        CameraDescription camera;

        camera = mStreamService.getCameraDescriptionFromName(request.getSensorName());

        buildSupportedCameras();
        // Check if the requested camera is supported.
        if (camera == null || !mSupportedCameras.contains(camera)) {
            Log.e(TAG, "handleNewRecordingRequest null state, failed to build new state");
            return STATE_UNAVAILABLE; // Camera not supported
        }

        // If we don't have a state it means we didn't build a state in `buildStates`, possibly
        // the camera wasn't supported then, but is supported now, so build if absent.
        RecordingState recordingState = mCameraToStateMap.computeIfAbsent(camera,
                it -> createInitialRecordingState(camera));
        Objects.requireNonNull(recordingState);

        // Grab all recordings ongoing for this camera.
        List<Recording> recordingsForCamera = mCameraToActiveRecordingsMap.computeIfAbsent(camera,
                it -> new ArrayList<>());

        RecordingRequest activeRequest;

        // Check if we have a recording for same camera and client.
        Recording activeRecording = recordingsForCamera.stream()
                .filter(it -> it.getClientId().equals(clientId))
                .filter(Recording::isActive)
                .findAny()
                .orElse(null);

        // Active recording means we have a recording for same camera same client.
        if (activeRecording != null) {
            activeRequest = mRecordingToRequestsMap.get(activeRecording);
            Objects.requireNonNull(activeRequest);
            activeRequest.setTimeStamp(System.currentTimeMillis());

            // We need to update the length.
            if (activeRequest.getRecordingLength().getLengthType() != RecordingLength.INDEFINITE
                    && request.getRecordingLength().getLengthType() != RecordingLength.INDEFINITE) {
                long activeRecordingEndTime = activeRequest.getRecordingLength().getLength()
                        + activeRequest.getTimeStamp();
                long newRequestEndTime =
                        request.getRecordingLength().getLength() + request.getTimeStamp();
                if (newRequestEndTime > activeRecordingEndTime) {
                    activeRequest.getRecordingLength().setLength(
                            request.getRecordingLength().getLength());
                }
            } else {
                // We are indefinite.
                activeRequest.getRecordingLength().setLengthType(RecordingLength.INDEFINITE);
            }
        // We do not have an ongoing recording the same camera and client, so we make a new one.
        } else {
            //Create initial recording and use passed in request.
            activeRecording = createInitialRecording(request, camera, clientId);
            activeRequest = request;

            // Get list of queue files renamed for a recording.
            Queue<File> preroll = copyPrerollToRecordingList(camera,
                    activeRecording.getGroupId());

            // Create playlist, add preroll, add to recording, create thumbnail add to recording.
            buildThumbnailAndPlaylist(camera, activeRecording, preroll);

            //Clear preroll
            //mCameraToPrerollQueue.computeIfAbsent(camera, it -> new LinkedList<>()).clear();

            // If we are in a new recording, we need to add to active recordings.
            mCameraToActiveRecordingsMap
                    .computeIfAbsent(camera, it -> new ArrayList<>())
                    .add(activeRecording);
        }

        // Update the state
        recordingState.setSessionId(activeRequest.getSessionId());
        recordingState.setGroupId(activeRecording.getGroupId());
        recordingState.setState(STATE_RECORDING);
        // Trigger is always updated to the latest trigger, we can make this a set instead.
        recordingState.setTrigger(activeRequest.getTrigger());
        activeRecording.setSessionId(activeRequest.getSessionId());
        // Trigger is always updated to the latest trigger, we can make this a set instead.
        activeRecording.setTrigger(activeRequest.getTrigger());
        activeRecording.setLocation(activeRequest.getLocation());
        activeRecording.setClientId(clientId);

        // Add mapping between recording and request
        mRecordingToRequestsMap.put(activeRecording, activeRequest);

        notifyRecordingState(recordingState, STATE_RECORDING);

        // Return either the previous session if same trigger, or the new session if new recording.
        return activeRequest.getSessionId();
    }

    private void buildThumbnailAndPlaylist(CameraDescription camera, Recording recording,
            Queue<File> preroll) {
        if (recording.getM3u8File() == null || recording.getThumbnailUri() == null) {
            try {
                //Creates thumbnail, adds file to state
                createThumbnail(recording, camera);
                //Using state and preroll makes the m3u8 file and adds it to meta data
                createM3U8File(recording, camera, preroll);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
    }

    /** Copies the pre roll files and returns the list of copied files */
    private Queue<File> copyPrerollToRecordingList(CameraDescription camera, long groupId) {
        Queue<File> prerollFiles = mCameraToPrerollQueue.computeIfAbsent(camera,
                it -> new LinkedList<>());
        Queue<File> updatedFiles = new LinkedList<>();
        for (File file : prerollFiles) {
            String originalPath = file.getAbsolutePath();
            String newFileName = originalPath.replaceFirst("-\\d+\\.", "-" + groupId + ".");
            File newFile = new File(newFileName);
            updatedFiles.add(newFile);
            try {
                // Copy the file instead of renaming
                Files.copy(file.toPath(), newFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                mCurrentStorageUsageBytes += file.length();
                Log.d(TAG, "Copied preroll file: " + originalPath + " to " + newFileName);
            } catch (IOException e) {
                Log.e(TAG, "Failed to copy preroll file: " + originalPath + " to " + newFileName,
                        e);
            }
        }

        return updatedFiles;
    }

    private boolean isRecordingComplete(Recording request) {
        if (request.getRecordingLength().getLengthType() == RecordingLength.INDEFINITE) {
            return false;
        }

        long now = ZonedDateTime.now().toInstant().toEpochMilli();
        return request.getRecordingLength().getLength() + request.getStartTime() < now;
    }

    private boolean isFileInActiveRecording(File file) {
        for (List<Recording> recordings : mCameraToActiveRecordingsMap.values()) {
            for (Recording recording : recordings) {
                if (recording.isActive() && recording.getActiveSegments().stream()
                        .anyMatch(segment -> new File(segment).getAbsolutePath().equals(
                                file.getAbsolutePath()))) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isFileInSavedRecording(File segmentFile) {
        List<Recording> recordings = getAllRecordings();
        for (Recording recording : recordings) {
            if (recording.getActiveSegments().stream().anyMatch(segment -> new File(
                    segment).getAbsolutePath().equals(segmentFile.getAbsolutePath()))) {
                return true;
            }
        }
        return false;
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

            RecordingState state = mCameraToStateMap.get(camera);

            if (state == null) {
                Log.w(TAG, "RecordingRequestResultListener null state for session");
                return completedRecording.get();
            }

            completeRecording(camera, completedRecording.get());

            //Notify we are ready for new recordings.
            notifyRecordingState(state, STATE_READY);
        }

        return null;
    }

    public List<RecordingRequest> getActiveRecordingRequests() {
        return List.copyOf(mRecordingToRequestsMap.values());
    }

    private long generateNewGroupId() {
        return UUID.randomUUID().getLeastSignificantBits();
    }

    /** If there is not active groupId, generates a new one and returns it */
    private long getActiveGroupIdOrGenerate() {
        long groupId = getActiveGroupId();

        if (groupId == PREROLL_GROUP) {
            groupId = generateNewGroupId();
        }

        return groupId;
    }

    /** If there is a current groupId, returns it, otherwise returns PREROLL_GROUP */
    private long getActiveGroupId() {
        return mCameraToActiveRecordingsMap.values().stream()
                .flatMap(List::stream)
                .findAny()
                .map(Recording::getGroupId)
                .orElse(PREROLL_GROUP);
    }

    private boolean isRecordingActive(Recording recording) {
        for (List<Recording> recordings : mCameraToActiveRecordingsMap.values()) {
            for (Recording activeRecording : recordings) {
                if (activeRecording.equals(recording) && activeRecording.isActive()) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasActiveRecording(CameraDescription camera) {
        return mCameraToActiveRecordingsMap.computeIfAbsent(camera,
                        it ->Collections.emptyList()).stream()
                .anyMatch(Recording::isActive);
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
        }
        return size;
    }

    /** Retrieves a list of all M3U8 playlist files from the external video storage directory. */
    public List<Recording> getAllRecordings() {
        File externalVideoDirectory = getExternalFileLocation();

        if (externalVideoDirectory == null || !externalVideoDirectory.exists()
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
        if (recording == null) {
            Log.e(TAG, "Invalid recording metadata for deletion.");
            return false;
        }

        if (isRecordingActive(recording)) {
            Log.w(TAG, "Cannot delete an active recording.");
            return false;
        }

        try {
            File m3u8File = new File(recording.getM3u8File());

            // Parse the M3U8 playlist to get video segment file paths
            List<String> segmentFilePaths = M3u8PlaylistReader.parsePlaylistToFiles(m3u8File);

            //Delete the recording from mappings so we can calculate if there are any shared files
            CameraDescription camera = mStreamService.getCameraDescription(recording.getSensorId());
            mCameraToActiveRecordingsMap
                    .computeIfAbsent(camera, it -> new ArrayList<>())
                    .remove(recording);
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
                }
            }

        } catch (IOException e) {
            Log.e(TAG, "Error deleting recording: " + e.getMessage());
            return false;
        }

        // empty state to just trigger a UI refresh on delete.
        RecordingState state = new RecordingState(
                PREROLL_SESSION, -1, -1, 0, null, RecordingState.STATE_DELETE);

        notifyRecordingState(state, RecordingState.STATE_DELETE);

        return true;
    }

    private void deleteOldestRecordings() {
        List<Recording> recordings = getAllRecordings();
        // Sort recordings by start time in ascending order (oldest first)
        recordings.sort(Comparator.comparingLong(Recording::getStartTime)); // Use List.sort()

        for (Recording recording : recordings) {
            if (deleteRecording(recording)) {
                // Update current storage usage
                mCurrentStorageUsageBytes -= calculateRecordingSize(recording);
                if (mCurrentStorageUsageBytes < mMaxStorageUsageBytes) {
                    break; // Stop deleting if the limit is no longer exceeded
                }
            }
        }
    }

    private void deleteOldestSegments(Recording recording) {
        List<String> segments = recording.getActiveSegments();

        for (String segment : segments) {
            File segmentFile = new File(segment);
            if (segmentFile.delete()) {
                mCurrentStorageUsageBytes -= segmentFile.length();
                if (mCurrentStorageUsageBytes < mMaxStorageUsageBytes) {
                    break;
                }
                try {
                    recording.removeSegment(segmentFile);
                } catch (IOException e) {
                    Log.e(TAG, "Failed to remove segment from playlist");
                }

                // Remove the segment from the pre roll.
                for (Queue<File> queue : mCameraToPrerollQueue.values()) {
                    queue.remove(segmentFile);
                }
            }
        }
    }

    /** Deletes files older than age threshold and then oldest files until at or under max size */
    private void pruneRecordings() {
        File storageDirectory = getExternalFileLocation();

        if (storageDirectory == null || !storageDirectory.exists()
                || !storageDirectory.isDirectory()) {
            Log.w(TAG, "Storage directory not available or not a directory.");
            return;
        }

        File[] files = storageDirectory.listFiles();
        if (files == null || files.length == 0) {
            return; // No files to clean up
        }

        long currentTime = System.currentTimeMillis();

        long totalSize = Arrays.stream(files)
                .filter(File::isFile)
                .mapToLong(File::length)
                .sum();

        // Delete files older than the age threshold
        for (File file : files) {
            if (file.isFile()
                    && !isFileInActiveRecording(file)
                    && currentTime - file.lastModified() > mFileAgeThresholdMs) {
                Log.v(TAG, "Deleting old file: " + file.getName());
                if (file.delete()) {
                    totalSize -= file.length();
                } else {
                    Log.w(TAG, "Failed to delete file: " + file.getName());
                }
            }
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

        mCurrentStorageUsageBytes = totalSize;
    }

    /** Removes mp4 files that are not contained in a m3u8, most likely old pre roll*/
    private void pruneOrphanedMP4Files() {
        File storageDirectory = getExternalFileLocation();
        if (!storageDirectory.exists() || !storageDirectory.isDirectory()) {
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
                    return M3u8PlaylistReader.parsePlaylistToFiles(m3u8File).contains(filePath);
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
    }

    /**
     * Returns whether this RecordingOrchestrator is running.
     */
    public boolean isRunning() {
        boolean hasSinks = !mCameraToSensorSinks.isEmpty();
        return mHandler != null && mHandler.hasMessages(LOOP_WHAT) && hasSinks;
    }

    /**  Restart the recordings. */
    public void restart() {
        Log.w(TAG, "restart called, this means something went down and we are recovering...");
        cleanup();
        init();
    }

    /** Cleanup recorder */
    public void cleanup() {
        mCameraToSensorSinks.values().forEach(FrameRecorderSink::stop);
        mCameraToSensorSinks.values().forEach(FrameRecorderSink::cleanup);
        mHandler.getLooper().quit();
        mCameraToSensorSinks.clear();
        mCameraToPrerollQueue.clear();
        mRecordingToRequestsMap.clear();
        mCameraToStateMap.clear();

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
    private void createM3U8File(Recording recording, CameraDescription camera,
            Queue<File> prerollFiles) throws IOException {
        RecordingState state = mCameraToStateMap.get(camera);

        if (state == null) {
            Log.e(TAG, "createM3U8File state null");
            // We have to yeet ourselves, nothing we can do here, we won't be able to build m3u8
            throw new RuntimeException("createM3U8File called without valid state.");
        }

        File m3U8File = getFileForPlaylist(camera, recording.getSessionId());
        recording.setM3u8File(m3U8File.getAbsolutePath());
        recording.setPlaylistWriter(new M3u8PlaylistWriter(m3U8File));
        recording.getPlaylistWriter().writePreroll(recording, prerollFiles);
    }

    /**
     * Creates a thumbnail from the supplied camera.
     * Adds it to the state.
     */
    private void createThumbnail(Recording recording, CameraDescription camera) {
        FrameRecorderSink sink = mCameraToSensorSinks.get(camera);
        if (recording == null || sink == null) return;

        File thumbnailfile = getFileForThumbnail(camera, recording.getSessionId());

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

    /** Creates file for segment, uses groupID since segments can be shared within a group. */
    private File getFileForSegment(CameraDescription camera, long groupId) throws IOException {
        String time = currentTimeString();
        String mp4File = String.format(Locale.getDefault(), "%s-%s-%d.mp4",
                camera.getName(), time, groupId);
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
                camera.getName(), time, sessionId);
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
                camera.getName(), time, sessionId);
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
        // Attempt to use OEM specified location.
        File externalStorage = null;
        String OEMLocation = "";
        Config config = ConfigReader.readConfig(mContext);

        if (config != null && config.getRecord() != null) {
            OEMLocation = ConfigReader.readConfig(mContext).getRecord().getSaveLocation();
            externalStorage = FileUtils.mkdir(OEMLocation);
            Log.d(TAG, "OEM: " + OEMLocation);
        }

        // Default to writable external storage in dashcam dir.
        if (externalStorage == null) {
            Log.d(TAG, "OEM: " + OEMLocation + " : failed, trying default");
            externalStorage = ExternalStorageUtils.getRemovableVideoDirectory(mContext);
        }

        if (externalStorage == null || !externalStorage.exists()) {
            Log.e(TAG, "Cannot save to default location, no recordings possible!");
        }

        return externalStorage;
    }

    private String currentTimeString() {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.systemDefault());
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
        return now.format(formatter);
    }

    /** Searches all passed in sensorGroups for supplied sensorId. */
    private SensorSource getSource(int sensorId, List<SensorGroup> sensorGroups) {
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
    private SensorGroup getSourceGroup(int sensorId, List<SensorGroup> sensorGroups) {
        Optional<SensorGroup> sensorGroup = SensorUtils.getSensorGroupForId(sensorId, sensorGroups);
        return sensorGroup.orElse(null);
    }
}
