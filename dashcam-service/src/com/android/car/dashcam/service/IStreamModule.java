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

import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.ISnapshotCallback;
import com.android.car.dashcam.source.SensorGroup;
import com.android.car.dashcam.source.SnapshotRequest;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.source.frame.ISensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;

import java.util.List;


public interface IStreamModule {

    /**
     * Initializes the stream module.
     *
     * @param context      The Context to check permissions.
     * @param car          Car service
     */
    int init(Context context, Car car);

    /**
     * Returns a list of supported camera descriptions.
     *
     * @return The list of supported camera descriptions.
     */
    List<CameraDescription> getSupportedCameraDescriptions();

    /**
     * Returns the camera description for the given sensor ID.
     *
     * @param sensorId The sensor ID of the camera.
     * @return The camera description.
     */
    CameraDescription getCameraDescription(String sensorId);

    /**
     * Returns the camera description for the given sensor name.
     *
     * @param sensorName The name of the camera sensor.
     * @return The camera description.
     */
    CameraDescription getCameraDescriptionFromName(String sensorName);

    /**
     * Creates a new stream session.
     *
     * @return The session ID.
     */
    long createSession();

    /**
     * Starts previewing the camera stream on the given surface.
     *
     * @param outputSurface The surface to display the preview.
     * @param cameraId      The type of the camera.
     * @param sessionId     The session ID.
     */
    void previewStartCameraSurface(OutputSurface outputSurface, String cameraId, long sessionId);

    /**
     * Stops previewing the camera stream.
     * @param outputSurface The surface to stop display the preview.
     * @param cameraId   The type of the camera.
     * @param sessionId  The session ID.
     */
    void previewStopCameraSurface(OutputSurface outputSurface, String cameraId, long sessionId);

    /**
     * Sets the callback to receive camera frames.
     *
     * @param cameraId   The type of the camera.
     * @param sessionId  The session ID.
     * @param callback   The callback to receive frames.
     */
    void setStreamCallback(String cameraId, long sessionId, ISensorFrameCallback callback);

    /**
     * Removes the callback for receiving camera frames.
     *
     * @param cameraId   The type of the camera.
     * @param sessionId  The session ID.
     * @param callback   The callback to remove.
     */
    void removeStreamCallback(String cameraId, long sessionId, ISensorFrameCallback callback);

    /**
     * Stops the camera stream.
     *
     * @param cameraId   The type of the camera.
     * @param sessionId  The session ID.
     */
    void stopStream(String cameraId, long sessionId);

    /**
     * Starts the camera stream.
     *
     * @param cameraId The type of the camera.
     * @param sessionId  The session ID.
     */
    void startStream(String cameraId, long sessionId);

    /**
     * Registers a callback to receive periodic snapshots from a camera.
     *
     * @param request  The snapshot request.
     * @param listener The callback to receive the snapshots.
     * @return The snapshot session ID.
     */
    long captureSnapshot(SnapshotRequest request, ISnapshotCallback listener);

    /**
     * Cancels a repeating captureSnapshot request.
     *
     * @param snapshotSessionId The session ID returned by {@link #captureSnapshot}.
     * @return The result of the cancellation.
     */
    int cancelSnapshotRequest(long snapshotSessionId);

    /**
     * Returns the list of active sensor groups for this module.
     */
    List<SensorGroup> getSensorGroups();
}
