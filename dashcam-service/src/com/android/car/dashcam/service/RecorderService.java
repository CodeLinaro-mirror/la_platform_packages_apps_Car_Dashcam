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

import android.content.Context;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteCallbackList;
import android.os.RemoteException;
import android.util.Log;

import com.android.car.dashcam.recording.ErrorStatus;
import com.android.car.dashcam.recording.IRecordingStateListener;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingOrchestrator;
import com.android.car.dashcam.recording.RecordingRequest;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.recording.RecordingStateListener;

import java.util.ArrayList;
import java.util.List;

/**
 * Default implementation of IRecorderService
 */
public class RecorderService extends IRecorderService.Stub implements ICarDashcamServiceBase {

    public static final String TAG = RecorderService.class.getSimpleName();

    private final Context mContext;
    private final RemoteCallbackList<IRecordingStateListener> mListeners = new RemoteCallbackList();
    RecordingOrchestrator mRecordingOrchestrator;
    Handler mWatchHandler;

    RecordingStateListener mRecordingStateListener = new RecordingStateListener() {
        @Override
        public void onStateUpdate(RecordingState state) {
            int count = mListeners.beginBroadcast();
            for (int i = 0; i < count; i++) {
                try {
                    mListeners.getBroadcastItem(i).onStateUpdate(state);
                } catch (RemoteException e) {
                    Log.w(TAG, "onStateUpdate -> Client died while sending callback", e);
                }
            }
            mListeners.finishBroadcast();
        }
    };

    public RecorderService(Context context, RecordingOrchestrator recordingOrchestrator) {
        this.mContext = context;
        mRecordingOrchestrator = recordingOrchestrator;
        recordingOrchestrator.setRecordingStateListener(mRecordingStateListener);

        HandlerThread ht = new HandlerThread("recorder");
        ht.start();
        mWatchHandler = new Handler(ht.getLooper());

        // This is too buggy atm. We don't have a good way of knowing when a sink/source is down.
        //TODO(b/358428172): Fix recorder watchdog
         //mWatchHandler.postDelayed(this::checkAndRestart, 30_000L);
    }

    /**
     * Not implemented, we have a local instance of this service stub API in CarDashcamService
     * which is a foreground service, so this API will not become unreachable. In the case
     * there is a custom IRecordingService Implementation, we need to start the service
     * foregrounded so it does not get collected or shut down by the system. Service is
     * responsible for going foreground.
     */
    @Override
    public void startForeground() throws RemoteException {

    }

    private void checkAndRestart() {
        if (!mRecordingOrchestrator.isRunning()) {
            Log.e(TAG, "checkAndRestart -> mRecordingOrchestrator not running! Restarting");
            mRecordingOrchestrator.restart();
        }
        mWatchHandler.postDelayed(this::checkAndRestart, 30_000L);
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
        long sessionId = recordSessionId();
        recordingRequest.setSessionId(sessionId);
        return mRecordingOrchestrator.handleNewRecordingRequest(recordingRequest);
    }

    @Override
    public long[] startRecordings(List<RecordingRequest> recordingRequests) {
        checkPermission();

        if (recordingRequests == null) return new long[]{ErrorStatus.INVALID_PARAMETERS};

        List<Long> results = new ArrayList<>();

        for (RecordingRequest request : recordingRequests) {
            request.setSessionId(recordSessionId());
            results.add(mRecordingOrchestrator.handleNewRecordingRequest(request));
        }

        return results.stream()
                .mapToLong(Long::longValue)
                .toArray();
    }

    @Override
    public Recording stopRecording(long session) {
        checkSessionId(session);
        checkPermission();
        return mRecordingOrchestrator.cancelRecordingRequest(session);
    }

    @Override
    public List<RecordingRequest> getActiveRecordings() {
        checkPermission();
        return mRecordingOrchestrator.getActiveRecordingRequests();
    }

    @Override
    public List<Recording> getRecordings() {
        checkPermission();
        //TODO: grantUriPermission for each file URI in the recordings.
        return mRecordingOrchestrator.getAllRecordings();
    }

    @Override
    public boolean deleteRecording(Recording recording) {
        checkPermission();
        return mRecordingOrchestrator.deleteRecording(recording);
    }

    @Override
    public long recordSessionId() {
        int callingUid = Binder.getCallingUid();
        String callingPackage = mContext.getPackageManager().getNameForUid(callingUid);
        long session = generateSessionId();
        sSessionPackageMap.put(session, callingPackage);
        return session;
    }

    private void checkPermission() {
        enforcePermissions(mContext, "android.car.permission.USE_DASHCAM_RECORDER");
    }

    private void checkSessionId(long sessionId) {
        int callingUid = Binder.getCallingUid();
        String callingPackage = mContext.getPackageManager().getNameForUid(callingUid);
        if (!sSessionPackageMap.containsKey(sessionId) || !sSessionPackageMap.get(sessionId).equals(
                callingPackage)) {
            throw new SecurityException("Invalid SessionId");
        }
    }
}
