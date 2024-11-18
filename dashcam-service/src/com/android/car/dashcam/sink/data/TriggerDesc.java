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

    public static int NO_SENSOR = -1;
    private final String mTriggerName;
    private final String mDescription;
    private final List<String> mRecordingSensorNames;
    private final String mMonitoringSensorType;
    private final String mMonitoringSensorValueType;
    private final int mMonitoringSensorId;
    private final String mThresholdType;
    private final String mThresholdValue;
    private final String mThresholdExtra;
    private final long mRecordingLengthMs;
    private final int mTriggerCooldown;

    public TriggerDesc(EventTrigger configTrigger) {
        this.mRecordingSensorNames = configTrigger.getCameraNames();
        this.mMonitoringSensorType = configTrigger.getSensorType().name();
        this.mMonitoringSensorValueType = configTrigger.getSensorValueType().name();
        this.mThresholdType = configTrigger.getThresholdType().name();
        this.mRecordingLengthMs = configTrigger.getRecordingLengthMs();
        this.mTriggerName = configTrigger.getName();
        this.mDescription = configTrigger.getDescription();
        this.mMonitoringSensorId = configTrigger.getPropertyID();
        this.mThresholdValue = configTrigger.getThresholdValue();
        this.mThresholdExtra = configTrigger.getThresholdExtra();
        this.mTriggerCooldown = configTrigger.getTriggerCooldown();
    }

    public TriggerDesc(String name, String description, List<String> cameraNames,
            EventTrigger.SensorType sensorType,
            EventTrigger.SensorValueType monitoringSensorValueType,
            int monitoringSensorId, EventTrigger.ThresholdType thresholdType, String thresholdValue,
            String thresholdExtra, long recordingLengthMs, int triggerCooldown) {
        this.mTriggerName = name;
        this.mDescription = description;
        this.mRecordingSensorNames = cameraNames;
        this.mMonitoringSensorType = sensorType.name();
        this.mMonitoringSensorValueType = monitoringSensorValueType.name();
        this.mMonitoringSensorId = monitoringSensorId;
        this.mThresholdType = thresholdType.name();
        this.mThresholdValue = thresholdValue;
        this.mThresholdExtra = thresholdExtra;
        this.mRecordingLengthMs = recordingLengthMs;
        this.mTriggerCooldown = triggerCooldown;
    }

    public TriggerDesc(String mName, String description, List<String> cameraNames,
            String mSensorType, String mSensorValueType, int monitoringSensorId,
            String mThresholdType,
            String mThresholdValue, String mThresholdExtra, long mRecordingLength,
            int mTriggerCooldown) {
        this.mTriggerName = mName;
        this.mDescription = description;
        this.mRecordingSensorNames = cameraNames;
        this.mMonitoringSensorType = mSensorType;
        this.mMonitoringSensorValueType = mSensorValueType;
        this.mMonitoringSensorId = monitoringSensorId;
        this.mThresholdType = mThresholdType;
        this.mThresholdValue = mThresholdValue;
        this.mThresholdExtra = mThresholdExtra;
        this.mRecordingLengthMs = mRecordingLength;
        this.mTriggerCooldown = mTriggerCooldown;
    }

    protected TriggerDesc(Parcel in) {
        this.mTriggerName = in.readString();
        this.mDescription = in.readString();
        this.mRecordingSensorNames = new ArrayList<>();
        in.readStringList(this.mRecordingSensorNames);
        this.mMonitoringSensorType = in.readString();
        this.mMonitoringSensorValueType = in.readString();
        this.mMonitoringSensorId = in.readInt();
        this.mThresholdType = in.readString();
        this.mThresholdValue = in.readString();
        this.mThresholdExtra = in.readString();
        this.mRecordingLengthMs = in.readLong();
        this.mTriggerCooldown = in.readInt();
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
        dest.writeStringList(mRecordingSensorNames);
        dest.writeString(mMonitoringSensorType);
        dest.writeString(mMonitoringSensorValueType);
        dest.writeInt(mMonitoringSensorId);
        dest.writeString(mThresholdType);
        dest.writeString(mThresholdValue);
        dest.writeString(mThresholdExtra);
        dest.writeLong(mRecordingLengthMs);
        dest.writeInt(mTriggerCooldown);
    }

    /** Creates a manual trigger - i.e. a trigger that is triggered by user interaction */
    public static TriggerDesc createManualTrigger(List<String> cameraNames) {
        return new TriggerDesc("Manual", "Indefinite manual Recording", cameraNames,
                EventTrigger.SensorType.MANUAL.name(), EventTrigger.SensorValueType.BOOLEAN.name(),
                NO_SENSOR, EventTrigger.ThresholdType.EQUALS.name(), "true", "", 10_000, 10_000);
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

    public List<String> getRecordingSensorNames() {
        return mRecordingSensorNames;
    }

    public String getMonitoringSensorType() {
        return mMonitoringSensorType;
    }

    public String getMonitoringSensorValueType() {
        return mMonitoringSensorValueType;
    }

    public int getMonitoringSensorId() {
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

    public int getTriggerCooldown() {
        return mTriggerCooldown;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TriggerDesc that = (TriggerDesc) o;
        return mMonitoringSensorId == that.mMonitoringSensorId
                && mRecordingLengthMs == that.mRecordingLengthMs
                && mTriggerCooldown == that.mTriggerCooldown && Objects.equals(mTriggerName,
                that.mTriggerName) && Objects.equals(mDescription, that.mDescription)
                && Objects.equals(mRecordingSensorNames, that.mRecordingSensorNames)
                && Objects.equals(mMonitoringSensorType, that.mMonitoringSensorType)
                && Objects.equals(mMonitoringSensorValueType, that.mMonitoringSensorValueType)
                && Objects.equals(mThresholdType, that.mThresholdType) && Objects.equals(
                mThresholdValue, that.mThresholdValue) && Objects.equals(mThresholdExtra,
                that.mThresholdExtra);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mTriggerName, mDescription, mRecordingSensorNames,
                mMonitoringSensorType, mMonitoringSensorValueType, mMonitoringSensorId,
                mThresholdType, mThresholdValue, mThresholdExtra, mRecordingLengthMs,
                mTriggerCooldown);
    }

    @Override
    public String toString() {
        return "TriggerDesc{" + "mTriggerName='" + mTriggerName + '\'' + ", mDescription='"
                + mDescription + '\'' + ", mRecordingSensorName=" + mRecordingSensorNames
                + ", mMonitoringSensorType='" + mMonitoringSensorType + '\''
                + ", mMonitoringSensorValueType='" + mMonitoringSensorValueType + '\''
                + ", mMonitoringSensorId=" + mMonitoringSensorId + ", mThresholdType='"
                + mThresholdType + '\'' + ", mThresholdValue='" + mThresholdValue + '\''
                + ", mThresholdExtra='" + mThresholdExtra + '\'' + ", mRecordingLength="
                + mRecordingLengthMs + ", mTriggerCooldown=" + mTriggerCooldown + '}';
    }
}
