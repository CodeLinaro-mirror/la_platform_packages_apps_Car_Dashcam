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

import androidx.annotation.IntDef;

import com.android.car.dashcam.source.SensorSource;

import java.util.Objects;

/** Provides frames from a sensor source */
public abstract class SensorFrameSource implements SensorSource {

    public static final int ERROR = -1;
    public static final int IDLE = 0;
    public static final int PLAYING = 1;
    @IntDef(value = {ERROR, IDLE, PLAYING})
    public @interface ProducerStatus {
    }

    @ProducerStatus
    public int mStatus = IDLE;
    long mCameraType;

    SensorFrameSource(long cameraType) {
        this.mCameraType = cameraType;
    }

    public int getSensorId() {
        return (int) mCameraType;
    }

    /** Initiates frame acquisition */
    public abstract void start();

    /** Stops the frame acquisition process */
    public abstract void stop();

    /** Add frame callback */
    public abstract void addFrameCallback(ISensorFrameCallback callback);

    /** Remove frame callback */
    public abstract void removeFrameCallback(ISensorFrameCallback callback);

    /** Checks if we have any sinks set up */
    public abstract boolean inSinkAttached();

    /** Release frame */
    public abstract void releaseFrame(SensorFrameDescriptor frame);

    /** Returns the width and height of frames returned by this source */
    public abstract int[] getResolution();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        return getSensorId() == ((SensorFrameSource) o).getSensorId();
    }

    @Override
    public int hashCode() {
        return Objects.hash(getClass(), getSensorId());
    }
}
