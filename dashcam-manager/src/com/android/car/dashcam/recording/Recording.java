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
import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Represents a recording session, including both active recording state and persistent metadata.
 */
public final class Recording implements Parcelable {

    private final long mSessionId;
    private final long mGroupId;
    /** This is the timestamp of where the recording was started, there is a pre roll which will
     * start before this, so use this value to know the trigger of a recording but don't use it to
     * calculate when the first segment of a recording starts, use first segment timestamp */
    private final long mStartTimestampMs;
    private final long mEndTimestampMs;
    private final List<String> mRecordedSegments;
    private final RecordingLength mRecordingLength;
    private transient String mClientId;
    private final long mSensorId;
    private final String mM3u8File;
    private final String mThumbnailUri;
    private final String mResolution;
    private final long mSegmentLengthMs;
    private final String mVideoCodec;
    private final int mVideoBitrate;
    private final Location mLocation;

    public Recording(long sensorId, String clientId, @Nullable String thumbnailUri,
            @Nullable String m3u8File, long startTimestampMs, String resolution,
            long segmentLengthMs, RecordingLength recordingLength, String videoCodec,
            int videoBitrate, @Nullable Location location, long sessionId, long groupId,
            @Nullable List<String> segments, long endTimestampMs) {
        this.mSensorId = sensorId;
        this.mClientId = clientId;
        this.mThumbnailUri = thumbnailUri;
        this.mM3u8File = m3u8File;
        this.mVideoBitrate = videoBitrate;
        this.mResolution = resolution;
        this.mSegmentLengthMs = segmentLengthMs;
        this.mRecordingLength = recordingLength;
        this.mVideoCodec = videoCodec;
        this.mLocation = location;
        this.mSessionId = sessionId;
        this.mGroupId = groupId;
        this.mStartTimestampMs = startTimestampMs;
        this.mRecordedSegments = segments == null ? new ArrayList<>() : segments;
        this.mEndTimestampMs = endTimestampMs;
    }

    private Recording(Parcel in) {
        mSessionId = in.readLong();
        mGroupId = in.readLong();
        mStartTimestampMs = in.readLong();
        mEndTimestampMs = in.readLong();
        mRecordedSegments =  new ArrayList<>();
        in.readStringList(mRecordedSegments);
        mRecordingLength = in.readParcelable(RecordingLength.class.getClassLoader(),
                RecordingLength.class);
        mSensorId = in.readLong();
        mM3u8File = in.readString();
        mThumbnailUri = in.readString();
        mResolution = in.readString();
        mSegmentLengthMs = in.readLong();
        mVideoCodec = in.readString();
        mVideoBitrate = in.readInt();
        mLocation = in.readParcelable(Location.class.getClassLoader(), Location.class);
    }

    public static final Creator<Recording> CREATOR = new Creator<>() {
        @Override
        public Recording createFromParcel(Parcel in) {
            return new Recording(in);
        }

        @Override
        public Recording[] newArray(int size) {
            return new Recording[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeLong(mSessionId);
        dest.writeLong(mGroupId);
        dest.writeLong(mStartTimestampMs);
        dest.writeLong(mEndTimestampMs);
        dest.writeStringList(mRecordedSegments);
        dest.writeParcelable(mRecordingLength, flags);
        dest.writeLong(mSensorId);
        dest.writeString(mM3u8File);
        dest.writeString(mThumbnailUri);
        dest.writeString(mResolution);
        dest.writeLong(mSegmentLengthMs);
        dest.writeString(mVideoCodec);
        dest.writeInt(mVideoBitrate);
        dest.writeParcelable(mLocation, flags);
    }

    public long getSessionId() {
        return mSessionId;
    }

    public long getGroupId() {
        return mGroupId;
    }

    /**
     * Timestamp of first trigger that triggered recording, not inclusive of pre roll. To
     * calculate the start of the recording includisve of pre roll, look at timestamp of first
     * segment in {@link Recording#getRecordedSegments()}
     * @return timestamp in Ms from epoch of first trigger.
     */
    public long getStartTimestampMs() {
        return mStartTimestampMs;
    }

    public long getEndTimestampMs() {
        return mEndTimestampMs;
    }

    public List<String> getRecordedSegments() {
        return mRecordedSegments;
    }

    public RecordingLength getRecordingLength() {
        return mRecordingLength;
    }

    public long getSensorId() {
        return mSensorId;
    }

    public String getM3u8File() {
        return mM3u8File;
    }

    public String getThumbnailUri() {
        return mThumbnailUri;
    }

    public String getResolution() {
        return mResolution;
    }

    public long getSegmentLengthMs() {
        return mSegmentLengthMs;
    }

    public String getVideoCodec() {
        return mVideoCodec;
    }

    public int getVideoBitrate() {
        return mVideoBitrate;
    }

    public Location getLocation() {
        return mLocation;
    }

    public String getClientId() {
        return mClientId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Recording recording = (Recording) o;
        return mSessionId == recording.mSessionId
                && mGroupId == recording.mGroupId
                && mSensorId == recording.mSensorId;
    }

    @Override
    public int hashCode() {
        return Objects.hash(mSessionId, mGroupId, mSensorId);
    }
}
