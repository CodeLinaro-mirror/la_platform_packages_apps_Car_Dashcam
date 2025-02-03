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

package com.android.car.dashcam.source.frame;

import android.car.evs.CarEvsBufferDescriptor;
import android.hardware.HardwareBuffer;
import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.NonNull;

import java.util.Objects;

/**
 * Wraps around {@link HardwareBuffer} to embed additional metadata of the buffer
 * from the Extended View System service.
 */
public final class SensorFrameDescriptor implements Parcelable, AutoCloseable {

    private final int mId;

    @NonNull
    private final HardwareBuffer mHardwareBuffer;

    private final long mTimestampMs;

    /**
     * Creates a {@link SensorFrameDescriptor} given an unique identifier and {@link
     * HardwareBuffer}.
     *
     * @param id     A 32-bit integer to uniquely identify associated hardware buffer.
     * @param buffer Hardware buffer that contains the imagery data from EVS service.
     * @param timeStampMs Time stamp of this frame
     */
    public SensorFrameDescriptor(int id, @NonNull final HardwareBuffer buffer, long timeStampMs) {
        Objects.requireNonNull(buffer, "HardwardBuffer cannot be null.");

        mId = id;
        mHardwareBuffer = buffer;
        mTimestampMs = timeStampMs;
    }

    /** Parcelable methods */
    private SensorFrameDescriptor(@NonNull final Parcel in) {
        mId = in.readInt();
        mHardwareBuffer = Objects.requireNonNull(HardwareBuffer.CREATOR.createFromParcel(in));
        mTimestampMs = in.readLong();
    }

    @NonNull
    public static final Parcelable.Creator<SensorFrameDescriptor> CREATOR = new Creator<>() {
        @NonNull
        @Override
        public SensorFrameDescriptor createFromParcel(final Parcel in) {
            return new SensorFrameDescriptor(in);
        }

        @NonNull
        @Override
        public SensorFrameDescriptor[] newArray(final int size) {
            return new SensorFrameDescriptor[size];
        }
    };

    /** @hide */
    public static SensorFrameDescriptor fromEvsBuffDesc(
            CarEvsBufferDescriptor carEvsBufferDescriptor) {
        return new SensorFrameDescriptor(carEvsBufferDescriptor.getId(),
                carEvsBufferDescriptor.getHardwareBuffer(), System.currentTimeMillis());
    }

    /** @hide */
    public static CarEvsBufferDescriptor toEvsBuffDesc(SensorFrameDescriptor buffer) {
        return new CarEvsBufferDescriptor(buffer.mId, buffer.mHardwareBuffer);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(@NonNull final Parcel dest, final int flags) {
        dest.writeInt(mId);
        mHardwareBuffer.writeToParcel(dest, flags);
        dest.writeLong(mTimestampMs);
    }

    @Override
    public String toString() {
        return "CarEvsBufferDescriptor: id = " + mId + ", buffer = " + mHardwareBuffer;
    }

    @Override
    public void close() {
        if (!mHardwareBuffer.isClosed()) {
            mHardwareBuffer.close();
        }
    }

    /**
     * Returns an unique identifier of the hardware buffer described by this object.
     *
     * @return A 32-bit signed integer unique buffer identifier.
     */
    public int getId() {
        return mId;
    }

    /**
     * Returns a reference to {@link HardwareBuffer} registered to this descriptor.
     *
     * @return the registered {@link HardwareBuffer}.
     */
    @NonNull
    public HardwareBuffer getHardwareBuffer() {
        return mHardwareBuffer;
    }

    public long getTimestampMs() {
        return mTimestampMs;
    }

    /** @hide */
    public CarEvsBufferDescriptor toEvsBuffDesc() {
        return new CarEvsBufferDescriptor(this.mId, this.mHardwareBuffer);
    }
}
