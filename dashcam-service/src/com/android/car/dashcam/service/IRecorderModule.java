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

import androidx.annotation.Nullable;

import com.android.car.dashcam.recording.IRecordingDeleteResultListener;
import com.android.car.dashcam.recording.IRecordingStateListener;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingOrchestrator;
import com.android.car.dashcam.recording.RecordingRequest;

import java.util.List;

public interface IRecorderModule {
    /**
     * Initializes the recorder module.
     *
     * @param context               The application context.
     * @param recordingOrchestrator The recording orchestrator to use.
     */
    void init(Context context, RecordingOrchestrator recordingOrchestrator, String oemAppPackage);

    /**
     * Adds a recording state listener to receive updates about recording state changes.
     *
     * @param listener The listener to add.
     */
    void addRecordingStateListener(IRecordingStateListener listener);

    /**
     * Removes a recording state listener.
     *
     * @param listener The listener to remove.
     */
    void removeRecordingStateListener(IRecordingStateListener listener);

    /**
     * Starts a new recording session.
     *
     * @param recordingRequest The recording request containing the recording parameters.
     * @return The recording session ID, or
     * {@link com.android.car.dashcam.recording.ErrorStatus#INVALID_PARAMETERS} if the request is
     * invalid.
     */
    long startRecording(RecordingRequest recordingRequest);

    /**
     * Starts multiple recording sessions with the same session ID.
     *
     * @param recordingRequests The list of recording requests.
     * @return An array of recording session IDs, or an array containing
     * {@link com.android.car.dashcam.recording.ErrorStatus#INVALID_PARAMETERS} if the request is
     * invalid.
     */
    long[] startRecordings(List<RecordingRequest> recordingRequests);

    /**
     * Stops a recording session.
     *
     * @param sessionId The ID of the session to stop.
     * @return The {@link Recording} object representing the stopped recording, or null if the
     * session ID is invalid.
     */
    Recording stopRecording(long sessionId);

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
     */
    void deleteRecording(Recording recording,
                            @Nullable IRecordingDeleteResultListener listener);
}
