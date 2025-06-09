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

import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.NonNull;

/** Wrapper for recording error */
public class ErrorStatus implements Parcelable {

    public static final int NO_ERROR = 0;
    public static final int INVALID_SENSOR = -1;
    public static final int INVALID_SESSION = -2;
    public static final int INVALID_PARAMETERS = -3;
    public static final long INVALID_SERVICE = -4;
    public static final long RECORDING = -5;
    public static final long INVALID_REQUEST = -6;
    public static final long SENSOR_UNAVAILABLE = -7;

    private int mError = NO_ERROR;

    public ErrorStatus(int error) {
        mError = error;
    }

    protected ErrorStatus(Parcel in) {
        mError = in.readInt();
    }

    public static final Creator<ErrorStatus> CREATOR = new Creator<>() {
        @Override
        public ErrorStatus createFromParcel(Parcel in) {
            return new ErrorStatus(in);
        }

        @Override
        public ErrorStatus[] newArray(int size) {
            return new ErrorStatus[size];
        }
    };

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeInt(mError);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public int getError() {
        return mError;
    }
}
