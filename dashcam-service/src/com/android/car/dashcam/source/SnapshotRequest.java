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

package com.android.car.dashcam.source;

import android.os.Parcel;
import android.os.Parcelable;

public class SnapshotRequest implements Parcelable {
    public String mCameraId;
    /**
     * The interval in milliseconds between snapshots (0 for single shot).
     */
    public long mIntervalMs;
    /**
     * True for repeating snapshots, false for a single shot.
     */
    public boolean isRepeating;

    public SnapshotRequest(String cameraId, long intervalMs, boolean isRepeating) {
        mCameraId = cameraId;
        mIntervalMs = intervalMs;
        this.isRepeating = isRepeating;
    }

    public SnapshotRequest(Parcel in) {
        mCameraId = in.readString();
        mIntervalMs = in.readLong();
        isRepeating = in.readBoolean();
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(mCameraId);
        dest.writeLong(mIntervalMs);
        dest.writeBoolean(isRepeating);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public static final Creator<SnapshotRequest> CREATOR = new Creator<SnapshotRequest>() {
        @Override
        public SnapshotRequest createFromParcel(Parcel in) {
            return new SnapshotRequest(in);
        }

        @Override
        public SnapshotRequest[] newArray(int size) {
            return new SnapshotRequest[size];
        }
    };
}
