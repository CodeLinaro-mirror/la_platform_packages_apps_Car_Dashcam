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

import android.graphics.Bitmap;
import android.location.Location;
import android.os.Parcel;
import android.os.Parcelable;

/**
 * Represents a snapshot captured from a sensor.
 */
public final class Snapshot implements Parcelable {
    private Bitmap mImage;
    private long mTimestamp;
    private Location mLocation;

    public Snapshot() {}

    // Constructor for creating a Snapshot object
    public Snapshot(Bitmap image, long timestamp, Location location) {
        this.mImage = image;
        this.mTimestamp = timestamp;
        this.mLocation = location;
    }

    private Snapshot(Parcel in) {
        mImage = in.readParcelable(Bitmap.class.getClassLoader());
        mTimestamp = in.readLong();
        mLocation = in.readParcelable(Location.class.getClassLoader());
    }

    public static final Parcelable.Creator<Snapshot> CREATOR = new Parcelable.Creator<>() {
        @Override
        public Snapshot createFromParcel(Parcel in) {
            return new Snapshot(in);
        }

        @Override
        public Snapshot[] newArray(int size) {
            return new Snapshot[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeParcelable(mImage, flags);
        dest.writeLong(mTimestamp);
        dest.writeParcelable(mLocation, flags);
    }

    public Bitmap getImage() {
        return mImage;
    }

    public void setImage(Bitmap image) {
        mImage = image;
    }

    public long getTimestamp() {
        return mTimestamp;
    }

    public void setTimestamp(long timestamp) {
        mTimestamp = timestamp;
    }

    public Location getLocation() {
        return mLocation;
    }

    public void setLocation(Location location) {
        mLocation = location;
    }
}
