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
import com.android.car.dashcam.sink.data.TriggerDesc;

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
    private long mGroupId;
    private long mStartTime;
    private long mEndTime;
    private TriggerDesc mTrigger;
    private final List<String> mActiveSegments;
    private transient M3u8PlaylistWriter mPlaylistWriter;
    private final RecordingLength mRecordingLength;
    private transient String mClientId;

    // Metadata fields
    private final int mSensorId;
    private String mM3u8File;
    private String mThumbnailUri;
    private long mRecordingTriggerTimeStamp;
    private final String mResolution;
    private final long mSegmentLengthMs;
    private final String mVideoCodec;
    private final int mVideoBitrate;
    private Location mLocation;

    public Recording(int sensorId, String clientId, @Nullable String thumbnailUri,
            @Nullable String m3u8File, long timeStamp, String resolution, long segmentLengthMs,
            RecordingLength recordingLength, String videoCodec, int videoBitrate,
            @Nullable TriggerDesc triggerDesc, @Nullable Location location, long sessionId,
            long groupId, @Nullable List<String> segments, long endTime) {
        this.mSensorId = sensorId;
        this.mClientId = clientId;
        this.mThumbnailUri = thumbnailUri;
        this.mM3u8File = m3u8File;
        this.mRecordingTriggerTimeStamp = timeStamp;
        this.mVideoBitrate = videoBitrate;
        this.mResolution = resolution;
        this.mSegmentLengthMs = segmentLengthMs;
        this.mRecordingLength = recordingLength;
        this.mVideoCodec = videoCodec;
        this.mTrigger = triggerDesc;
        this.mLocation = location;
        this.mSessionId = sessionId;
        this.mGroupId = groupId;
        this.mStartTime = System.currentTimeMillis();
        this.mActiveSegments = segments == null ? new ArrayList<>() : segments;
        this.mEndTime = endTime;
    }

    private Recording(Parcel in) {
        mSessionId = in.readLong();
        mGroupId = in.readLong();
        mStartTime = in.readLong();
        mEndTime = in.readLong();
        mTrigger = in.readParcelable(TriggerDesc.class.getClassLoader(), TriggerDesc.class);
        mActiveSegments =  new ArrayList<>();
        in.readStringList(mActiveSegments);
        mRecordingLength = in.readParcelable(RecordingLength.class.getClassLoader(),
                RecordingLength.class);
        mSensorId = in.readInt();
        mM3u8File = in.readString();
        mThumbnailUri = in.readString();
        mRecordingTriggerTimeStamp = in.readLong();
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
        dest.writeLong(mStartTime);
        dest.writeLong(mEndTime);
        dest.writeParcelable(mTrigger, flags);
        dest.writeStringList(mActiveSegments);
        dest.writeParcelable(mRecordingLength, flags);
        dest.writeInt(mSensorId);
        dest.writeString(mM3u8File);
        dest.writeString(mThumbnailUri);
        dest.writeLong(mRecordingTriggerTimeStamp);
        dest.writeString(mResolution);
        dest.writeLong(mSegmentLengthMs);
        dest.writeString(mVideoCodec);
        dest.writeInt(mVideoBitrate);
        dest.writeParcelable(mLocation, flags);
    }

    public boolean isActive() {
        return getEndTime() <= 0;
    }

    /** Ends the recording session by setting the end time and cleaning up resources */
    public void endSession() {
        setEndTime(ZonedDateTime.now().toInstant().toEpochMilli());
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

    public long getStartTime() {
        return mStartTime;
    }

    public void setEndTime(long endTime) {
        mEndTime = endTime;
    }

    public long getEndTime() {
        return mEndTime;
    }

    public void setTrigger(TriggerDesc trigger) {
        this.mTrigger = trigger;
    }

    public TriggerDesc getTrigger() {
        return mTrigger;
    }

    public List<String> getActiveSegments() {
        return mActiveSegments;
    }

    /** Adds a file segment to the list of file segments */
    public void addSegment(File segmentFile) throws IOException {
        mActiveSegments.add(segmentFile.toString());
        if (mPlaylistWriter != null) {
            mPlaylistWriter.addSegment(segmentFile, this);
        }
    }

    /** Adds a file segment to the list of file segments */
    public void removeSegment(File segmentFile) throws IOException {
        mActiveSegments.remove(segmentFile.toString());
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

    public void setRecordingTriggerTimeStamp(long recordingTriggerTimeStamp) {
        this.mRecordingTriggerTimeStamp = recordingTriggerTimeStamp;
    }

    public long getRecordingTriggerTimeStamp() {
        return mRecordingTriggerTimeStamp;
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
                + ", mStartTime=" + mStartTime + ", mEndTime=" + mEndTime + ", mTriggers="
                + mTrigger + ", mActiveSegments=" + mActiveSegments + ", mPlaylistWriter="
                + mPlaylistWriter + ", mRecordingLength=" + mRecordingLength + ", mSensorId="
                + mSensorId + ", mM3u8File='" + mM3u8File + '\'' + ", mThumbnail='" + mThumbnailUri
                + '\'' + ", mRecordingTriggerTimeStamp=" + mRecordingTriggerTimeStamp
                + ", mResolution='" + mResolution + '\'' + ", mSegmentLengthMs=" + mSegmentLengthMs
                + ", mVideoCodec='" + mVideoCodec + '\'' + ", mVideoBitrate=" + mVideoBitrate
                + ", mLocation=" + mLocation + '}';
    }
}
