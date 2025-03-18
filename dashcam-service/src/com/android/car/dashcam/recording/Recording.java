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

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Represents a recording session, including both active recording state and persistent metadata.
 */
public final class Recording implements Parcelable {

    private long mSessionId;
    private final long mGroupId;
    /**
     * Start time of first segment in the RecordedSegmentMap, not the first trigger. EventMap
     * will have the timestamps of triggers.
     */
    private long mStartTimestampMs;
    private long mEndTimestampMs;
    private final Map<String, Long> mRecordedSegmentMap;
    private transient M3u8PlaylistWriter mPlaylistWriter;
    private final RecordingLength mRecordingLength;
    private transient String mClientId;
    private final long mSensorId;
    /* This file keeps the current state of the recording object. This is done purposely to
     *  ensure we never lose recording state even in a catastrophic failure. No, it does not make
     *  more sense to have the playlist file logic outside of the data class, no it will be
     *  simpler or a better pattern or have less complexity - leave it alone.
     */
    private String mM3u8File;
    private String mThumbnailUri;
    private final String mResolution;
    private final long mSegmentLengthMs;
    private final String mVideoCodec;
    private final int mVideoBitrate;
    private Location mLocation;
    // Time stamp to event name of triggers for this recording.
    private final Map<Long, String> mEventMap;

    public Recording(long sensorId, String clientId, @Nullable String thumbnailUri,
            @Nullable String m3u8File, long startTimestampMs, String resolution,
            long segmentLengthMs, RecordingLength recordingLength, String videoCodec,
            int videoBitrate, @Nullable Location location, long sessionId, long groupId,
            @Nullable Map<String, Long> segments, @Nullable Map<Long, String> eventMap,
            long endTimestampMs) {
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
        this.mRecordedSegmentMap = segments == null ? new HashMap<>() : segments;
        this.mEventMap = eventMap == null ? new HashMap<>() : eventMap;
        this.mEndTimestampMs = endTimestampMs;

        if (m3u8File != null) {
            mPlaylistWriter = new M3u8PlaylistWriter(new File(mM3u8File));
        }
    }

    private Recording(Parcel in) {
        mSessionId = in.readLong();
        mGroupId = in.readLong();
        mStartTimestampMs = in.readLong();
        mEndTimestampMs = in.readLong();
        Map<String, Long> segmentMap = in.readHashMap(Map.class.getClassLoader(),
                String.class, Long.class);
        this.mRecordedSegmentMap = segmentMap == null ? new HashMap<>() : segmentMap;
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
        Map<Long, String> eventMap = in.readHashMap(Map.class.getClassLoader(),
                Long.class, String.class);
        mEventMap = eventMap == null ? new HashMap<>() : eventMap;
        if (mM3u8File != null) {
            mPlaylistWriter = new M3u8PlaylistWriter(new File(mM3u8File));
        }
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
        dest.writeMap(mRecordedSegmentMap);
        dest.writeParcelable(mRecordingLength, flags);
        dest.writeLong(mSensorId);
        dest.writeString(mM3u8File);
        dest.writeString(mThumbnailUri);
        dest.writeString(mResolution);
        dest.writeLong(mSegmentLengthMs);
        dest.writeString(mVideoCodec);
        dest.writeInt(mVideoBitrate);
        dest.writeParcelable(mLocation, flags);
        dest.writeMap(mEventMap);
    }

    public boolean isActive() {
        // If no end time, we can assume it's active.
        return getEndTimestampMs() <= 0;
    }

    /**
     * Ends the recording session by setting the end time and cleaning up resources, writes the
     * end time to the playlist.
     */
    public void endSession() {
        if (mEndTimestampMs > 0) return; // We already have ended, no need to end again.

        // Take last segment, and add the segment duration to it, we do this because it's
        // possible this is called while last segment is still recording, such as a cancel signal.
        if (mRecordedSegmentMap.isEmpty()) {
             mEndTimestampMs = mStartTimestampMs;
        } else {
            long lastSegmentTimestampMs = Collections.max(mRecordedSegmentMap.values());
            mEndTimestampMs = lastSegmentTimestampMs + mSegmentLengthMs;
        }

        if (mPlaylistWriter != null) {
            try {
                // If end time or duration needs to be overwritten, remove first.
                mPlaylistWriter.setEndTime(mEndTimestampMs);
                mPlaylistWriter.setDuration(mEndTimestampMs - mStartTimestampMs);
            } finally {
                mPlaylistWriter.close();
            }
        }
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

    /** Writes header */
    public void setHeader() {
        if (mPlaylistWriter != null) {
            mPlaylistWriter.addHeader(this);
        }
    }

    public void setStartTimestampMs(long startTimestampMs) {
        mStartTimestampMs = startTimestampMs;
    }

    public long getStartTimestampMs() {
        return mStartTimestampMs;
    }

    public long getEndTimestampMs() {
        return mEndTimestampMs;
    }

    public Map<String, Long> getRecordedSegments() {
        return Collections.unmodifiableMap(mRecordedSegmentMap);
    }

    /**
     * Adds a file segment to the list of file segments, we write immediately so failures don't
     * erase history.
     */
    public void addSegment(File segmentFile, long timestampMs) throws IOException {
        mRecordedSegmentMap.put(segmentFile.toString(), timestampMs);
        if (mPlaylistWriter != null) {
            mPlaylistWriter.addSegment(segmentFile, timestampMs, this);
        }
    }

    /**
     * Adds a file segment to the list of file segments, we write immediately so failures don't
     * erase history
     */
    public void removeSegment(File segmentFile) {
        mRecordedSegmentMap.remove(segmentFile.toString());
        if (mPlaylistWriter != null) {
            mPlaylistWriter.removeSegment(segmentFile, this);
        }
    }

    /**
     * Writes meta data element to playlist. We write immediately so failures don't erase
     * history
     */
    public void addEvent(String eventName, long eventTimestampMs)
            throws IOException {
        mPlaylistWriter.addPlaylistMetaDataElement(eventName, eventTimestampMs);
        mEventMap.put(eventTimestampMs, eventName);
    }

    public Map<Long, String> getEventMap() {
        return Collections.unmodifiableMap(mEventMap);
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

    public long getSensorId() {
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
}
