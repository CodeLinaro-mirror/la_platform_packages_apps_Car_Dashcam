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

import static com.android.car.dashcam.service.StreamService.SnapshotSessionData.ONE_SHOT_SESSION_ID;

import android.content.Context;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteException;
import android.util.Log;

import com.android.car.dashcam.sink.frame.FrameRendererSink;
import com.android.car.dashcam.sink.frame.FrameSink;
import com.android.car.dashcam.sink.frame.FrameSnapshotSink;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.ISnapshotCallback;
import com.android.car.dashcam.source.SensorGroup;
import com.android.car.dashcam.source.Snapshot;
import com.android.car.dashcam.source.SnapshotRequest;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.source.frame.ISensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.source.frame.SensorFrameSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Default implementation of IStreamService.aidl
 */
public class StreamService extends IStreamService.Stub implements ICarDashcamServiceBase {
    public static final String TAG = StreamService.class.getSimpleName();

    private final Map<Long, Set<FrameSink>> mSessionSinks = new ConcurrentHashMap<>();
    private final Context mContext;
    private final List<SensorGroup> mSensorFrameGroups;
    private final Handler mHandler;
    private final Map<Long, SnapshotSessionData> mActiveSnapshotSessions =
            new ConcurrentHashMap<>();

    public StreamService(Context context, List<SensorGroup> sensorGroups) {
        this.mContext = context;
        this.mSensorFrameGroups = sensorGroups;
        HandlerThread handlerThread = new HandlerThread("Snapshot Thread");
        handlerThread.start();
        this.mHandler = new Handler(handlerThread.getLooper());
        init();
    }

    /**
     * Not implemented, we have a local instance of this service stub API in CarDashcamService
     * which is a foreground service, so this API will not become unreachable. In the case
     * there is a custom IStreamService Implementation, we need to start the service
     * foregrounded so it does not get collected or shut down by the system. Service is
     * responsible for going foreground.
     */
    @Override
    public void startForeground() throws RemoteException {

    }

    private void init() {
        //This builds all sources by asking each source toCreateOrGet sensor from supported
        // sensor list
        List<CameraDescription> cameras = getSupportedCameraDescriptions();

        // Check every source built.
        for (CameraDescription camera : cameras) {
            SensorFrameSource source =
                    (SensorFrameSource) getSource(camera.getSensorId(), mSensorFrameGroups);

            if (source == null) {
                Log.e(TAG, "init camera source failed, unsupported camera type: "
                        + camera.getName());
            }
        }
    }

    @Override
    public long createSession() {
        enforcePermissions(mContext, "android.car.permission.USE_DASHCAM_STREAM");
        return recordSessionId();
    }

    @Override
    public int getSupportedCameraCount() {
        return mSensorFrameGroups.stream().mapToInt(
                (group) -> Arrays.stream(group.getSupportedIds()).sum()).sum();
    }

    @Override
    public List<CameraDescription> getSupportedCameraDescriptions() {
        List<CameraDescription> cameraDescriptionList = new ArrayList<>();

        int[] ids = mSensorFrameGroups.stream().flatMapToInt(
                group -> Arrays.stream(group.getSupportedIds())).toArray();

        for (int id : ids) {
            SensorGroup group = getSourceGroup(id, mSensorFrameGroups);
            SensorFrameSource source = (SensorFrameSource) getSource(id, mSensorFrameGroups);
            String name = group.getSensorName(id);
            String sourceName = group.getSensorGroupName();
            int[] resolution = source.getResolution();
            CameraDescription cameraDescription = new CameraDescription(name, sourceName, id,
                    resolution);
            cameraDescriptionList.add(cameraDescription);
        }

        return cameraDescriptionList;
    }

    @Override
    public CameraDescription getCameraDescription(int sensorId) {
        SensorGroup group = getSourceGroup(sensorId, mSensorFrameGroups);
        SensorFrameSource source = (SensorFrameSource) getSource(sensorId, mSensorFrameGroups);

        if (group == null || source == null) return null;

        String name = group.getSensorName(sensorId);
        String sourceName = group.getSensorGroupName();
        int[] resolution = source.getResolution();
        return new CameraDescription(name, sourceName, sensorId,
                resolution);
    }

    @Override
    public CameraDescription getCameraDescriptionFromName(String sensorName) {
        List<CameraDescription> allCameras = getSupportedCameraDescriptions();
        for (CameraDescription camera : allCameras) {
            if (sensorName.equals(camera.getName())) {
                return camera;
            }
        }
        return null;
    }

    @Override
    public void previewStartCameraSurface(OutputSurface outputSurface, int cameraType,
            long sessionId) {

        checkSessionAndPermission(sessionId);

        SensorFrameSource source = (SensorFrameSource) getSource(cameraType, mSensorFrameGroups);

        if (source == null) {
            Log.e(TAG, "previewCameraSurface failed, unsupported camera type: " + cameraType);
        }

        boolean isNative = mContext.getResources().getBoolean(R.bool.native_renderer);
        FrameRendererSink player = new FrameRendererSink(outputSurface.getSurface(), source,
                buffer -> returnFrameBuffer(cameraType, buffer), isNative);
        Set<FrameSink> sinks = mSessionSinks.computeIfAbsent(sessionId, k -> new HashSet<>());

        if (!sinks.add(player)) {
            player.cleanup();
        }

        mSessionSinks.put(sessionId, sinks);
        player.start();
    }

    @Override
    public void previewStopCameraSurface(int cameraType, long sessionId) {
        checkSessionAndPermission(sessionId);

        SensorFrameSource source = (SensorFrameSource) getSource(cameraType, mSensorFrameGroups);

        Set<FrameSink> sinks = mSessionSinks.getOrDefault(sessionId, new HashSet<>());

        List<FrameSink> players = sinks.stream().filter(
                it -> it.getSource().getSensorId() == cameraType).collect(Collectors.toList());

        players.forEach(player -> {
            player.stop();
            player.cleanup();
        });

        players.forEach(sinks::remove);

        //Only stop if there are no sinks set.
        if (source != null && !source.inSinkAttached()) {
            Log.v(TAG, "stopStream stopping cameratype: " + cameraType);
            source.stop();
        }
    }

    @Override
    public void setStreamCallback(int cameraType, long sessionId, ISensorFrameCallback callback) {
        checkSessionAndPermission(sessionId);

        if (callback == null) {
            Log.e(TAG, "setStreamCallback null callback set!");
            return;
        }

        SensorFrameSource source = (SensorFrameSource) getSource(cameraType, mSensorFrameGroups);

        if (source == null) {
            Log.e(TAG, "previewCameraCallback failed, unsupported camera type: " + cameraType);
            return;
        }

        source.addFrameCallback(callback);
    }

    @Override
    public void removeStreamCallback(int cameraType, long sessionId,
            ISensorFrameCallback callback) {
        checkSessionAndPermission(sessionId);

        SensorFrameSource source = (SensorFrameSource) getSource(cameraType, mSensorFrameGroups);

        if (source == null) {
            Log.e(TAG, "previewCameraCallback failed, unsupported camera type: " + cameraType);
            return;
        }

        source.removeFrameCallback(callback);

        //Only stop if there are no sinks set.
        if (!source.inSinkAttached()) {
            Log.v(TAG, "stopStream stopping cameratype: " + cameraType);
            source.stop();
        }
    }

    @Override
    public void returnFrameBuffer(int cameraType, SensorFrameDescriptor buffer) {
        SensorFrameSource source = (SensorFrameSource) getSource(cameraType, mSensorFrameGroups);
        source.releaseFrame(buffer);
    }

    @Override
    public void startStream(int cameraType, long sessionId) {
        checkSessionAndPermission(sessionId);

        SensorFrameSource source = (SensorFrameSource) getSource(cameraType, mSensorFrameGroups);

        if (source == null) {
            Log.e(TAG, "startStream failed, uninitialized cameratype: " + cameraType);
            return;
        }

        source.start();
    }

    @Override
    public void stopStream(int cameraType, long sessionId) {
        checkSessionAndPermission(sessionId);

        SensorFrameSource source = (SensorFrameSource) getSource(cameraType, mSensorFrameGroups);

        if (source == null) {
            Log.e(TAG, "stopStream failed, uninitialized cameratype: " + cameraType);
            return;
        }

        Set<FrameSink> sinks = mSessionSinks.get(sessionId);
        List<FrameSink> activeSinks = sinks
                .stream()
                .filter(s -> s.getSource().getSensorId() == cameraType)
                .collect(Collectors.toList());

        activeSinks.forEach(it -> {
            it.stop();
            it.cleanup();
        });

        //Only stop if there are no sinks set.
        if (!source.inSinkAttached()) {
            Log.v(TAG, "stopStream stopping cameratype: " + cameraType);
            source.stop();
        }
    }

    /**
     *  Helper class to hold snapshot session data
     */
    static class SnapshotSessionData {
        public static final int ONE_SHOT_SESSION_ID = 0;
        public final int cameraId;
        public final long snapshotSessionId;
        public final SnapshotRequest request;
        public final ISnapshotCallback mCallback;
        public final Handler handler;
        public Runnable mSnapshotTask;

        SnapshotSessionData(int cameraId, long snapshotSessionId,
                SnapshotRequest request, Handler handler,
                ISnapshotCallback callback) {
            this.cameraId = cameraId;
            this.snapshotSessionId = snapshotSessionId;
            this.request = request;
            this.handler = handler;
            this.mCallback = callback;
        }

        public Runnable getSnapshotTask() {
            return mSnapshotTask;
        }

        public void setSnapshotTask(Runnable snapshotTask) {
            mSnapshotTask = snapshotTask;
        }

        @Override
        public String toString() {
            return "SnapshotSessionData{" + "cameraId=" + cameraId + ", snapshotSessionId="
                    + snapshotSessionId + ", request=" + request + ", mCallback=" + mCallback
                    + ", handler=" + handler + ", mSnapshotTask=" + mSnapshotTask + '}';
        }
    }

    /**
     * Registers a callback to receive periodic snapshots from a camera.
     *
     * @param request Snapshot request.
     * @param listener The callback to receive the snapshots.
     * @return snapshotSessionId
     */
    @Override
    public long captureSnapshot(SnapshotRequest request, ISnapshotCallback listener) {

        CameraDescription camera = getCameraDescription(request.mCameraId);
        if (camera == null) {
            Log.e(TAG, "Invalid cameraId: " + request.mCameraId);
            return -1;
        }

        SensorFrameSource source = (SensorFrameSource) getSource(request.mCameraId,
                mSensorFrameGroups);

        if (source == null) {
            Log.e(TAG, "captureSnapshot failed, unsupported camera type: " + request.mCameraId);
        }

        long snapshotSessionId = generateSessionId();

        FrameSink sink = new FrameSnapshotSink(source);
        sink.start();

        Set<FrameSink> sinks = mSessionSinks.computeIfAbsent(snapshotSessionId,
                k -> new HashSet<>());

        if (!sinks.add(sink)) {
            sink.stop();
            sink.cleanup();
            sink = sinks
                    .stream()
                    .filter(it -> it.getSource().getSensorId() == request.mCameraId)
                    .findAny()
                    .orElse(null);
        }

        mSessionSinks.put(snapshotSessionId, sinks);

        if (request.isRepeating && request.mIntervalMs > 0) {
            SnapshotSessionData sessionData = new SnapshotSessionData(request.mCameraId,
                    snapshotSessionId, request, mHandler, listener);

            mActiveSnapshotSessions.put(snapshotSessionId, sessionData);
            scheduleRepeatingSnapshot(sink, request, sessionData);
            return snapshotSessionId;
        } else {
            captureSingleSnapshot(sink, listener);
            return ONE_SHOT_SESSION_ID;
        }
    }

    /**
     * Cancels a repeating captureSnapshot request.
     *
     * @param snapshotSessionId SessionId returned by captureSnapshot
     */
    @Override
    public int cancelSnapshotRequest(long snapshotSessionId) {
        SnapshotSessionData sessionData = mActiveSnapshotSessions.remove(snapshotSessionId);

        if (sessionData != null) {
            cancelRepeatingSnapshot(sessionData);
        }

        return 0;
    }

    private void captureSingleSnapshot(FrameSink sink, ISnapshotCallback listener) {

        sink.captureThumbnail(bitmap -> {
            Snapshot snapshot = new Snapshot();
            snapshot.setImage(bitmap);
            snapshot.setTimestamp(System.currentTimeMillis());
            snapshot.setLocation(null); // TODO get location

            try {
                listener.onSnapshotReceived(snapshot);
            } catch (RemoteException e) {
                Log.e(TAG, "Error delivering snapshot", e);
            }

            sink.stop();
            sink.cleanup();
        });
    }

    private void scheduleRepeatingSnapshot(FrameSink sink, SnapshotRequest request,
            SnapshotSessionData sessionData) {

        Runnable snapshotTask = () -> sink.captureThumbnail(bitmap -> {
            Snapshot snapshot = new Snapshot();
            snapshot.setImage(bitmap);
            snapshot.setTimestamp(System.currentTimeMillis());
            snapshot.setLocation(null);

            try {
                sessionData.mCallback.onSnapshotReceived(snapshot);
                mHandler.postDelayed(sessionData.getSnapshotTask(), request.mIntervalMs);
            } catch (RemoteException e) {
                Log.e(TAG, "Error delivering snapshot", e);
                cancelSnapshotRequest(sessionData.snapshotSessionId);
            }
        });

        sessionData.setSnapshotTask(snapshotTask);
        mHandler.postDelayed(snapshotTask, request.mIntervalMs);
    }

    private void cancelRepeatingSnapshot(SnapshotSessionData sessionData) {
        if (sessionData.handler != null && sessionData.getSnapshotTask() != null) {
            sessionData.handler.removeCallbacks(sessionData.getSnapshotTask());
        }

        Set<FrameSink> sinks = mSessionSinks.get(sessionData.snapshotSessionId);
        mSessionSinks.remove(sessionData.snapshotSessionId);

        if (sinks == null || sinks.isEmpty()) {
            Log.e(TAG, "No sink found for camera: " + sessionData.cameraId);
            return;
        }

        sinks.forEach(FrameSink::cleanup);
    }

    @Override
    public long recordSessionId() {
        int callingUid = Binder.getCallingUid();
        String callingPackage = mContext.getPackageManager().getNameForUid(callingUid);
        long session = generateSessionId();
        sSessionPackageMap.put(session, callingPackage);
        return session;
    }

    private void checkSessionAndPermission(long sessionId) {
        enforcePermissions(mContext, "android.car.permission.USE_DASHCAM_STREAM");
        int callingUid = Binder.getCallingUid();
        String callingPackage = mContext.getPackageManager().getNameForUid(callingUid);
        if (!sSessionPackageMap.containsKey(sessionId) || !sSessionPackageMap.get(sessionId)
                .equals(callingPackage)) {
            throw new SecurityException("Invalid SessionId");
        }
    }
}
