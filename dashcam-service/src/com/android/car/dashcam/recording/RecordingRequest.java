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
import android.os.IBinder;
import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.car.dashcam.sink.data.TriggerDesc;

/** Request to record a sensor */
public final class RecordingRequest implements Parcelable {

    private final String mSensorId;
    @RecordingSession
    private long mSessionId;
    private final long mTimeStamp;
    private final TriggerDesc mTrigger;
    private final RecordingLength mRecordingLength;
    @NonNull
    private IRecordingRequestResultListener mRecordingRequestResultListener;
    private final Location mLocation;

    /** Use {@link RecordingRequestBuilder} */
    RecordingRequest(long sessionId, String sensorId, long timestamp, @Nullable Location location,
            @NonNull RecordingLength mRecordingLength, @NonNull TriggerDesc trigger,
            @NonNull IRecordingRequestResultListener recordingRequestResultListener) {
        this.mSessionId = sessionId;
        this.mSensorId = sensorId;
        this.mTimeStamp = timestamp;
        this.mLocation = location;
        this.mRecordingLength = mRecordingLength;
        this.mTrigger = trigger;
        mRecordingRequestResultListener = recordingRequestResultListener;
    }

    private RecordingRequest(Parcel in) {
        mSessionId = in.readLong();
        mSensorId = in.readString();
        mTimeStamp = in.readLong();
        mLocation = in.readParcelable(Location.class.getClassLoader(), Location.class);
        mTrigger = in.readParcelable(TriggerDesc.class.getClassLoader(), TriggerDesc.class);
        mRecordingLength = in.readTypedObject(RecordingLength.CREATOR);
        IBinder binder = in.readStrongBinder();
        mRecordingRequestResultListener = IRecordingRequestResultListener.Stub.asInterface(binder);
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeLong(mSessionId);
        dest.writeString(mSensorId);
        dest.writeLong(mTimeStamp);
        dest.writeParcelable(mLocation, flags);
        dest.writeParcelable(mTrigger, flags);
        dest.writeTypedObject(mRecordingLength, flags);
        dest.writeStrongBinder(mRecordingRequestResultListener.asBinder());
    }

    public static final Parcelable.Creator<RecordingRequest> CREATOR = new Parcelable.Creator<>() {
        @Override
        public RecordingRequest createFromParcel(Parcel in) {
            return new RecordingRequest(in);
        }

        @Override
        public RecordingRequest[] newArray(int size) {
            return new RecordingRequest[size];
        }
    };

    public long getSessionId() {
        return mSessionId;
    }

    public void setSessionId(long sessionId) {
        mSessionId = sessionId;
    }

    public String getSensorId() {
        return mSensorId;
    }

    public long getTimeStamp() {
        return mTimeStamp;
    }

    public Location getLocation() {
        return mLocation;
    }

    public RecordingLength getRecordingLength() {
        return mRecordingLength;
    }

    public TriggerDesc getTrigger() {
        return mTrigger;
    }

    @NonNull
    public IRecordingRequestResultListener getRecordingRequestResultListener() {
        return mRecordingRequestResultListener;
    }

    public void setRecordingRequestResultListener(
            @NonNull IRecordingRequestResultListener mRecordingRequestResultListener) {
        this.mRecordingRequestResultListener = mRecordingRequestResultListener;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public String toString() {
        return "RecordingRequest{" +
                "mSensorId='" + mSensorId + '\'' +
                ", mSessionId=" + mSessionId +
                ", mTimeStamp=" + mTimeStamp +
                ", mTrigger=" + mTrigger +
                ", mRecordingLength=" + mRecordingLength +
                ", mRecordingRequestResultListener=" + mRecordingRequestResultListener +
                ", mLocation=" + mLocation +
                '}';
    }
}
