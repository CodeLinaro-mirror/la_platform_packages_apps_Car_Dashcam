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

import com.android.car.dashcam.sink.frame.OutputSurface;

import com.android.car.dashcam.source.ISnapshotCallback;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.source.frame.ISensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.source.SnapshotRequest;


interface IStreamService {

    void startForeground();

    //Camera info
    int getSupportedCameraCount();
    List<CameraDescription> getSupportedCameraDescriptions();
    CameraDescription getCameraDescription(int sensorId);
    CameraDescription getCameraDescriptionFromName(String sensorName);

    //Session
    long createSession();

    oneway void previewStartCameraSurface(in OutputSurface outputSurface, int cameraType,
        long sessionId);
    oneway void previewStopCameraSurface(int cameraType, long sessionId);

    oneway void setStreamCallback(int cameraType, long sessionId, in ISensorFrameCallback callback);
    oneway void removeStreamCallback(int cameraType, long sessionId,
        in ISensorFrameCallback callback);
    oneway void returnFrameBuffer(int cameraType, in SensorFrameDescriptor buffer);

    oneway void stopStream(int cameraType, long sessionId);
    oneway void startStream(int cameraType, long sessionId);

    /**
     * Registers a callback to receive periodic snapshots from a camera.
     *
     * @param request Snapshot request.
     * @param listener The callback to receive the snapshots.
     * @return snapshotSessionId
     */
    long captureSnapshot(in SnapshotRequest request, ISnapshotCallback listener);

    /**
     * Cancels a repeating captureSnapshot request.
     *
     * @param snapshotSessionId SessionId returned by captureSnapshot
     */
    int cancelSnapshotRequest(long snapshotSessionId);
}