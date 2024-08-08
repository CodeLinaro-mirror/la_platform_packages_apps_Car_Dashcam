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

package com.android.car.dashcam.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** Definition of a recording trigger. */
public class EventTrigger {

    private String mName;
    private String mDescription;
    private final List<CameraType> mCameraTypes;
    private SensorType mSensorType;
    private SensorValueType mSensorValueType;
    private int mPropertyID;
    private ThresholdType mThresholdType;
    private String mThresholdValue;
    private String mThresholdExtra;
    private int mRecordingLength;
    private int mTriggerCooldown;

    public enum CameraType {
        FRONTVIEW,
        LEFTVIEW,
        RIGHTVIEW,
        REARVIEW,
        SURROUNDVIEW,
        FRONT_PASSENGERSVIEW,
        REAR_PASSENGERSVIEW
    }

    public enum SensorType {
        VHAL,
        COMPOSITE,
        PERCEPTION,
        SENSOR_MANAGER,
        MANUAL
    }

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
        mCameraTypes = new ArrayList<>();
    }

    public EventTrigger(String name, String description, List<CameraType> mCameraTypes,
            SensorType sensorType, SensorValueType sensorValueType, int propertyID,
            ThresholdType thresholdType, String thresholdValue, String thresholdExtra,
            int recordingLength, int triggerCooldown) {
        this.mName = name;
        this.mDescription = description;
        this.mCameraTypes = mCameraTypes;
        this.mSensorType = sensorType;
        this.mSensorValueType = sensorValueType;
        this.mPropertyID = propertyID;
        this.mThresholdType = thresholdType;
        this.mThresholdValue = thresholdValue;
        this.mThresholdExtra = thresholdExtra;
        this.mRecordingLength = recordingLength;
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

    /** Add camera type to list of camera types */
    public void addCameraType(CameraType camera) {
        this.mCameraTypes.add(camera);
    }

    public List<String> getCameraNames() {
        return mCameraTypes.stream().map(Enum::name).collect(Collectors.toList());
    }

    public SensorType getSensorType() {
        return mSensorType;
    }

    public void setSensorType(SensorType sensorType) {
        this.mSensorType = sensorType;
    }

    public SensorValueType getSensorValueType() {
        return mSensorValueType;
    }

    public void setSensorValueType(SensorValueType sensorValueType) {
        this.mSensorValueType = sensorValueType;
    }

    public int getPropertyID() {
        return mPropertyID;
    }

    public void setPropertyID(int propertyID) {
        this.mPropertyID = propertyID;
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

    public int getRecordingLength() {
        return mRecordingLength;
    }

    public void setRecordingLength(int recordingLength) {
        this.mRecordingLength = recordingLength;
    }

    public int getTriggerCooldown() {
        return mTriggerCooldown;
    }

    public void setTriggerCooldown(int triggerCooldown) {
        this.mTriggerCooldown = triggerCooldown;
    }

    @Override
    public String toString() {
        return "EventTrigger{" + "name='" + mName + '\'' + ", cameras=" + Arrays.toString(
                mCameraTypes.toArray()) + ", sensorType=" + mSensorType + ", sensorValueType="
                + mSensorValueType + ", propertyID=" + mPropertyID + ", thresholdType="
                + mThresholdType + ", thresholdValue='" + mThresholdValue + '\''
                + ", thresholdExtra='" + mThresholdExtra + '\'' + ", recordingLength="
                + mRecordingLength + ", triggerCooldown=" + mTriggerCooldown + '}';
    }
}
