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

import android.content.Context;
import android.os.Parcel;
import android.os.Parcelable;

import com.android.car.dashcam.manager.R;

import java.util.List;
import java.util.Objects;

/** Describes a Trigger from config */
public class TriggerDesc implements Parcelable {

    public static int NO_SENSOR = -1;
    private final String mTriggerName;
    private final String mDescription;
    private final List<Long> mRecordingSensorIds;
    private final String mMonitoringSensorType;
    private final String mMonitoringSensorValueType;
    private final long mMonitoringSensorId;
    private final String mThresholdType;
    private final String mThresholdValue;
    private final String mThresholdExtra;
    private final long mRecordingLengthMs;
    private final long mTriggerCooldownMs;

    public TriggerDesc(String mName, String description, List<Long> cameraIds,
            String mSensorType, String mSensorValueType, long monitoringSensorId,
            String mThresholdType,
            String mThresholdValue, String mThresholdExtra, long mRecordingLength,
            long mTriggerCooldown) {
        this.mTriggerName = mName;
        this.mDescription = description;
        this.mRecordingSensorIds = cameraIds;
        this.mMonitoringSensorType = mSensorType;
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
        this.mRecordingSensorIds = in.readArrayList(ClassLoader.getSystemClassLoader(), Long.class);
        this.mMonitoringSensorType = in.readString();
        this.mMonitoringSensorValueType = in.readString();
        this.mMonitoringSensorId = in.readLong();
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
        dest.writeList(mRecordingSensorIds);
        dest.writeString(mMonitoringSensorType);
        dest.writeString(mMonitoringSensorValueType);
        dest.writeLong(mMonitoringSensorId);
        dest.writeString(mThresholdType);
        dest.writeString(mThresholdValue);
        dest.writeString(mThresholdExtra);
        dest.writeLong(mRecordingLengthMs);
        dest.writeLong(mTriggerCooldownMs);
    }

    /** Creates a manual trigger - i.e. a trigger that is triggered by user interaction */
    public static TriggerDesc createManualTrigger(Context context, List<Long> cameraIds) {
        return new TriggerDesc(context.getResources().getString(R.string.manual_trigger_name),
                context.getResources().getString(R.string.manual_trigger_desc), cameraIds,
                "MANUAL", "BOOLEAN", NO_SENSOR, "EQUALS", "true", "", 10_000, 10_000);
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

    public List<Long> getRecordingSensorIds() {
        return mRecordingSensorIds;
    }

    public String getMonitoringSensorType() {
        return mMonitoringSensorType;
    }

    public String getMonitoringSensorValueType() {
        return mMonitoringSensorValueType;
    }

    public long getMonitoringSensorId() {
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

    public long getTriggerCooldownMs() {
        return mTriggerCooldownMs;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TriggerDesc that = (TriggerDesc) o;
        return mMonitoringSensorId == that.mMonitoringSensorId
                && mRecordingLengthMs == that.mRecordingLengthMs
                && mTriggerCooldownMs == that.mTriggerCooldownMs && Objects.equals(mTriggerName,
                that.mTriggerName) && Objects.equals(mDescription, that.mDescription)
                && Objects.equals(mRecordingSensorIds, that.mRecordingSensorIds)
                && Objects.equals(mMonitoringSensorType, that.mMonitoringSensorType)
                && Objects.equals(mMonitoringSensorValueType, that.mMonitoringSensorValueType)
                && Objects.equals(mThresholdType, that.mThresholdType) && Objects.equals(
                mThresholdValue, that.mThresholdValue) && Objects.equals(mThresholdExtra,
                that.mThresholdExtra);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mTriggerName, mDescription, mRecordingSensorIds,
                mMonitoringSensorType, mMonitoringSensorValueType, mMonitoringSensorId,
                mThresholdType, mThresholdValue, mThresholdExtra, mRecordingLengthMs,
                mTriggerCooldownMs);
    }
}
