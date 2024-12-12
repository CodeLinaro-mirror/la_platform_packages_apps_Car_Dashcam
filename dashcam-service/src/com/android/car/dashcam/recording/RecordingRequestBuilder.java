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

package com.android.car.dashcam.recording;

import android.location.Location;

import androidx.annotation.NonNull;

import com.android.car.dashcam.sink.data.TriggerDesc;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.stream.Collectors;

/** Builder for {@link RecordingRequest} */
public class RecordingRequestBuilder {

    @RecordingSession
    private long mSessionId;
    private List<Long> mSensorIds;
    private Location mLocation = null;
    private TriggerDesc mTrigger;
    private RecordingLength mRecordingLength;
    @NonNull
    private IRecordingRequestResultListener mRecordingRequestResultListener =
            new RecordingRequestResultListener();

    /**
     * Build a recording request. Converts Camera Name {@link
     * com.android.car.dashcam.config.Camera.CameraType} string to camera type int.
     *
     * @param trigger description of the trigger that started this recording.
     */
    public RecordingRequestBuilder(TriggerDesc trigger) {
        this.mTrigger = trigger;
        this.mSensorIds = trigger.getRecordingSensorIds();
        this.mRecordingLength = new RecordingLength(
                trigger.getRecordingLengthMs() > 0 ? RecordingLength.DEFINITE
                        : RecordingLength.INDEFINITE, trigger.getRecordingLengthMs());
    }

    /** Sets the session ID for the recording request */
    public RecordingRequestBuilder setSessionId(long sessionId) {
        this.mSessionId = sessionId;
        return this;
    }

    /**
     * Sets sensors to record.
     * @param sensorIds Ids of sensors to record.
     */
    public RecordingRequestBuilder setSensorIds(List<Long> sensorIds) {
        this.mSensorIds = sensorIds;
        return this;
    }

    /** Sets the list of triggers for the recording request */
    public RecordingRequestBuilder setTrigger(TriggerDesc trigger) {
        this.mTrigger = trigger;
        return this;
    }

    /** Sets the IRecordingRequestResultListener for the recording request */
    public RecordingRequestBuilder setRecordingRequestResultListener(
            @NonNull IRecordingRequestResultListener recordingRequestResultListener) {
        this.mRecordingRequestResultListener = recordingRequestResultListener;
        return this;
    }

    /** Sets the RecordingLength for the recording request */
    public RecordingRequestBuilder setRecordingLength(RecordingLength recordingLength) {
        this.mRecordingLength = recordingLength;
        return this;
    }

    /** Sets location for the request. */
    public RecordingRequestBuilder setLocation(Location location) {
        this.mLocation = location;
        return this;
    }

    /** Build request */
    public List<RecordingRequest> build() {
        long timestampMs = ZonedDateTime.now(ZoneId.systemDefault()).toInstant().toEpochMilli();
        return mSensorIds.stream().map(sensorId -> new RecordingRequest(mSessionId, sensorId,
                timestampMs, mLocation, mRecordingLength, mTrigger,
                mRecordingRequestResultListener)).collect(Collectors.toList());
    }
}
