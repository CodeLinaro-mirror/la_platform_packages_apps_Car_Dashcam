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

import com.android.car.dashcam.recording.IRecordingDeleteResultListener;
import com.android.car.dashcam.recording.IRecordingStateListener;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingRequest;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.ISnapshotCallback;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.source.frame.ISensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.source.SnapshotRequest;

import com.android.car.dashcam.sink.data.TriggerDesc;

interface ICarDashcamServiceApi1 {

    /**
    * Returns if storage is available.
    */
    boolean isStorageAvailable();

    /***************************
     * Recording API
     ***************************/

    /**
     * Adds a recording state listener to receive updates about recording state changes.
     *
     * @param listener The listener to add.
     */
    void addRecordingStateListener(in IRecordingStateListener listener);

    /**
     * Removes a recording state listener.
     *
     * @param listener The listener to remove.
     */
    void removeRecordingStateListener(in IRecordingStateListener listener);

    /**
     * Starts a new recording session.
     *
     * @param recordingRequest The recording request containing the recording parameters.
     * @return The recording session ID. The session ID must be unique across user sessions.
     */
    long startRecording(in RecordingRequest recordingRequest);

    /**
     * Starts multiple recording sessions with the same session ID.
     *
     * @param recordingRequest The list of recording requests.
     * @return An array of recording session IDs. The session ID must be unique across user sessions.
     */
    long[] startRecordings(in List<RecordingRequest> recordingRequest);

    /**
     * Stops a recording session.
     *
     * @param session The ID of the session to stop.
     * @return The {@link Recording} object representing the stopped recording.
     */
    Recording stopRecording(long session);

    /**
     * Gets a list of active recording requests.
     *
     * @return The list of active recording requests.
     */
    List<RecordingRequest> getActiveRecordings();

    /**
     * Gets a list of all recordings.
     *
     * @return The list of all recordings.
     */
    List<Recording> getRecordings();

    /**
     * Deletes a recording.
     *
     * @param recording The recording to delete.
     * @param result listener
     */
    void deleteRecording(in Recording recording, in IRecordingDeleteResultListener listener);

    /***************************
     * Stream API
     ***************************/

    /**
     * Gets a list of supported camera descriptions.
     *
     * @return The list of supported camera descriptions.
     */
    List<CameraDescription> getSupportedCameraDescriptions();

    /**
     * Gets the camera description for the given sensor ID.
     *
     * @param sensorId The sensor ID.
     * @return The camera description.
     */
    CameraDescription getCameraDescription(long sensorId);

    /**
     * Gets the camera description for the given sensor name.
     *
     * @param sensorName The sensor name.
     * @return The camera description.
     */
    CameraDescription getCameraDescriptionFromName(String sensorName);

    /**
     * Creates a new stream session.
     *
     * @return The session ID.
     */
    long createStreamSession();

    /**
     * Starts previewing the camera on the given surface.
     *
     * @param outputSurface The surface to preview on.
     * @param cameraId    The camera Id.
     * @param sessionId     The session ID.
     */
    oneway void previewStartCameraSurface(in OutputSurface outputSurface, long cameraId,
            long sessionId);

    /**
     * Stops previewing the camera on the given surface.
     *
     * @param cameraId The camera Id.
     * @param sessionId  The session ID.
     */
    oneway void previewStopCameraSurface(long cameraId, long sessionId);

    /**
     * Sets the stream callback for the given camera and session.
     *
     * @param cameraId The camera Id.
     * @param sessionId  The session ID.
     * @param callback   The callback to receive sensor frames.
     */
    oneway void setStreamCallback(long cameraId, long sessionId, in ISensorFrameCallback callback);

    /**
     * Removes the stream callback for the given camera and session.
     *
     * @param cameraId   The camera Id.
     * @param sessionId  The session ID.
     * @param callback   The callback to remove.
     */
    oneway void removeStreamCallback(long cameraId, long sessionId,
            in ISensorFrameCallback callback);

    /**
     * Returns a frame buffer to the stream.
     *
     * @param cameraId The camera Id.
     * @param buffer     The frame buffer to return.
     */
    oneway void returnFrameBuffer(long cameraId, in SensorFrameDescriptor buffer);

    /**
     * Stops the stream for the given camera and session.
     *
     * @param cameraId The camera Id.
     * @param sessionId  The session ID.
     */
    oneway void stopStream(long cameraId, long sessionId);

    /**
     * Starts the stream for the given camera and session.
     *
     * @param cameraId The camera Id.
     * @param sessionId  The session ID.
     */
    oneway void startStream(long cameraId, long sessionId);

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


    /***************************
     * Trigger API
     **************************/

     /**
     * Enables or disables trigger module.
     * @param enable boolean value sets state
     */
     void setTriggerModuleEnabled(boolean enable);

     /**
     * Returns boolean value indicating if module is enabled.
     */
     boolean isTriggerModuleEnabled();

    /**
     * Creates a new trigger session.
     *
     * @return The session ID.
     */
    long createTriggerSession();

    /**
     * Gets a list of available triggers.
     *
     * @return The list of available triggers.
     */
    List<TriggerDesc> getTriggers();

    /**
     * Adds a trigger to the given session.
     *
     * @param trigger   The trigger to add.
     * @param sessionId The session ID.
     */
    void addTrigger(in TriggerDesc trigger, long sessionId);

    /**
     * Removes a trigger from the given session.
     *
     * @param trigger   The trigger to remove.
     * @param sessionId The session ID.
     */
    void removeTrigger(in TriggerDesc trigger, long sessionId);
}