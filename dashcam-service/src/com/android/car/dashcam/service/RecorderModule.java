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

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteCallbackList;
import android.os.RemoteException;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import com.android.car.dashcam.recording.ErrorStatus;
import com.android.car.dashcam.recording.IRecordingDeleteResultListener;
import com.android.car.dashcam.recording.IRecordingStateListener;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingOrchestrator;
import com.android.car.dashcam.recording.RecordingRequest;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.recording.RecordingStateListener;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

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
    public int init(Context context, RecordingOrchestrator recordingOrchestrator,
            String oemAppPackage) {
        this.mContext = context;
        mRecordingOrchestrator = recordingOrchestrator;
        recordingOrchestrator.setRecordingStateListener(mRecordingStateListener);

        HandlerThread ht = new HandlerThread("recorder");
        ht.start();
        mHandler = new Handler(ht.getLooper());

        this.mOEMAppPackage = oemAppPackage;

        //TODO(b/358428172): Fix recorder watchdog, This is too buggy atm. We don't have a good
        // way of knowing when a sink/source is down.
        //mHandler.postDelayed(this::checkAndRestart, 30_000L);

        return NO_INIT_ERROR;
    }

    private void checkAndRestart() {
        if (!mRecordingOrchestrator.isRunning()) {
            Log.e(TAG, "checkAndRestart -> mRecordingOrchestrator not running! Restarting");
            mRecordingOrchestrator.restart();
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

        // Temp sessionId until confirmed by recording module
        long tempSessionId = generateSessionId();

        //This is caller package if IPC otherwise it is dashcam service package.
        String clientPackage = getClientPackage();

        for (RecordingRequest request : recordingRequests) {
            // Set session ID here, if an ongoing recording, orchestrator will return that sessionId
            request.setSessionId(tempSessionId);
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
    public Recording stopRecording(long session) {
        if (!isValidSessionId(session)) {
            return null;
        }

        checkPermission();

        String clientId = getClientPackage();

        Recording recording = mRecordingOrchestrator.getActiveRecording(session);

        if (recording != null
                && (recording.getClientId().equals(clientId) || clientId.equals(mOEMAppPackage))) {
            return mRecordingOrchestrator.cancelRecordingRequest(session);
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
        List<Recording> filterRecordings = recordings.stream()
                .filter(it -> isValidClientId(it.getClientId(), clientId))
                .toList();

        // Grant URI permissions for each file in the recordings
        for (Recording recording : filterRecordings) {
            grantUriPermissionsForRecording(recording);
        }

        return recordings;
    }

    private void grantUriPermissionsForRecording(Recording recording) {
        Set<String> segmentFilePaths = recording.getRecordedSegments().keySet();

        try {
            // Grant permissions for each segment file
            for (String segmentFilePath : segmentFilePaths) {
                grantUriPermissionForFile(segmentFilePath);
            }

            // Grant permission for the m3u8 playlist file
            grantUriPermissionForFile(recording.getM3u8File());

            // Grant permission for the thumbnail file
            if (recording.getThumbnailUri() != null) {
                grantUriPermissionForFile(recording.getThumbnailUri());
            }
        } catch (IllegalArgumentException e) {
            Log.v(TAG, "Failed to grant URI permissions: " + e.getMessage());
        }
    }

    @SuppressLint("SetWorldReadable")
    private void grantUriPermissionForFile(String filePath) throws IllegalArgumentException {
        int callingUid = Binder.getCallingUid();
        String callingPackage = mContext.getPackageManager().getNameForUid(callingUid);
        File file = new File(filePath);

        // TODO: Remove once we have multi client fully implemented.
        boolean wasSetWorldReadable = file.setReadable(true, false);

        if (!wasSetWorldReadable) {
            Log.i(TAG, "Cannot set world readable");
        }

        Uri contentUri = FileProvider.getUriForFile(mContext,
                "com.android.car.dashcam.service.fileprovider",
                file);
        mContext.grantUriPermission(callingPackage, contentUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    @Override
    public void deleteRecording(Recording recording,
                                @Nullable IRecordingDeleteResultListener listener) {
        checkPermission();

        String clientId = getClientPackage();

        //We need a better check here, client can spoof the clientId
        if (isValidClientId(recording.getClientId(), clientId)) {
            mHandler.post(() -> {
                boolean result = mRecordingOrchestrator.deleteRecording(recording);
                if (listener != null) {
                    mHandler.post(() -> {
                        try {
                            listener.onDeleteResult(result);
                        } catch (RemoteException e) {
                            Log.w(TAG, "deleteRecording callback RemoteException: " + e);
                        }
                    });
                }
            });
        } else {
            Log.w(TAG, "deleteRecording: Invalid clientId");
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
