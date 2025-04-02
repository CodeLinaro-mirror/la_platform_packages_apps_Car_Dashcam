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

import android.car.Car;
import android.content.Context;
import android.hardware.camera2.CameraManager;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteException;
import android.util.Log;

import com.android.car.dashcam.config.Camera;
import com.android.car.dashcam.config.Config;
import com.android.car.dashcam.config.ConfigReader;
import com.android.car.dashcam.sink.frame.FrameRendererSink;
import com.android.car.dashcam.sink.frame.FrameSink;
import com.android.car.dashcam.sink.frame.FrameSnapshotSink;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.ISnapshotCallback;
import com.android.car.dashcam.source.SensorGroup;
import com.android.car.dashcam.source.SensorSource;
import com.android.car.dashcam.source.Snapshot;
import com.android.car.dashcam.source.SnapshotRequest;
import com.android.car.dashcam.source.frame.Camera2SensorFrameGroup;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.source.frame.EVSSensorFrameGroup;
import com.android.car.dashcam.source.frame.ISensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Default implementation of IStreamService.aidl
 */
public class StreamModule extends CarDashcamModuleBase implements IStreamModule {
    public static final String TAG = StreamModule.class.getSimpleName();

    public static final int NO_INIT_ERROR = 0;
    private final Map<Long, Map<OutputSurface, FrameSink>> mSessionOutputSinks =
            new ConcurrentHashMap<>();
    private final Map<Long, Set<FrameSink>> mSessionSnapshotSinks =
            new ConcurrentHashMap<>();
    private Context mContext;
    private List<SensorGroup> mSensorFrameGroups;
    private Handler mHandler;
    private final Map<Long, SnapshotSessionData> mActiveSnapshotSessions =
            new ConcurrentHashMap<>();

    @Override
    public int init(Context context, Car car) {
        this.mContext = context;
        this.mSensorFrameGroups = new ArrayList<>();
        Config config = ConfigReader.readConfig(context);

        if (context.getResources().getBoolean(R.bool.evs_enabled)) {
            mSensorFrameGroups.add(new EVSSensorFrameGroup(car, config));
        }

        if (context.getResources().getBoolean(R.bool.camera2_enabled)) {
            mSensorFrameGroups.add(
                    new Camera2SensorFrameGroup(
                            mContext.getSystemService(CameraManager.class), config));
        }

        HandlerThread handlerThread = new HandlerThread("Snapshot Thread");
        handlerThread.start();
        this.mHandler = new Handler(handlerThread.getLooper());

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

        return NO_INIT_ERROR;
    }

    @Override
    public List<SensorGroup> getSensorGroups() {
        return Collections.unmodifiableList(mSensorFrameGroups);
    }

    @Override
    public long createSession() {
        enforcePermissions(mContext, "android.car.permission.USE_DASHCAM_STREAM");
        return recordSessionId();
    }

    @Override
    public List<CameraDescription> getSupportedCameraDescriptions() {
        List<CameraDescription> cameraDescriptionList = new ArrayList<>();

        // Get all supported camera IDs
        List<String> ids = mSensorFrameGroups.stream()
                .flatMap(group -> Arrays.stream(group.getSupportedIds()))
                .collect(Collectors.toList());

        Config config = ConfigReader.readConfig(mContext);

        for (String sensorId : ids) {
            Optional<Camera> cameraOptional = config.getCameraConfig().getCameras().stream()
                    .filter(cam -> cam.getId().equalsIgnoreCase(sensorId))
                    .findFirst();
            if (cameraOptional.isEmpty()) {
                Log.w(TAG, "Could not find camera config for ID: " + sensorId);
                continue;
            }

            SensorGroup group = getSourceGroup(sensorId, mSensorFrameGroups);
            SensorFrameSource source = (SensorFrameSource) getSource(sensorId, mSensorFrameGroups);

            if (source == null) continue;

            String name = group.getSensorName(sensorId);
            String sourceName = group.getSensorGroupName();
            int[] resolution = source.getResolution();
            int orientation = source.getOrientation();
            CameraDescription cameraDescription = new CameraDescription(name, sourceName, sensorId,
                    resolution, orientation);
            cameraDescriptionList.add(cameraDescription);
        }

        return cameraDescriptionList;
    }

    @Override
    public CameraDescription getCameraDescription(String sensorId) {
        SensorGroup group = getSourceGroup(sensorId, mSensorFrameGroups);
        SensorFrameSource source = (SensorFrameSource) getSource(sensorId, mSensorFrameGroups);

        if (group == null || source == null) return null;

        Config config = ConfigReader.readConfig(mContext);
        Optional<Camera> cameraOptional = config.getCameraConfig().getCameras().stream()
                .filter(cam -> cam.getId().equalsIgnoreCase(sensorId))
                .findFirst();
        if (cameraOptional.isEmpty()) {
            Log.w(TAG, "Could not find camera config for ID: " + sensorId);
            return null;
        }

        String name = group.getSensorName(sensorId);
        String sourceName = group.getSensorGroupName();
        int[] resolution = source.getResolution();
        int orientation = source.getOrientation();
        return new CameraDescription(name, sourceName, sensorId, resolution, orientation);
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
    public void previewStartCameraSurface(OutputSurface outputSurface, String cameraId,
            long sessionId) {

        checkSessionAndPermission(sessionId);

        SensorFrameSource source = (SensorFrameSource) getSource(cameraId, mSensorFrameGroups);

        if (source == null) {
            Log.w(TAG, "previewCameraSurface failed, unsupported camera type: " + cameraId);
            return;
        }

        FrameRendererSink sink = new FrameRendererSink(outputSurface.getSurface(), source);

        Map<OutputSurface, FrameSink> sinksForSession = mSessionOutputSinks.computeIfAbsent(
                sessionId, k -> new HashMap<>());

        if (sinksForSession.containsKey(outputSurface)) {
            sinksForSession.get(outputSurface).cleanup();
        }
        sinksForSession.put(outputSurface, sink);
        sink.start();
    }

    @Override
    public void previewStopCameraSurface(OutputSurface outputSurface, String cameraId,
            long sessionId) {
        checkSessionAndPermission(sessionId);

        SensorFrameSource source = (SensorFrameSource) getSource(cameraId, mSensorFrameGroups);

        Map<OutputSurface, FrameSink> sinksForSession = mSessionOutputSinks.computeIfAbsent(
                sessionId, k -> new HashMap<>());

        FrameSink sinksForOutput = sinksForSession.get(outputSurface);

        if (sinksForOutput != null) {
            sinksForOutput.stop();
            sinksForOutput.cleanup();
        }

        sinksForSession.remove(outputSurface);

        //Only stop if there are no sinks set.
        if (source != null && !source.inSinkAttached()) {
            Log.v(TAG, "stopStream stopping cameraId: " + cameraId);
            source.stop();
        }
    }

    @Override
    public void setStreamCallback(String cameraId, long sessionId, ISensorFrameCallback callback) {
        checkSessionAndPermission(sessionId);

        if (callback == null) {
            Log.e(TAG, "setStreamCallback null callback set!");
            return;
        }

        SensorFrameSource source = (SensorFrameSource) getSource(cameraId, mSensorFrameGroups);

        if (source == null) {
            Log.e(TAG, "previewCameraCallback failed, unsupported camera type: " + cameraId);
            return;
        }

        source.addFrameCallback(callback);

        if (source.inSinkAttached()) {
            Log.v(TAG, "setStreamCallback starting cameraId: " + cameraId);
            source.start();
        }
    }

    @Override
    public void removeStreamCallback(String cameraId, long sessionId,
            ISensorFrameCallback callback) {
        checkSessionAndPermission(sessionId);

        SensorFrameSource source = (SensorFrameSource) getSource(cameraId, mSensorFrameGroups);

        if (source == null) {
            Log.e(TAG, "previewCameraCallback failed, unsupported camera type: " + cameraId);
            return;
        }

        source.removeFrameCallback(callback);

        //Only stop if there are no sinks set.
        if (!source.inSinkAttached()) {
            Log.v(TAG, "removeStreamCallback stopping cameraId: " + cameraId);
            source.stop();
        }
    }

    @Override
    public void startStream(String cameraId, long sessionId) {
        checkSessionAndPermission(sessionId);

        SensorFrameSource source = (SensorFrameSource) getSource(cameraId, mSensorFrameGroups);

        if (source == null) {
            Log.e(TAG, "startStream failed, uninitialized cameraId: " + cameraId);
            return;
        }

        Log.v(TAG, "startStream cameraId: " + cameraId);
        source.start();
    }

    @Override
    public void stopStream(String cameraId, long sessionId) {
        checkSessionAndPermission(sessionId);

        SensorFrameSource source = (SensorFrameSource) getSource(cameraId, mSensorFrameGroups);

        if (source == null) {
            Log.e(TAG, "startStream failed, uninitialized cameraId: " + cameraId);
            return;
        }

        Log.v(TAG, "stopStream cameraId: " + cameraId);
        source.stop();
    }

    /**
     * Helper class to hold snapshot session data
     */
    static class SnapshotSessionData {
        public static final int ONE_SHOT_SESSION_ID = 0;
        public final String cameraId;
        public final long snapshotSessionId;
        public final SnapshotRequest request;
        public final ISnapshotCallback mCallback;
        public final Handler handler;
        public Runnable mSnapshotTask;

        SnapshotSessionData(String cameraId, long snapshotSessionId,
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
     * @param request  Snapshot request.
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

        Set<FrameSink> sinks = mSessionSnapshotSinks.computeIfAbsent(snapshotSessionId,
                k -> new HashSet<>());

        if (!sinks.add(sink)) {
            sink.stop();
            sink.cleanup();
            sink = sinks
                    .stream()
                    .filter(it -> it.getSource().getCameraId() == SensorSource.parseId(
                            request.mCameraId))
                    .findAny()
                    .orElse(null);
        }

        mSessionSnapshotSinks.put(snapshotSessionId, sinks);

        if (request.isRepeating && request.mIntervalMs > 0) {
            SnapshotSessionData sessionData = new SnapshotSessionData(request.mCameraId,
                    snapshotSessionId, request, mHandler, listener);

            mActiveSnapshotSessions.put(snapshotSessionId, sessionData);
            scheduleRepeatingSnapshot(sink, request, sessionData);
            return snapshotSessionId;
        } else {
            captureSingleSnapshot(sink, listener);
            return SnapshotSessionData.ONE_SHOT_SESSION_ID;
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

        Set<FrameSink> sinks = mSessionSnapshotSinks.getOrDefault(sessionData.snapshotSessionId,
                new HashSet<>());
        mSessionSnapshotSinks.remove(sessionData.snapshotSessionId);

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
        mSessionPackageMap.put(session, callingPackage);
        return session;
    }

    private void checkSessionAndPermission(long sessionId) {
        enforcePermissions(mContext, "android.car.permission.USE_DASHCAM_STREAM");
        int callingUid = Binder.getCallingUid();
        String callingPackage = mContext.getPackageManager().getNameForUid(callingUid);
        if (!mSessionPackageMap.containsKey(sessionId) || !mSessionPackageMap.get(sessionId)
                .equals(callingPackage)) {
            throw new SecurityException("Invalid SessionId");
        }
    }
}
