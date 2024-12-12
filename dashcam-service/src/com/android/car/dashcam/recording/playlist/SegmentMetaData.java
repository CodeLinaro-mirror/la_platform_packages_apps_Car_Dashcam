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

package com.android.car.dashcam.recording.playlist;

import android.location.Location;
import android.os.Parcel;
import android.os.Parcelable;

import java.util.Objects;

/** Meta data for a HLS segment */
public class SegmentMetaData implements Parcelable {

    private String mSegmentFile;
    private long mSegmentTimestamp;
    private final long mDurationMs;
    private final Location mLocation;

    public SegmentMetaData(String segmentFile, long segmentTimestamp, long durationMs,
            Location location) {
        this.mSegmentFile = segmentFile;
        this.mSegmentTimestamp = segmentTimestamp;
        this.mDurationMs = durationMs;
        this.mLocation = location;
    }

    public SegmentMetaData(Parcel in) {
        mSegmentFile = in.readString();
        mSegmentTimestamp = in.readLong();
        mDurationMs = in.readLong();
        mLocation = in.readParcelable(Location.class.getClassLoader(), Location.class);
    }

    public static final Creator<SegmentMetaData> CREATOR = new Creator<>() {
        @Override
        public SegmentMetaData createFromParcel(Parcel in) {
            return new SegmentMetaData(in);
        }

        @Override
        public SegmentMetaData[] newArray(int size) {
            return new SegmentMetaData[size];
        }
    };

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(mSegmentFile);
        dest.writeLong(mSegmentTimestamp);
        dest.writeLong(mDurationMs);
        dest.writeParcelable(mLocation, flags);
    }

    public String getSegmentFile() {
        return mSegmentFile;
    }

    public void setSegmentFile(String segmentFile) {
        this.mSegmentFile = segmentFile;
    }

    public long getSegmentTimestamp() {
        return mSegmentTimestamp;
    }

    public void setSegmentTimestamp(long segmentTimestamp) {
        this.mSegmentTimestamp = segmentTimestamp;
    }

    public long getDurationMs() {
        return mDurationMs;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        SegmentMetaData that = (SegmentMetaData) o;
        return Objects.equals(getSegmentFile(), that.getSegmentFile());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getSegmentFile());
    }
}
