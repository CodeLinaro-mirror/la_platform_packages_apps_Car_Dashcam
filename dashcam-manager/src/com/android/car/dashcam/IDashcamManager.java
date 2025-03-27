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

package com.android.car.dashcam;

import android.view.Surface;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingDeleteResultListener;
import com.android.car.dashcam.recording.RecordingRequest;
import com.android.car.dashcam.recording.RecordingStateListener;
import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.source.frame.SensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;

/**
 * Interface representing the public APIs of the CarDashcamManager class.
 */
public interface IDashcamManager {

    int ERROR_NONE = 0;
    int ERROR_CONNECTION_ERROR = -1;
    int ERROR_DISCONNECTED = -5;
    int ERROR_INVALID_PARAMETERS = -2;
    int ERROR_REMOTE_ERROR = -3;
    int ERROR_OPERATION_FAILED = -4;

    @Retention(RetentionPolicy.SOURCE)
    @IntDef(value = {
            ERROR_NONE,
            ERROR_CONNECTION_ERROR,
            ERROR_DISCONNECTED,
            ERROR_INVALID_PARAMETERS,
            ERROR_REMOTE_ERROR,
            ERROR_OPERATION_FAILED})
    @interface ServiceError {
    }

    int NOT_CONNECTED = 0;
    int CONNECTING = 1;
    int CONNECTED = 2;
    int READY = 3;
    int ERROR = -1;
    int DISCONNECTED = -2;
    @IntDef({
            NOT_CONNECTED,
            CONNECTING,
            CONNECTED,
            READY,
            ERROR,
            DISCONNECTED
    })
    @Retention(RetentionPolicy.SOURCE)
    @interface ServiceConnectionStatus {}

    /**
     * Represents the state of the connection to the service.
     */
    class ServiceConnectionState {
        private @ServiceConnectionStatus int mServiceStatus = NOT_CONNECTED;
        private int mErrorCode = 0;
        private String mErrorMessage = "";

        public ServiceConnectionState() {}

        public ServiceConnectionState(@ServiceConnectionStatus int serviceConnectionStatus) {
            mServiceStatus = serviceConnectionStatus;
        }

        public void setServiceStatus(@ServiceConnectionStatus int serviceConnectionStatus,
                @Nullable String errorMessage, @ServiceError int errorCode) {
            mServiceStatus = serviceConnectionStatus;
            mErrorMessage = errorMessage;
            mErrorCode = errorCode;
        }

        public @ServiceConnectionStatus int  getServiceStatus() {
            return mServiceStatus;
        }

        public void setErrorCode(int errorCode) {
            mErrorCode = errorCode;
        }

        public int getErrorCode() {
            return mErrorCode;
        }

        public void setErrorMessage(String errorMessage) {
            mErrorMessage = errorMessage;
        }

        public String getErrorMessage() {
            return mErrorMessage;
        }

        public boolean isConnected() {
            return mServiceStatus == CONNECTED;
        }

        public boolean isReady() {
            return mServiceStatus == READY;
        }

        public boolean hasError() {
            return mServiceStatus == ERROR;
        }

        @Override
        public String toString() {
            return "ConnectionState{" +
                    "mServiceStatus=" + mServiceStatus +
                    ", mErrorCode=" + mErrorCode +
                    ", mErrorMessage='" + mErrorMessage + '\'' +
                    '}';
        }
    }
    /**
     * Returns if Dashcam service has available storage, if not, probably need to abort app.
     */
    boolean isStorageAvailable();

    /**
     * Creates a stream ID to be used with future stream API calls.
     * This is mapped to the package and should be kept for the life of an app.
     *
     * @return Unique session Id, or {@link ServiceError} if an error occurs.
     */
    long createStreamSessionId();

    /**
     * Returns a list of supporterd {@link CameraDescription}s.
     *
     * @return List of supported cameras.
     */
    List<CameraDescription> getSupportedCameras();

    /** Returns {@link CameraDescription} for provided sensor ID. */
    CameraDescription getCameraDescription(long sensorId);

    /**
     * Starts stream preview on the supplied {@link OutputSurface}.
     *
     * @param outputSurface The Surface to be rendered on.
     * @param cameraType    The camera type to preview.
     * @param sessionId     The session ID of the app.
     * @return {@link ServiceError}
     */
    int startCameraPreview(OutputSurface outputSurface, long cameraType, long sessionId);

    /**
     * Stops preview started in {@link IDashcamManager#startCameraPreview}.
     *
     * @param cameraType The camera type to stop previewing.
     * @param sessionId  The session ID of the app.
     * @return {@link ServiceError}
     */
    int stopCameraPreview(long cameraType, long sessionId);

    /**
     * Starts stream preview on the supplied surface using a local renderer.
     *
     * @param surface    The Surface to be rendered on.
     * @param cameraType The camera type to preview.
     * @param sessionId  The session ID of the app.
     * @return {@link ServiceError}
     */
    int startCameraPreviewLocalRenderer(Surface surface, long cameraType, long sessionId);

    /**
     * Stops preview started in {@link IDashcamManager#startCameraPreviewLocalRenderer} for the
     * supplied camera.
     *
     * @param cameraType The camera type to stop previewing.
     * @param sessionId  The session ID of the app.
     * @return {@link ServiceError}
     */
    int stopCameraPreviewLocalRenderer(long cameraType, long sessionId);

    /**
     * Adds a {@link SensorFrameCallback} for the indicated camera type.
     * Frames received must be returned in
     * {@link IDashcamManager#returnFrameBuffer(int, SensorFrameDescriptor)}.
     *
     * @param cameraType     The camera to set the callback on.
     * @param sessionId      The session ID.
     * @param streamCallback The {@link SensorFrameCallback} callback to be added.
     * @return {@link ServiceError}
     */
    int setVideoStreamCallback(long cameraType, long sessionId,
            @NonNull SensorFrameCallback streamCallback);

    /**
     * Removes a {@link SensorFrameCallback} for the indicated camera type.
     *
     * @param cameraType     The camera type to remove the callback from.
     * @param sessionId      The session ID.
     * @param streamCallback The {@link SensorFrameCallback} callback to be removed.
     * @return {@link ServiceError}
     */
    int removeVideoStreamCallback(long cameraType, long sessionId,
            @NonNull SensorFrameCallback streamCallback);

    /**
     * Starts a video stream. New frames will be sent to the {@link SensorFrameCallback} set in
     * {@link IDashcamManager#setVideoStreamCallback} for the indicated camera.
     *
     * @param cameraType The camera type to start streaming from.
     * @param sessionId  The session ID.
     * @return {@link ServiceError}
     */
    int startVideoStream(long cameraType, long sessionId);

    /**
     * Stops all video streams.
     *
     * @param sessionId The session ID.
     * @return {@link ServiceError}
     */
    int stopAllVideoStreams(long sessionId);

    /**
     * Stops the video stream for the indicated camera type.
     *
     * @param cameraType The camera type to stop streaming from.
     * @param sessionId  The session ID.
     * @return {@link ServiceError}
     */
    int stopVideoStream(long cameraType, long sessionId);

    /**
     * Returns a frame buffer to the source, which was received from {@link SensorFrameCallback}.
     *
     * @param cameraType                 The camera type the buffer belongs to.
     * @param carDashcamBufferDescriptor The `SensorFrameDescriptor` representing the buffer to be
     *                                   returned.
     * @return {@link ServiceError}
     */
    int returnFrameBuffer(long cameraType, SensorFrameDescriptor carDashcamBufferDescriptor);


    /**
     * Unregisters a previously registered snapshot callback.
     *
     * @param snapshotSessionId SessionId returned in captureSnapshot
     */
    int cancelSnapshotRequest(long snapshotSessionId);

    /**
     * Adds a {@link RecordingStateListener} to receive recording state updates.
     *
     * @param listener The listener to be added.
     */
    int addRecordingStateListener(RecordingStateListener listener);

    /**
     * Removes a {@link RecordingStateListener} set in
     * {@link IDashcamManager#addRecordingStateListener(RecordingStateListener)}.
     *
     * @param listener The listener to be removed.
     */
    int removeRecordingStateListener(RecordingStateListener listener);

    /**
     * Starts a recording based on the provided {@link RecordingRequest}.
     *
     * @param recordingRequest The request containing recording parameters.
     * @return The session ID of the recording, or {@link ServiceError} if an error occurs.
     */
    long startRecordings(RecordingRequest recordingRequest);

    /**
     * Starts multiple recordings based on the provided list of  {@link RecordingRequest} objects.
     *
     * @param recordingRequests The list of recording requests.
     * @return The session ID for the multi-camera recording, or error code if an error occurs.
     */
    long[] startRecordings(List<RecordingRequest> recordingRequests);

    /**
     * Stops the recording with the specified session ID.
     *
     * @param sessionId The session ID of the recording to stop.
     * @return A `Recording` object representing the stopped recording, or null if an error
     * occurs.
     */
    Recording stopRecording(long sessionId);

    /**
     * Returns a list of currently active recordings.
     *
     * @return A list of {@link RecordingRequest} objects representing the active recordings, or
     * null if an error occurs.
     */
    List<RecordingRequest> getActiveRecordings();

    /**
     * Returns a list of all {@link Recording} objects saved to disk.
     *
     * @return A list of {@link Recording} objects representing the recordings, or null if
     * an error occurs.
     */
    List<Recording> getRecordings();

    /**
     * Deletes the specified recording.
     *
     * @param recording Recording to be deleted.
     * @return {@link ServiceError} if error.
     */
    int deleteRecording(Recording recording, RecordingDeleteResultListener listener);

    /**
     * Sets trigger module enabled. When enabled, allows automatically triggered recordings.
     * @param enable boolean value to set trigger module enable state.
     */
    int setTriggerModuleEnabled(boolean enable);

    /**
     * Returns enabled state of Trigger module. When enabled, allows automatically triggered
     * recordings.
     * @return boolean value indicating enable state of trigger module.
     */
    boolean isTriggerModuleEnabled();

    /**
     * Creates sessionID.
     *
     * @return generated sessionID mapped to calling component.
     */
    long createTriggerSessionId();

    /**
     * Returns a list of active triggers.
     *
     * @return A list of {@link TriggerDesc} objects representing the active triggers, or null if an
     * error occurs.
     */
    List<TriggerDesc> getActiveTriggers();

    /**
     * Adds {@link TriggerDesc} trigger. Maps trigger to sessionId.
     *
     * @param triggerDesc trigger to add
     * @param sessionId   sessionID generated in {@link IDashcamManager#createTriggerSessionId()}
     * @return Error status {@link ServiceError}
     */
    int addTrigger(TriggerDesc triggerDesc, long sessionId);

    /**
     * Removes {@link TriggerDesc} trigger added in
     * {@link IDashcamManager#addTrigger(TriggerDesc, long)}
     *
     * @param triggerDesc trigger to remove
     * @param sessionId   sessionID generated in {@link IDashcamManager#createTriggerSessionId()}
     * @return Error status {@link ServiceError}
     */
    int removeTrigger(TriggerDesc triggerDesc, long sessionId);

    class SharableRecording {
        public String videoFilePath;
        public String metadataJsonFilePath;

        public SharableRecording(String videoFilePath, String metadataJsonFilePath) {
            this.videoFilePath = videoFilePath;
            this.metadataJsonFilePath = metadataJsonFilePath;
        }
    }

    /** Callback for {@link IDashcamManager#generateSharableRecordings} */
    interface RecordingsReadyCallback {
        /** Callback when segments have been combined and m3u8 converted to json */
        void onRecordingsReady(List<SharableRecording> sharableRecordings);
    }

    /**
     * Fetches sharable recordings - A recording with the segments combined and a human readable
     * metadata file.
     */
    void generateSharableRecordings(List<Recording> recording,
            RecordingsReadyCallback recordingReadyCallback);
}
