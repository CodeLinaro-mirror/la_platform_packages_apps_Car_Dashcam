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

import com.android.car.dashcam.recording.playlist.M3u8PlaylistWriter;
import com.android.car.dashcam.recording.playlist.PlaylistMetaDataElement;

import java.io.File;
import java.io.IOException;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Represents a recording session, including both active recording state and persistent metadata.
 */
public final class Recording implements Parcelable {

    private long mSessionId;
    private final long mGroupId;
    private final long mStartTimestampMs;
    private long mEndTimestampMs;
    private final List<String> mRecordedSegments;
    private transient M3u8PlaylistWriter mPlaylistWriter;
    private final RecordingLength mRecordingLength;
    private transient String mClientId;
    private final int mSensorId;
    private String mM3u8File;
    private String mThumbnailUri;
    private final String mResolution;
    private final long mSegmentLengthMs;
    private final String mVideoCodec;
    private final int mVideoBitrate;
    private Location mLocation;

    public Recording(int sensorId, String clientId, @Nullable String thumbnailUri,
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
        mSensorId = in.readInt();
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
        dest.writeInt(mSensorId);
        dest.writeString(mM3u8File);
        dest.writeString(mThumbnailUri);
        dest.writeString(mResolution);
        dest.writeLong(mSegmentLengthMs);
        dest.writeString(mVideoCodec);
        dest.writeInt(mVideoBitrate);
        dest.writeParcelable(mLocation, flags);
    }

    public boolean isActive() {
        return getEndTimestampMs() <= 0;
    }

    /** Ends the recording session by setting the end time and cleaning up resources */
    public void endSession() {
        setEndTimestampMs(ZonedDateTime.now().toInstant().toEpochMilli());
        try {
            mPlaylistWriter.setDuration(mRecordedSegments.size() * mSegmentLengthMs);
        } catch (IOException e) {
            //Do nothing.
        }
        mPlaylistWriter.close();
    }

    public void setSessionId(long sessionId) {
        this.mSessionId = sessionId;
    }

    public long getSessionId() {
        return mSessionId;
    }

    public long getGroupId() {
        return mGroupId;
    }

    public long getStartTimestampMs() {
        return mStartTimestampMs;
    }

    public void setEndTimestampMs(long endTimestampMs) {
        mEndTimestampMs = endTimestampMs;
    }

    public long getEndTimestampMs() {
        return mEndTimestampMs;
    }

    public List<String> getRecordedSegments() {
        return mRecordedSegments;
    }

    /** Adds a file segment to the list of file segments */
    public void addSegment(File segmentFile) throws IOException {
        mRecordedSegments.add(segmentFile.toString());
        if (mPlaylistWriter != null) {
            mPlaylistWriter.addSegment(segmentFile, this);
        }
    }

    /** Adds a file segment to the list of file segments */
    public void removeSegment(File segmentFile) {
        mRecordedSegments.remove(segmentFile.toString());
        if (mPlaylistWriter != null) {
            mPlaylistWriter.removeSegment(segmentFile, this);
        }
    }

    public void setPlaylistWriter(M3u8PlaylistWriter m3u8PlaylistWriter) {
        this.mPlaylistWriter = m3u8PlaylistWriter;
    }

    public M3u8PlaylistWriter getPlaylistWriter() {
        return mPlaylistWriter;
    }

    public RecordingLength getRecordingLength() {
        return mRecordingLength;
    }

    public int getSensorId() {
        return mSensorId;
    }

    public void setM3u8File(String filePath) {
        mM3u8File = filePath;
    }
    public String getM3u8File() {
        return mM3u8File;
    }

    public void setThumbnailUri(String thumbnailUri) {
        this.mThumbnailUri = thumbnailUri;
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

    public void setLocation(Location location) {
        this.mLocation = location;
    }

    public Location getLocation() {
        return mLocation;
    }

    public String getClientId() {
        return mClientId;
    }

    public void setClientId(String clientId) {
        this.mClientId = clientId;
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

    @Override
    public String toString() {
        return "Recording{" + "mSessionId=" + mSessionId + ", mGroupId=" + mGroupId
                + ", mStartTime=" + mStartTimestampMs + ", mEndTime=" + mEndTimestampMs
                + ", mRecordedSegments=" + mRecordedSegments + ", mPlaylistWriter="
                + mPlaylistWriter + ", mRecordingLength=" + mRecordingLength + ", mClientId='"
                + mClientId + '\'' + ", mSensorId=" + mSensorId + ", mM3u8File='" + mM3u8File + '\''
                + ", mThumbnailUri='" + mThumbnailUri + '\'' + ", mResolution='" + mResolution
                + '\'' + ", mSegmentLengthMs=" + mSegmentLengthMs + ", mVideoCodec='" + mVideoCodec
                + '\'' + ", mVideoBitrate=" + mVideoBitrate + ", mLocation=" + mLocation + '}';
    }

    /** Writes meta data element to playlist */
    public void addMetaDataElement(PlaylistMetaDataElement playlistMetaDataElement)
            throws IOException {
        mPlaylistWriter.addPlaylistMetaDataElement(playlistMetaDataElement);
    }
}
