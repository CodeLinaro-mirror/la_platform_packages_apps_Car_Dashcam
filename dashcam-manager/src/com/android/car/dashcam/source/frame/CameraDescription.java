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

package com.android.car.dashcam.source.frame;

import android.os.Parcel;
import android.os.Parcelable;

import java.util.Arrays;
import java.util.Objects;

public class CameraDescription implements Parcelable {
    public static String NO_SENSOR = "null:-1";
    private final String mName;
    private final String mSource;
    private final String mSensorId;
    private final int[] mResolution;
    private final int mOrientation;

    public CameraDescription(String name, String source, String sensorId, int[] resolution,
            int orientation) {
        mName = name;
        mSource = source;
        mSensorId = sensorId;
        mResolution = resolution;
        mOrientation = orientation;
    }

    protected CameraDescription(Parcel in) {
        mName = in.readString();
        mSource = in.readString();
        mSensorId = in.readString();
        mResolution = in.createIntArray();
        mOrientation = in.readInt();
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(mName);
        dest.writeString(mSource);
        dest.writeString(mSensorId);
        dest.writeIntArray(mResolution);
        dest.writeInt(mOrientation);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public static final Creator<CameraDescription> CREATOR = new Creator<>() {
        @Override
        public CameraDescription createFromParcel(Parcel in) {
            return new CameraDescription(in);
        }

        @Override
        public CameraDescription[] newArray(int size) {
            return new CameraDescription[size];
        }
    };

    public String getName() {
        return mName;
    }

    public String getSource() {
        return mSource;
    }

    public String getSensorId() {
        return mSensorId;
    }

    public int[] getResolution() {
        return mResolution;
    }

    public int getOrientation() {
        return mOrientation;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        CameraDescription that = (CameraDescription) o;
        return getSensorId().equals(that.getSensorId())
                && Objects.equals(getName(), that.getName());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getName(), getSensorId());
    }

    @Override
    public String toString() {
        return "CameraDescription{" +
                "mName='" + mName + '\'' +
                ", mSource='" + mSource + '\'' +
                ", mSensorId='" + mSensorId + '\'' +
                ", mResolution=" + Arrays.toString(mResolution) +
                ", mOrientation=" + mOrientation +
                '}';
    }
}
