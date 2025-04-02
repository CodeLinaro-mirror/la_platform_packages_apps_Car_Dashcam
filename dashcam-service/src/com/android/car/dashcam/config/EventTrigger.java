/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.car.dashcam.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Definition of a recording trigger. */
public class EventTrigger {

    private String mName;
    private String mDescription;
    private final List<String> mCameraIds;
    private SensorValueType mSensorValueType;
    private String mSensorPropertyID;
    private ThresholdType mThresholdType;
    private String mThresholdValue;
    private String mThresholdExtra;
    private long mRecordingLengthMs;
    private long mTriggerCooldown;

    public enum SensorValueType {
        INT,
        INT_ARRAY,
        FLOAT,
        FLOAT_ARRAY,
        BOOLEAN,
        STRING
    }

    public enum ThresholdType {
        AVERAGE,
        BOOLEAN,
        EQUALS,
        LEAP,
        LEAP_AVERAGE,
        LEAP_OVER,
        PEAK,
        PEAK_HOLD
    }

    public EventTrigger() {
        mCameraIds = new ArrayList<>();
    }

    public EventTrigger(String name, String description, List<String> cameraIds,
                        SensorValueType sensorValueType, String sensorPropertyID,
                        ThresholdType thresholdType, String thresholdValue, String thresholdExtra,
                        int recordingLengthMs, int triggerCooldown) {
        this.mName = name;
        this.mDescription = description;
        this.mCameraIds = cameraIds;
        this.mSensorValueType = sensorValueType;
        this.mSensorPropertyID = sensorPropertyID;
        this.mThresholdType = thresholdType;
        this.mThresholdValue = thresholdValue;
        this.mThresholdExtra = thresholdExtra;
        this.mRecordingLengthMs = recordingLengthMs;
        this.mTriggerCooldown = triggerCooldown;
    }

    public String getName() {
        return mName;
    }

    public void setName(String name) {
        this.mName = name;
    }

    public String getDescription() {
        return mDescription;
    }

    public void setDescription(String description) {
        this.mDescription = description;
    }

    /** Add camera ID to list of camera IDs */
    public void addCameraId(String camera) {
        this.mCameraIds.add(camera);
    }

    public List<String> getCameraIds() {
        return new ArrayList<>(mCameraIds);
    }

    public SensorValueType getSensorValueType() {
        return mSensorValueType;
    }

    public void setSensorValueType(SensorValueType sensorValueType) {
        this.mSensorValueType = sensorValueType;
    }

    public String getSensorPropertyID() {
        return mSensorPropertyID;
    }

    public void setSensorPropertyID(String sensorPropertyID) {
        this.mSensorPropertyID = sensorPropertyID;
    }

    public ThresholdType getThresholdType() {
        return mThresholdType;
    }

    public void setThresholdType(ThresholdType thresholdType) {
        this.mThresholdType = thresholdType;
    }

    public String getThresholdValue() {
        return mThresholdValue;
    }

    public void setThresholdValue(String thresholdValue) {
        this.mThresholdValue = thresholdValue;
    }

    public String getThresholdExtra() {
        return mThresholdExtra;
    }

    public void setThresholdExtra(String thresholdExtra) {
        this.mThresholdExtra = thresholdExtra;
    }

    public long getRecordingLengthMs() {
        return mRecordingLengthMs;
    }

    public void setRecordingLengthMs(long recordingLengthMs) {
        this.mRecordingLengthMs = recordingLengthMs;
    }

    public long getTriggerCooldown() {
        return mTriggerCooldown;
    }

    public void setTriggerCooldown(int triggerCooldown) {
        this.mTriggerCooldown = triggerCooldown;
    }

    @Override
    public String toString() {
        return "EventTrigger{" + "name='" + mName + '\'' + ", cameras=" + Arrays.toString(
                mCameraIds.toArray()) + ", sensorPropertyID='" + mSensorPropertyID + '\''
                + ", sensorValueType=" + mSensorValueType + ", thresholdType="
                + mThresholdType + ", thresholdValue='" + mThresholdValue + '\''
                + ", thresholdExtra='" + mThresholdExtra + '\'' + ", recordingLength="
                + mRecordingLengthMs + ", triggerCooldown=" + mTriggerCooldown + '}';
    }
}