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

package com.android.car.dashcam.sink.data;

import android.os.Parcel;
import android.os.Parcelable;

import com.android.car.dashcam.config.EventTrigger;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Describes a Trigger from config */
public class TriggerDesc implements Parcelable {

    private final String mTriggerName;
    private final String mDescription;
    private final List<String> mRecordingSensorIdList;
    private final String mMonitoringSensorValueType;
    private final String mMonitoringSensorId;
    private final String mThresholdType;
    private final String mThresholdValue;
    private final String mThresholdExtra;
    private final long mRecordingLengthMs;
    private final long mTriggerCooldownMs;

    public TriggerDesc(EventTrigger eventTrigger) {
        this.mRecordingSensorIdList = eventTrigger.getCameraIds();
        this.mMonitoringSensorValueType = eventTrigger.getSensorValueType().name();
        this.mThresholdType = eventTrigger.getThresholdType().name();
        this.mRecordingLengthMs = eventTrigger.getRecordingLengthMs();
        this.mTriggerName = eventTrigger.getName();
        this.mDescription = eventTrigger.getDescription();
        this.mMonitoringSensorId = eventTrigger.getSensorPropertyID();
        this.mThresholdValue = eventTrigger.getThresholdValue();
        this.mThresholdExtra = eventTrigger.getThresholdExtra();
        this.mTriggerCooldownMs = eventTrigger.getTriggerCooldown();
    }

    public TriggerDesc(String name, String description, List<String> cameraIds,
            EventTrigger.SensorValueType monitoringSensorValueType,
            String monitoringSensorId, EventTrigger.ThresholdType thresholdType,
            String thresholdValue, String thresholdExtra, long recordingLengthMs,
            int triggerCooldown) {
        this.mTriggerName = name;
        this.mDescription = description;
        this.mRecordingSensorIdList = cameraIds;
        this.mMonitoringSensorValueType = monitoringSensorValueType.name();
        this.mMonitoringSensorId = monitoringSensorId;
        this.mThresholdType = thresholdType.name();
        this.mThresholdValue = thresholdValue;
        this.mThresholdExtra = thresholdExtra;
        this.mRecordingLengthMs = recordingLengthMs;
        this.mTriggerCooldownMs = triggerCooldown;
    }

    public TriggerDesc(String mName, String description, List<String> cameraIds,
            String mSensorValueType, String monitoringSensorId, String mThresholdType,
            String mThresholdValue, String mThresholdExtra, long mRecordingLength,
            int mTriggerCooldown) {
        this.mTriggerName = mName;
        this.mDescription = description;
        this.mRecordingSensorIdList = cameraIds;
        this.mMonitoringSensorValueType = mSensorValueType;
        this.mMonitoringSensorId = monitoringSensorId;
        this.mThresholdType = mThresholdType;
        this.mThresholdValue = mThresholdValue;
        this.mThresholdExtra = mThresholdExtra;
        this.mRecordingLengthMs = mRecordingLength;
        this.mTriggerCooldownMs = mTriggerCooldown;
    }

    protected TriggerDesc(Parcel in) {
        this.mTriggerName = in.readString();
        this.mDescription = in.readString();
        mRecordingSensorIdList = new ArrayList<>();
        in.readStringList(mRecordingSensorIdList);
        this.mMonitoringSensorValueType = in.readString();
        this.mMonitoringSensorId = in.readString();
        this.mThresholdType = in.readString();
        this.mThresholdValue = in.readString();
        this.mThresholdExtra = in.readString();
        this.mRecordingLengthMs = in.readLong();
        this.mTriggerCooldownMs = in.readLong();
    }

    public static final Creator<TriggerDesc> CREATOR = new Creator<>() {
        @Override
        public TriggerDesc createFromParcel(Parcel in) {
            return new TriggerDesc(in);
        }

        @Override
        public TriggerDesc[] newArray(int size) {
            return new TriggerDesc[size];
        }
    };

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(mTriggerName);
        dest.writeString(mDescription);
        dest.writeStringList(mRecordingSensorIdList);
        dest.writeString(mMonitoringSensorValueType);
        dest.writeString(mMonitoringSensorId);
        dest.writeString(mThresholdType);
        dest.writeString(mThresholdValue);
        dest.writeString(mThresholdExtra);
        dest.writeLong(mRecordingLengthMs);
        dest.writeLong(mTriggerCooldownMs);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public String getTriggerName() {
        return mTriggerName;
    }

    public String getDescription() {
        return mDescription;
    }

    public List<String> getRecordingSensorIds() {
        return mRecordingSensorIdList;
    }

    public String getMonitoringSensorValueType() {
        return mMonitoringSensorValueType;
    }

    public String getMonitoringSensorId() {
        return mMonitoringSensorId;
    }

    public String getThresholdType() {
        return mThresholdType;
    }

    public String getThresholdValue() {
        return mThresholdValue;
    }

    public String getThresholdExtra() {
        return mThresholdExtra;
    }

    public long getRecordingLengthMs() {
        return mRecordingLengthMs;
    }

    public long getTriggerCooldown() {
        return mTriggerCooldownMs;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TriggerDesc that = (TriggerDesc) o;
        return mMonitoringSensorId.equals(that.mMonitoringSensorId)
                && mRecordingLengthMs == that.mRecordingLengthMs
                && mTriggerCooldownMs == that.mTriggerCooldownMs
                && Objects.equals(mTriggerName, that.mTriggerName)
                && Objects.equals(mDescription, that.mDescription)
                && Objects.equals(mRecordingSensorIdList, that.mRecordingSensorIdList)
                && Objects.equals(mMonitoringSensorValueType, that.mMonitoringSensorValueType)
                && Objects.equals(mThresholdType, that.mThresholdType)
                && Objects.equals(mThresholdValue, that.mThresholdValue)
                && Objects.equals(mThresholdExtra, that.mThresholdExtra);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mTriggerName, mDescription, mRecordingSensorIdList,
                mMonitoringSensorValueType, mMonitoringSensorId, mThresholdType, mThresholdValue,
                mThresholdExtra, mRecordingLengthMs, mTriggerCooldownMs);
    }
}
