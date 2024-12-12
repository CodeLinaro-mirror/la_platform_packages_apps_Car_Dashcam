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

import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.NonNull;

import java.util.Objects;

public class PlaylistMetaDataElement implements Parcelable {
    String mEventName;
    long mEventTimestampMs;

    public PlaylistMetaDataElement(String eventName, long eventTimestampMs) {
        mEventName = eventName;
        mEventTimestampMs = eventTimestampMs;
    }

    protected PlaylistMetaDataElement(Parcel in) {
        mEventName = in.readString();
        mEventTimestampMs = in.readLong();
    }

    public static final Creator<PlaylistMetaDataElement> CREATOR =
            new Creator<>() {
                @Override
                public PlaylistMetaDataElement createFromParcel(Parcel in) {
                    return new PlaylistMetaDataElement(in);
                }

                @Override
                public PlaylistMetaDataElement[] newArray(int size) {
                    return new PlaylistMetaDataElement[size];
                }
            };

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeString(mEventName);
        dest.writeLong(mEventTimestampMs);
    }

    public String getEventName() {
        return mEventName;
    }

    public void setEventName(String eventName) {
        mEventName = eventName;
    }

    public long getEventTimestampMs() {
        return mEventTimestampMs;
    }

    public void setEventTimestampMs(long eventTimestampMs) {
        mEventTimestampMs = eventTimestampMs;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        PlaylistMetaDataElement that = (PlaylistMetaDataElement) o;
        return getEventTimestampMs() == that.getEventTimestampMs()
                && Objects.equals(getEventName(), that.getEventName());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getEventName(), getEventTimestampMs());
    }
}
