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

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/** Metadata for an HLS playlist */
public class PlaylistMetaData implements Parcelable {

    private final List<SegmentMetaData> mSegments;
    private final String mThumbnailUri;
    private final long mSessionId;
    private final long mGroupId;
    private final long mStartTimeStamp;
    private final Location mLocation;
    /**
     * MetaData elements, a event name and timestamp - used for triggers in a timeline.
     */
    private final List<PlaylistMetaDataElement> mPlaylistMetaDataElements;

    public PlaylistMetaData() {
        this.mSegments = new ArrayList<>();
        this.mThumbnailUri = null;
        this.mSessionId = -1L;
        this.mStartTimeStamp = -1L;
        this.mLocation = null;
        this.mGroupId = -1L;
        this.mPlaylistMetaDataElements = new ArrayList<>();
    }

    public PlaylistMetaData(@NonNull List<SegmentMetaData> segments, String thumbnailUri,
            long startTimeStamp, Location location, long sessionId, long groupId,
            @NonNull List<PlaylistMetaDataElement> playlistMetaDataElements) {
        this.mSegments = new ArrayList<>(segments);
        this.mThumbnailUri = thumbnailUri;
        this.mSessionId = sessionId;
        this.mStartTimeStamp = startTimeStamp;
        this.mLocation = location;
        this.mGroupId = groupId;
        this.mPlaylistMetaDataElements = new ArrayList<>(playlistMetaDataElements);
    }

    public PlaylistMetaData(Parcel in) {
        mThumbnailUri = in.readString();
        mSegments = new ArrayList<>();
        in.readTypedList(mSegments, SegmentMetaData.CREATOR);
        mSessionId = in.readLong();
        mGroupId = in.readLong();
        mStartTimeStamp = in.readLong();
        mLocation = in.readParcelable(Location.class.getClassLoader(), Location.class);
        mPlaylistMetaDataElements = new ArrayList<>();
        mPlaylistMetaDataElements.addAll(
                in.readArrayList(PlaylistMetaDataElement.class.getClassLoader(),
                        PlaylistMetaDataElement.class));
    }

    public static final Creator<PlaylistMetaData> CREATOR = new Creator<>() {
        @Override
        public PlaylistMetaData createFromParcel(Parcel in) {
            return new PlaylistMetaData(in);
        }

        @Override
        public PlaylistMetaData[] newArray(int size) {
            return new PlaylistMetaData[size];
        }
    };

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(mThumbnailUri);
        dest.writeTypedList(mSegments, flags);
        dest.writeLong(mSessionId);
        dest.writeLong(mGroupId);
        dest.writeLong(mStartTimeStamp);
        dest.writeParcelable(mLocation, flags);
        dest.writeList(mPlaylistMetaDataElements);
    }

    @NonNull
    public List<SegmentMetaData> getSegments() {
        return mSegments;
    }

    public String getThumbnailUri() {
        return mThumbnailUri;
    }

    public long getSessionId() {
        return mSessionId;
    }

    public long getGroupId() {
        return mGroupId;
    }

    public long getStartTimeStamp() {
        return mStartTimeStamp;
    }

    public Location getLocation() {
        return mLocation;
    }

    @NonNull
    public List<PlaylistMetaDataElement> getPlaylistMetaDataElements() {
        return mPlaylistMetaDataElements;
    }

    @Override
    public int describeContents() {
        return 0;
    }
}
