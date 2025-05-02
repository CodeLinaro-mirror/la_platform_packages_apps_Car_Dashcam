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

import static com.android.car.dashcam.recording.provider.RecordingProvider.TYPE_PLAYLIST;
import static com.android.car.dashcam.recording.provider.RecordingProvider.TYPE_SEGMENT;
import static com.android.car.dashcam.recording.provider.RecordingProvider.TYPE_THUMBNAIL;

import android.content.Context;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteCallbackList;
import android.os.RemoteException;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.car.dashcam.recording.ErrorStatus;
import com.android.car.dashcam.recording.IRecordingDeleteResultListener;
import com.android.car.dashcam.recording.IRecordingStateListener;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingOrchestrator;
import com.android.car.dashcam.recording.RecordingRequest;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.recording.RecordingStateListener;
import com.android.car.dashcam.recording.provider.RecordingProvider;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * Default implementation of IRecorderService
 */
public class RecorderModule extends CarDashcamModuleBase implements IRecorderModule {

    public static final String TAG = RecorderModule.class.getSimpleName();
    public static final int NO_INIT_ERROR = 0;
    private Context mContext;
    private final RemoteCallbackList<IRecordingStateListener> mListeners =
            new RemoteCallbackList<>();
    RecordingOrchestrator mRecordingOrchestrator;
    Handler mHandler;
    ReentrantLock mLock = new ReentrantLock();
    private String mOEMAppPackage;


    RecordingStateListener mRecordingStateListener = new RecordingStateListener() {
        @Override
        public void onStateUpdate(RecordingState state) {
            mLock.lock();
            int count = mListeners.beginBroadcast();
            for (int i = 0; i < count; i++) {
                try {
                    //TODO: Only send messages to valid clients for the message see isValidClientId
                    mListeners.getBroadcastItem(i).onStateUpdate(state);
                } catch (RemoteException e) {
                    Log.w(TAG, "onStateUpdate -> Client died while sending callback", e);
                }
            }

            mListeners.finishBroadcast();
            mLock.unlock();
        }
    };

    @Override
    public int init(Context context, IStreamModule streamModule, String oemAppPackage) {
        HandlerThread ht = new HandlerThread("recorder");
        ht.start();
        mHandler = new Handler(ht.getLooper());

        this.mContext = context;
        mRecordingOrchestrator = new RecordingOrchestrator(context, streamModule);
        mRecordingOrchestrator.setRecordingStateListener(mRecordingStateListener);
        // Init is blocking on pruning recordings.
        mHandler.post(() -> mRecordingOrchestrator.init());


        this.mOEMAppPackage = oemAppPackage;

        //TODO(b/358428172): Fix recorder watchdog, This is too buggy atm. We don't have a good
        // way of knowing when a sink/source is down.
        //mHandler.postDelayed(this::checkAndRestart, 30_000L);

        return NO_INIT_ERROR;
    }

    private void checkAndRestart() {
        if (!mRecordingOrchestrator.isRunning()) {
            Log.e(TAG, "checkAndRestart -> mRecordingOrchestrator not running! Restarting");
            mHandler.post(() -> mRecordingOrchestrator.restart());
        }
        mHandler.postDelayed(this::checkAndRestart, 30_000L);
    }

    @Override
    public void addRecordingStateListener(IRecordingStateListener listener) {
        checkPermission();
        mListeners.register(listener);
    }

    @Override
    public void removeRecordingStateListener(IRecordingStateListener listener) {
        checkPermission();
        mListeners.unregister(listener);
    }

    @Override
    public long startRecording(RecordingRequest recordingRequest) {
        checkPermission();
        if (recordingRequest == null) return ErrorStatus.INVALID_PARAMETERS;
        // Temp sessionId until confirmed by recording module
        long tempSessionId = generateSessionId();
        // Set session ID here, if an ongoing recording, orchestrator will return that sessionId
        recordingRequest.setSessionId(tempSessionId);
        //This is caller package if IPC otherwise it is dashcam service package.
        String clientPackage = getClientPackage();
        // Handle new recording, and get confirmed sessionId
        long confirmedSessionId =
                mRecordingOrchestrator.handleNewRecordingRequest(recordingRequest, clientPackage);
        mSessionPackageMap.put(confirmedSessionId, clientPackage);
        return confirmedSessionId;
    }

    @Override
    public long[] startRecordings(List<RecordingRequest> recordingRequests) {
        checkPermission();

        if (recordingRequests == null) return new long[]{ErrorStatus.INVALID_PARAMETERS};

        List<Long> results = new ArrayList<>();

        //This is caller package if IPC otherwise it is dashcam service package.
        String clientPackage = getClientPackage();

        for (RecordingRequest request : recordingRequests) {
            if (request == null || request.getSensorId() == null) continue;
            // Temp sessionId until confirmed by recording module, this will be overwritten if there
            // is already an ongoing session for this sensor.
            request.setSessionId(generateSessionId());
            // Get confirmed sessionId, will be tempSessionId unless there is a current recording
            // for the same client and camera, and in that case it will be that sessionId
            long confirmedSessionId = mRecordingOrchestrator.handleNewRecordingRequest(request,
                    clientPackage);
            mSessionPackageMap.put(confirmedSessionId, clientPackage);
            results.add(confirmedSessionId);
        }

        return results.stream()
                .mapToLong(Long::longValue)
                .toArray();
    }

    @Override
    public Recording stopRecording(long sessionId) {
        if (!isValidSessionId(sessionId)) {
            return null;
        }

        checkPermission();

        String clientId = getClientPackage();

        Recording recording = mRecordingOrchestrator.getActiveRecording(sessionId);

        if (recording != null
                && (recording.getClientId().equals(clientId) || clientId.equals(mOEMAppPackage))) {
            return mRecordingOrchestrator.cancelRecordingRequest(sessionId);
        } else {
            Log.w(TAG, "deleteRecording: Invalid clientId or invalid sessionId");
        }

        return null;
    }

    @Override
    public List<RecordingRequest> getActiveRecordings() {
        checkPermission();
        return mRecordingOrchestrator.getActiveRecordingRequests();
    }

    @Override
    public List<Recording> getRecordings() {
        checkPermission();
        String clientId = getClientPackage();
        List<Recording> recordings = mRecordingOrchestrator.getAllRecordings();

        return recordings.stream()
                .filter(it -> isValidClientId(it.getClientId(), clientId))
                .map(this::mapRecordingToContentUris) // Map path to URI
                .collect(Collectors.toList());
    }

    /**
     * We map the absolute file paths to URIs for the content provider to use.
     * This is done for 2 reasons, 1 not expose the file path to client, 2 for permissions.
     */
    private Recording mapRecordingToContentUris(Recording recording) {
        Map<String, Long> contentUriSegments = new HashMap<>();
        for (Map.Entry<String, Long> entry : recording.getRecordedSegments().entrySet()) {
            File segmentFile = new File(entry.getKey());
            String fileName = segmentFile.getName();
            contentUriSegments.put(
                    RecordingProvider.Companion.buildUriForFile(TYPE_SEGMENT, fileName).toString(),
                    entry.getValue());
        }

        String m3u8ContentUri = null;
        File m3u8File = new File(recording.getM3u8File());
        if (m3u8File.exists()) {
            String relativeM3u8Path = m3u8File.getName();
            m3u8ContentUri = RecordingProvider.Companion.buildUriForFile(TYPE_PLAYLIST,
                    relativeM3u8Path).toString();
        }

        String thumbnailContentUri = null;
        if (recording.getThumbnailUri() != null) {
            File thumbnailFile = new File(recording.getThumbnailUri());
            String thumbnailFileName = thumbnailFile.getName();
            thumbnailContentUri =
                    RecordingProvider.Companion.buildUriForFile(TYPE_THUMBNAIL,
                            thumbnailFileName).toString();
        }

        return new Recording(recording.getSensorId(), recording.getClientId(), thumbnailContentUri,
                m3u8ContentUri, recording.getStartTimestampMs(), recording.getResolution(),
                recording.getSegmentLengthMs(), recording.getRecordingLength(),
                recording.getVideoCodec(), recording.getVideoBitrate(), recording.getLocation(),
                recording.getSessionId(), recording.getGroupId(), contentUriSegments,
                recording.getEventMap(), recording.getEndTimestampMs());
    }

    @Override
    public void deleteRecording(Recording recordingFromClient,
            @Nullable IRecordingDeleteResultListener listener) {
        checkPermission();

        String callingClientPackage = getClientPackage();
        if (recordingFromClient == null) {
            Log.w(TAG, "deleteRecording called with null recording object.");
            notifyDeleteResult(listener, false);
            return;
        }

        // Validate if the client is allowed to delete this recording
        // We need a better check here, client can spoof the clientId.
        if (!isValidClientId(recordingFromClient.getClientId(), callingClientPackage)) {
            Log.w(TAG, "deleteRecording: Invalid clientId. Client '" + callingClientPackage
                    + "' tried to delete recording for '" + recordingFromClient.getClientId()
                    + "'");
            notifyDeleteResult(listener, false);
            return;
        }

        long sessionIdToDelete = recordingFromClient.getSessionId();
        List<Recording> recordings = mRecordingOrchestrator.getAllRecordings();
        // Find the original Recording object using the sessionId
        Recording originalRecordingToDelete = null;
        for (Recording recording : recordings) {
            if (recording.getSessionId() == sessionIdToDelete) {
                originalRecordingToDelete = recording;
                break;
            }
        }

        if (originalRecordingToDelete == null) {
            Log.e(TAG, "Could not find original recording with sessionId: " + sessionIdToDelete
                    + " in orchestrator's list. Cannot delete.");
            notifyDeleteResult(listener, false);
            return;
        }

        // Now call the orchestrator with the Recording object containing actual file paths
        final Recording finalRecordingForDeletion = originalRecordingToDelete;
        mHandler.post(() -> {
            boolean result = mRecordingOrchestrator.deleteRecording(finalRecordingForDeletion);
            Log.i(TAG, "Deletion result for sessionId " + sessionIdToDelete + ": " + result);
            notifyDeleteResult(listener, result);
        });
    }

    // Helper to notify listener on the correct handler
    private void notifyDeleteResult(@Nullable IRecordingDeleteResultListener listener,
            boolean success) {
        if (listener != null) {
            mHandler.post(() -> {
                try {
                    listener.onDeleteResult(success);
                } catch (RemoteException e) {
                    Log.w(TAG, "deleteRecording callback RemoteException: " + e);
                }
            });
        }
    }

    @Override
    public long recordSessionId() {
        // Not implemented
        return -1L;
    }

    private void checkPermission() {
        enforcePermissions(mContext, "android.car.permission.USE_DASHCAM_RECORDER");
    }

    private boolean isValidSessionId(long sessionId) {
        int callingUid = Binder.getCallingUid();
        String callingPackage = mContext.getPackageManager().getNameForUid(callingUid);
        return mSessionPackageMap.containsKey(sessionId)
                && mSessionPackageMap.get(sessionId).equals(callingPackage);
    }

    private boolean isValidClientId(String targetId, String callerId) {
        return targetId == null //No target
                || targetId.equals(mContext.getPackageName()) // Service
                || targetId.equals(RecordingState.GLOBAL_CLIENT) //Global
                || targetId.equals(callerId) // Target & Caller
                || callerId.equals(mOEMAppPackage); // Oem app
    }

    private String getClientPackage() {
        int callingUid = Binder.getCallingUid();
        return mContext.getPackageManager().getNameForUid(callingUid);
    }
}
