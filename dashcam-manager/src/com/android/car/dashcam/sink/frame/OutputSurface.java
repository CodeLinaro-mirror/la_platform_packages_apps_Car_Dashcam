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

package com.android.car.dashcam.sink.frame;

import android.hardware.DataSpace;
import android.os.Build;
import android.os.Parcel;
import android.os.Parcelable;
import android.view.Surface;
import android.view.SurfaceControl;

import androidx.annotation.NonNull;

import java.util.Objects;
import java.util.UUID;

/** Wrapper for surface */
public class OutputSurface implements Parcelable {

    private Surface mSurface;
    private SurfaceControl mSurfaceControl;
    private final int mWidth;
    private final int mHeight;
    private final String mUuid;

    /**
     * Pass surface using {@link SurfaceControl}. {@link SurfaceControl} is more performant as
     * buffer writes do not need to be marshalled across IPC.
     */
    public OutputSurface(SurfaceControl surfaceControl, int width, int height) {
        mSurfaceControl = surfaceControl;
        mWidth = width;
        mHeight = height;
        mSurface = new Surface(surfaceControl);
        mUuid = UUID.randomUUID().toString();

        // Set the buffer size using a transaction
        try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                transaction.setDataSpace(mSurfaceControl, DataSpace.DATASPACE_SRGB);
            }
            transaction.setBufferSize(mSurfaceControl, width, height);
            transaction.apply();
        }
    }

    /**
     * Surface is less performant compared to {@link SurfaceControl} for IPC buffer writing, each
     * buffer
     * write needs to be marshalled across IPC. Use constructor with {@link SurfaceControl}
     * {@link OutputSurface#OutputSurface(SurfaceControl, int, int)} if performance ios critical.
     */
    public OutputSurface(Surface surface, int width, int height) {
        mWidth = width;
        mHeight = height;
        mSurface = surface;
        mUuid = UUID.randomUUID().toString();
    }

    protected OutputSurface(Parcel in) {
        mSurface = in.readParcelable(Surface.class.getClassLoader());
        mWidth = in.readInt();
        mHeight = in.readInt();
        mUuid = in.readString();
        mSurfaceControl = in.readParcelable(SurfaceControl.class.getClassLoader());
        if (mSurface == null && mSurfaceControl != null) {
            try {
                mSurface = new Surface(mSurfaceControl);
            } catch (Surface.OutOfResourcesException e) {
            }
        }
    }

    public static final Creator<OutputSurface> CREATOR = new Creator<>() {
        @Override
        public OutputSurface createFromParcel(Parcel in) {
            return new OutputSurface(in);
        }

        @Override
        public OutputSurface[] newArray(int size) {
            return new OutputSurface[size];
        }
    };

    public Surface getSurface() {
        return mSurface;
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeParcelable(mSurface, flags);
        dest.writeInt(mWidth);
        dest.writeInt(mHeight);
        dest.writeString(mUuid);
        dest.writeParcelable(mSurfaceControl, flags);
    }

    @Override
    public int describeContents() {
        return mSurface.describeContents();
    }

    /** Cleans up */
    public void cleanup() {
        if (mSurface != null) {
            mSurface.release();
            mSurface = null;
        }
        if (mSurfaceControl != null) {
            mSurfaceControl.release();
            mSurfaceControl = null;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        OutputSurface that = (OutputSurface) o;
        return Objects.equals(mUuid, that.mUuid);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mUuid);
    }
}
