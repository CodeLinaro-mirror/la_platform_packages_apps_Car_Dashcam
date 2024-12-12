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
import android.os.RemoteException;

import com.android.car.dashcam.recording.IRecordingDeleteResultListener;
import com.android.car.dashcam.recording.IRecordingStateListener;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingRequest;
import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.ISnapshotCallback;
import com.android.car.dashcam.source.SnapshotRequest;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.source.frame.ISensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.utils.ExternalStorageUtils;

import java.util.List;

public class CarDashcamServiceApi1 extends ICarDashcamServiceApi1.Stub {

    private final Context mContext;
    private final IRecorderModule mRecorderModule;
    private final IStreamModule mStreamModule;
    private final ITriggerModule mTriggerModule;

    public CarDashcamServiceApi1(Context context, IRecorderModule recorderModule,
            IStreamModule streamModule,
            ITriggerModule triggerModule) {
        this.mContext = context;
        this.mRecorderModule = recorderModule;
        this.mStreamModule = streamModule;
        this.mTriggerModule = triggerModule;
    }

    @Override
    public boolean isStorageAvailable() {
        return ExternalStorageUtils.canWriteToExternal(mContext);
    }

    @Override
    public void addRecordingStateListener(IRecordingStateListener listener) throws
            RemoteException {
        mRecorderModule.addRecordingStateListener(listener);
    }

    @Override
    public void removeRecordingStateListener(IRecordingStateListener listener)
            throws RemoteException {
        mRecorderModule.removeRecordingStateListener(listener);
    }

    @Override
    public long startRecording(RecordingRequest recordingRequest) throws RemoteException {
        return mRecorderModule.startRecording(recordingRequest);
    }

    @Override
    public long[] startRecordings(List<RecordingRequest> recordingRequest) throws RemoteException {
        return mRecorderModule.startRecordings(recordingRequest);
    }

    @Override
    public Recording stopRecording(long session) throws RemoteException {
        return mRecorderModule.stopRecording(session);
    }

    @Override
    public List<RecordingRequest> getActiveRecordings() throws RemoteException {
        return mRecorderModule.getActiveRecordings();
    }

    @Override
    public List<Recording> getRecordings() throws RemoteException {
        return mRecorderModule.getRecordings();
    }

    @Override
    public void deleteRecording(Recording recording, IRecordingDeleteResultListener listener)
            throws RemoteException {
        mRecorderModule.deleteRecording(recording, listener);
    }

    @Override
    public List<CameraDescription> getSupportedCameraDescriptions() throws RemoteException {
        return mStreamModule.getSupportedCameraDescriptions();
    }

    @Override
    public CameraDescription getCameraDescription(long sensorId) throws RemoteException {
        return mStreamModule.getCameraDescription(sensorId);
    }

    @Override
    public CameraDescription getCameraDescriptionFromName(String sensorName)
            throws RemoteException {
        return mStreamModule.getCameraDescriptionFromName(sensorName);
    }

    @Override
    public long createStreamSession() throws RemoteException {
        return mStreamModule.createSession();
    }

    @Override
    public void previewStartCameraSurface(OutputSurface outputSurface, long cameraType,
            long sessionId) throws RemoteException {
        mStreamModule.previewStartCameraSurface(outputSurface, cameraType, sessionId);
    }

    @Override
    public void previewStopCameraSurface(long cameraType, long sessionId) throws RemoteException {
        mStreamModule.previewStopCameraSurface(cameraType, sessionId);
    }

    @Override
    public void setStreamCallback(long cameraType, long sessionId, ISensorFrameCallback callback)
            throws RemoteException {
        mStreamModule.setStreamCallback(cameraType, sessionId, callback);
    }

    @Override
    public void removeStreamCallback(long cameraType, long sessionId, ISensorFrameCallback callback)
            throws RemoteException {
        mStreamModule.removeStreamCallback(cameraType, sessionId, callback);
    }

    @Override
    public void returnFrameBuffer(long cameraType, SensorFrameDescriptor buffer)
            throws RemoteException {
        mStreamModule.returnFrameBuffer(cameraType, buffer);
    }

    @Override
    public void stopStream(long cameraType, long sessionId) throws RemoteException {
        mStreamModule.stopStream(cameraType, sessionId);
    }

    @Override
    public void startStream(long cameraType, long sessionId) throws RemoteException {
        mStreamModule.startStream(cameraType, sessionId);
    }

    @Override
    public long captureSnapshot(SnapshotRequest request, ISnapshotCallback listener)
            throws RemoteException {
        return mStreamModule.captureSnapshot(request, listener);
    }

    @Override
    public int cancelSnapshotRequest(long snapshotSessionId) throws RemoteException {
        return mStreamModule.cancelSnapshotRequest(snapshotSessionId);
    }

    @Override
    public void setTriggerModuleEnabled(boolean automaticTriggersEnabled) throws RemoteException {
        mTriggerModule.setEnabled(automaticTriggersEnabled);
    }

    @Override
    public boolean isTriggerModuleEnabled() throws RemoteException {
        return mTriggerModule.isEnabled();
    }

    @Override
    public long createTriggerSession() throws RemoteException {
        return mTriggerModule.createSession();
    }

    @Override
    public List<TriggerDesc> getTriggers() throws RemoteException {
        return mTriggerModule.getTriggers();
    }

    @Override
    public void addTrigger(TriggerDesc trigger, long sessionId) throws RemoteException {
        mTriggerModule.addTrigger(trigger, sessionId);
    }

    @Override
    public void removeTrigger(TriggerDesc trigger, long sessionId) throws RemoteException {
        mTriggerModule.removeTrigger(trigger, sessionId);
    }
}
