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

import com.android.car.dashcam.config.Config;
import com.android.car.dashcam.config.ConfigReader;
import com.android.car.dashcam.config.Preroll;
import com.android.car.dashcam.config.Record;
import com.android.car.dashcam.recording.playlist.M3u8PlaylistReader;
import com.android.car.dashcam.recording.playlist.M3u8PlaylistWriter;
import com.android.car.dashcam.service.IStreamService;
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
import java.util.concurrent.atomic.AtomicInteger;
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
    private static final AtomicInteger sGroupCounter = new AtomicInteger(0);
    private final Context mContext;
    private final IStreamService mStreamService;
    private final Handler mHandler;
    /** List of cameras that are in an unrecoverable error state or are unsupported */
    Set<CameraDescription> mErrorStateCameras = new HashSet<>();
    Map<CameraDescription, Integer> mCameraRebuildCountMap = new HashMap<>();
    /** pre roll length */
    private final Map<CameraDescription, Long> mCameraToPreroll = new HashMap<>();
    /** Pre roll files */
    private final Map<CameraDescription, Queue<File>> mCameraToQueueMap = new HashMap<>();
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
            IStreamService streamService) {
        this.mContext = context;
        this.mSensorGroups = sensorGroups;
        this.mStreamService = streamService;

        HandlerThread ht = new HandlerThread("RecordingOrchestrator");
        ht.start();
        mHandler = new Handler(ht.getLooper());

        mHandler.post(this::pruneRecordings);
        mHandler.post(this::pruneOrphanedMP4Files);
        mHandler.post(this::init);
    }

    private void init() {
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

        mCurrentStorageUsageBytes = calculateStorageUsage();
        buildSupportedCameras();
        Config config = loadConfig();
        setDefaults(config);
        createPrerolls(config.getPreroll());
        buildStates();
        buildSinks();

        // Start main loop for updating segment files and m3u8 and recordings.
        mHandler.postDelayed(this::onNewSegments, LOOP_WHAT, mSegmentLengthSec);
    }

    private void setDefaults(Config config) {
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
        try {
            List<CameraDescription> cameras = mStreamService.getSupportedCameraDescriptions();
            mSupportedCameras = cameras.stream()
                    .filter(it -> !mErrorStateCameras.contains(it))
                    .collect(Collectors.toList());
        } catch (RemoteException e) {
            Log.w(TAG, "Failed buildSupportedCameras: " + e);
            mSupportedCameras = new ArrayList<>();
        }
    }

    private void createPrerolls(Preroll prerollConfig) {

        if (prerollConfig == null) {
            Log.w(TAG, "No preroll configuration found in config");
            return;
        }

        prerollConfig.getCameras().forEach(camera -> mSupportedCameras.stream()
                .filter(camDesc -> camera.getCameraType().name().equals(camDesc.getName()))
                .findAny()
                .ifPresent(
                        cameraDescription ->  {
                            mCameraToPreroll.put(cameraDescription, camera.getLength());
                            mCameraToQueueMap.put(cameraDescription, new LinkedList<>());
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
                buffer -> {
                    try {
                        mStreamService.returnFrameBuffer(camera.getSensorId(), buffer);
                    } catch (RemoteException e) {
                        throw new RuntimeException(e);
                    }
                }, file, isNative);
        mCameraToSensorSinks.put(camera, sensorSink);
        sensorSink.start();

        // Add fd to circular queue
        Queue<File> queue = mCameraToQueueMap.computeIfAbsent(camera, it -> new LinkedList<>());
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

    private Recording createInitialRecording(RecordingRequest request, CameraDescription camera) {
        return new Recording(camera.getSensorId(), null, null,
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

    /** Main recording loop. */
    private void onNewSegments() {
        buildSupportedCameras();
        for (CameraDescription camera : mSupportedCameras) {
            if (checkAndRebuildSinkIfNeeded(camera)) {
                onNewSegment(camera);
            }
        }

        //Cleanup files
        pruneRecordings();

        mHandler.postDelayed(this::onNewSegments, LOOP_WHAT, mSegmentLengthSec);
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
            Log.e(TAG, "updateQueue getFileForSegment failed!" + e.getMessage());
            notifyRecordingState(recordingState, STATE_ERROR);
            return;
        }

        // Check storage usage before adding a new segment.
        if (mCurrentStorageUsageBytes >= mMaxStorageUsageBytes) {
            deleteOldestRecordings();
        }

        // Have recorder swap which file it's recording to.
        recorder.updateFile(file);

        if (hasActiveRecording(camera)) {
            List<Recording> activeRecordings = mCameraToActiveRecordingsMap.computeIfAbsent(camera,
                    key -> new ArrayList<>());
            Objects.requireNonNull(activeRecordings);

            // Update the recording length, we add until there are no active recordings for camera.
            recordingState.setCurrRecordingLength(recordingState.getCurrRecordingLength()
                    + mSegmentLengthSec);

            for (Recording activeRecording : activeRecordings) {
                if (activeRecording.isActive()) {
                    boolean isRecordingComplete = checkRecordingComplete(activeRecording);

                    if (mCurrentStorageUsageBytes >= mMaxStorageUsageBytes) {
                        //We are still oversize after deleteOldestRecordings above, which must
                        // mean we are in a very large recording and we need to drop early segments
                        deleteOldestSegments(activeRecording);
                    }

                    try {
                        //We are in a recording, we add new segments to active recording, which
                        // also write to m3u8.
                        activeRecording.addSegment(file);
                    } catch (IOException e) {
                        Log.e(TAG, "Failed to add new segment to m3u8 playlist: " + e);
                        notifyRecordingState(recordingState, STATE_ERROR);
                    }

                    if (isRecordingComplete) {
                        completeRecording(camera, activeRecording);
                    }
                } else {
                    // Remove the inactive recordings - should never be here, they get cleaned up
                    // when marked inactive.
                    activeRecordings.remove(activeRecording);
                }
            }
        // We are not in a recording, so we need to update the pre roll.
        } else {
            Queue<File> queueFiles = mCameraToQueueMap.computeIfAbsent(camera,
                    it -> new LinkedList<>());
            Objects.requireNonNull(queueFiles);

            long queueDuration = queueFiles.size() * mSegmentLengthSec;
            long prerollDuration = mCameraToPreroll.computeIfAbsent(camera,  it -> DEFAULT_PREROLL);
            //Clean up pre roll queue
            while (queueDuration > prerollDuration) {
                Log.d(TAG, "Queue full of : " + queueFiles
                        .stream()
                        .map(File::getAbsolutePath)
                        .collect(Collectors.joining()));
                File oldFile = queueFiles.remove();
                try {
                    FileUtils.deleteFile(oldFile);
                } catch (IOException e) {
                    Log.e(TAG, "Failed to delete queue file");
                    notifyRecordingState(recordingState, STATE_ERROR);
                    // We gotta crash otherwise on disk buffer will fill up storage.
                    throw new RuntimeException(e);
                }
                queueDuration = queueFiles.size() * mSegmentLengthSec;
            }

            //Add current file we are recording to the queue list.
            queueFiles.add(file);

            //Notify we are ready for new recordings.
            notifyRecordingState(recordingState, STATE_READY);
        }

        // Update current storage usage
        mCurrentStorageUsageBytes += file.length();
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
     * @return the recording session
     */
    public long handleNewRecordingRequest(RecordingRequest request) {
        Log.i(TAG, "handleNewRecordingRequest: " + request);

        CameraDescription camera;

        try {
            camera = mStreamService.getCameraDescriptionFromName(request.getSensorName());
        } catch (RemoteException e) {
            Log.e(TAG, "handleNewRecordingRequest failed, camera not supported");
            return STATE_ERROR;
        }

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

        //Check if we have a previous recording with the same camera and trigger.
        // If we do, then we just add the current trigger end time and location to it.
        // If we don't then we create a new recording.
        List<Recording> recordingsForCamera = mCameraToActiveRecordingsMap.computeIfAbsent(camera,
                it -> new ArrayList<>());

        RecordingRequest activeRequest;

        Recording activeRecording = recordingsForCamera.stream()
                .filter(it -> it.isActive() && it.getTrigger().equals(request.getTrigger()))
                .findAny()
                .orElse(null);

        // Active recording means we have a recording for same camera same trigger.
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
        } else {
            activeRecording = createInitialRecording(request, camera);
            activeRequest = request;
            // If we are in a new recording, we need to add to active recordings.
            mCameraToActiveRecordingsMap
                    .computeIfAbsent(camera, it -> new ArrayList<>())
                    .add(activeRecording);
        }

        // Update the state
        recordingState.setSessionId(activeRequest.getSessionId());
        recordingState.setGroupId(activeRecording.getGroupId());
        recordingState.setState(STATE_RECORDING);
        recordingState.setTrigger(activeRequest.getTrigger());
        activeRecording.setSessionId(activeRequest.getSessionId());
        activeRecording.setTrigger(activeRequest.getTrigger());
        activeRecording.setLocation(activeRequest.getLocation());

        // Get list of queue files renamed for a recording.
        Queue<File> preroll = copyPrerollToRecordingList(camera, activeRecording.getGroupId());

        //Clear preroll
        mCameraToQueueMap.computeIfAbsent(camera, it -> new LinkedList<>()).clear();

        // Create playlist, add preroll to it, add to recording. Create thumbnail add to recording.
        buildThumbnailAndPlaylist(camera, activeRecording, preroll);

        // Add mapping between recording and request
        mRecordingToRequestsMap.put(activeRecording, activeRequest);

        notifyRecordingState(recordingState, STATE_RECORDING);

        // Return either the previous session if same trigger, or the new session if new recoreding.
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

    private Queue<File> copyPrerollToRecordingList(CameraDescription camera, long sessionId) {
        Queue<File> prerollFiles = mCameraToQueueMap.computeIfAbsent(camera,
                it -> new LinkedList<>());
        Queue<File> updatedFiles = new LinkedList<>();
        for (File file : prerollFiles) {
            String originalPath = file.getAbsolutePath();
            String newFileName = originalPath.replaceFirst("-\\d+\\.", "-" + sessionId + ".");
            File newFile = new File(newFileName);
            updatedFiles.add(newFile);
            try {
                boolean success = file.renameTo(newFile);
                if (success) {
                    Log.d(TAG, "Renamed preroll file: " + originalPath + " to " + newFileName);
                } else {
                    Log.e(TAG, "Failed to rename preroll file: " + originalPath + " to "
                            + newFileName);
                }
            } catch (SecurityException | NullPointerException e) {
                Log.e(TAG, "Failed to rename preroll file: " + originalPath);
            }
        }

        //Return the list of renamed files.
        return updatedFiles;
    }

    private boolean checkRecordingComplete(Recording request) {
        if (request.getRecordingLength().getLengthType() == RecordingLength.INDEFINITE) {
            return false;
        }

        long now = ZonedDateTime.now().toInstant().toEpochMilli();
        return request.getRecordingLength().getLength() + request.getStartTime() < now;
    }

    /** Cancels RecordingRequest for the specified session Id */
    public Recording cancelRecordingRequest(@RecordingSession long sessionId) {

        Optional<Recording> completedRecording = mRecordingToRequestsMap.keySet()
                .stream()
                .filter((it) -> it.getSessionId() == sessionId)
                .findFirst();

        if (completedRecording.isPresent()) {
            CameraDescription camera;

            try {
                camera =
                        mStreamService.getCameraDescription(completedRecording.get().getSensorId());
            } catch (RemoteException e) {
                return completedRecording.get();
            }

            RecordingState state = mCameraToStateMap.get(camera);

            if (state == null) {
                Log.w(TAG, "RecordingRequestResultListener null state for session");
                return completedRecording.get();
            }

            completeRecording(camera, completedRecording.get());
        }

        return null;
    }

    public List<RecordingRequest> getActiveRecordingRequests() {
        return List.copyOf(mRecordingToRequestsMap.values());
    }

    private long generateNewGroupId() {
        long timestamp = System.currentTimeMillis();
        int count = sGroupCounter.getAndIncrement();
        return (timestamp << 32) | count;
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
    public boolean deleteRecording(Recording recordingMetaData) {
        if (recordingMetaData == null) {
            Log.e(TAG, "Invalid recording metadata for deletion.");
            return false;
        }

        if (isRecordingActive(recordingMetaData)) {
            Log.w(TAG, "Cannot delete an active recording.");
            return false;
        }

        try {
            File m3u8File = new File(recordingMetaData.getM3u8File());

            // Parse the M3U8 playlist to get video segment file paths
            List<String> segmentFilePaths = M3u8PlaylistReader.parsePlaylistToFiles(m3u8File);

            // Delete each video segment
            for (String segmentFilePath : segmentFilePaths) {
                File segmentFile = new File(segmentFilePath);
                if (segmentFile.exists()) {
                    if (!segmentFile.delete()) {
                        Log.w(TAG, "Failed to delete segment file: " + segmentFilePath);
                        return false;
                    }
                }
            }

            // Delete thumbnail file if it exists
            if (recordingMetaData.getThumbnailUri() != null) {
                if (!FileUtils.deleteFile(new File(recordingMetaData.getThumbnailUri()))) {
                    Log.w(TAG, "Failed to delete thumbnail file.");
                    return false;
                }
            }

            // Finally, delete the M3U8 playlist file
            if (!FileUtils.deleteFile(m3u8File)) {
                Log.w(TAG, "Failed to delete M3U8 file.");
                return false;
            }

        } catch (IOException e) {
            Log.e(TAG, "Error deleting recording: " + e.getMessage());
            return false;
        }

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
            }
        }
    }

    private void pruneRecordings() {
        File storageDirectory = getExternalFileLocation();
        if (storageDirectory == null || !storageDirectory.exists()
                || !storageDirectory.isDirectory()) {
            Log.w(TAG, "Storage directory not available or not a directory.");
            return;
        }

        File[] files = storageDirectory.listFiles();
        if (files == null) {
            return; // No files to clean up
        }

        long currentTime = System.currentTimeMillis();
        long totalSize = 0;

        for (File file : files) {

            if (file.isFile()) {
                totalSize += file.length();

                // Check age:
                if (currentTime - file.lastModified() > mFileAgeThresholdMs) {
                    Log.v(TAG, "Deleting old file: " + file.getName());
                    if (file.delete()) {
                        mCurrentStorageUsageBytes -= file.length();
                        totalSize -= file.length();
                    } else {
                        Log.w(TAG, "Failed to delete file: " + file.getName());
                    }
                }

                // Check size
                if (totalSize > mMaxStorageUsageBytes) {
                    Log.v(TAG, "Deleting file to free up space: " + file.getName());
                    if (file.delete()) {
                        mCurrentStorageUsageBytes -= file.length();
                        totalSize -= file.length();
                    } else {
                        Log.w(TAG, "Failed to delete file: " + file.getName());
                    }
                }
            }
        }
    }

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
        mCameraToQueueMap.clear();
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
    private void createM3U8File(Recording metaData, CameraDescription camera,
            Queue<File> prerollFiles) throws IOException {
        RecordingState state = mCameraToStateMap.get(camera);

        if (state == null) {
            Log.e(TAG, "createM3U8File state null");
            // We have to yeet ourselves, nothing we can do here, we won't be able to build m3u8
            throw new RuntimeException("createM3U8File called without valid state.");
        }

        File m3U8File = getFileForPlaylist(camera, metaData.getGroupId());
        metaData.setM3u8File(m3U8File.getAbsolutePath());
        metaData.setPlaylistWriter(new M3u8PlaylistWriter(m3U8File));
        metaData.getPlaylistWriter().writePreroll(metaData, prerollFiles);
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

    private File getFileForPlaylist(CameraDescription camera, long groupId) {
        String time = currentTimeString();
        String m3u8File = String.format(Locale.getDefault(), "%s-%s-%d.m3u8",
                camera.getName(), time, groupId);
        File file;
        try {
            file = FileUtils.getOrCreateFile(getExternalFileLocation(), m3u8File);
        } catch (IOException e) {
            Log.e(TAG, "getFileForPlaylist -> getOrCreateFile failed: " + e.getMessage());
            return null;
        }
        return file;
    }

    private File getFileForThumbnail(CameraDescription camera, long groupId) {
        String time = currentTimeString();
        String bmpFile = String.format(Locale.getDefault(), "%s-%s-%d.jpg",
                camera.getName(), time, groupId);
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
