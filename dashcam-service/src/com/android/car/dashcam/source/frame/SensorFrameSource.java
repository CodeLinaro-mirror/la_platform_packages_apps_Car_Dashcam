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
import com.android.car.dashcam.source.ThumbnailCapturer;

import java.util.Objects;
import java.util.concurrent.CopyOnWriteArraySet;

/** Provides frames from a sensor source */
public abstract class SensorFrameSource extends ThumbnailCapturer implements SensorSource {

    public static final int ERROR = -3;
    public static final int RECOVERING = -2;
    public static final int CLOSING = -1;
    public static final int IDLE = 0;
    public static final int OPENING = 1;
    public static final int OPENED = 2;
    public static final int CONFIGURING = 3;
    public static final int CONFIGURED = 4;
    public static final int ACTIVE = 5;

    @IntDef(value = {ERROR, RECOVERING, IDLE, OPENING, OPENED, CONFIGURING, CONFIGURED, ACTIVE,
            CLOSING})
    public @interface ProducerStatus {
    }

    @ProducerStatus
    public int mStatus = IDLE;
    /**
     * Internally Sensor Frame Source uses the sensor Id without the source prefix, source prefix
     * is not needed here, and this saves having to parse for every usage.
     */
    int mCameraId;
    final CopyOnWriteArraySet<ISensorFrameCallback> mSensorFrameCallbacks =
            new CopyOnWriteArraySet<>();

    SensorFrameSource(int sensorId) {
        this.mCameraId = sensorId;
    }

    public int getCameraId() {
        return mCameraId;
    }

    /** Return the status of source */
    public @ProducerStatus int getStatus() {
        return mStatus;
    }

    /** Is source running/ producing frames, or is it in idle or error state */
    public abstract boolean isRunning();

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

    /** Returns the width and height of frames returned by this source */
    public abstract int[] getResolution();

    /** Returns the orientation of the camera sensor */
    public abstract int getOrientation();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        return getCameraId() == ((SensorFrameSource) o).getCameraId();
    }

    @Override
    public int hashCode() {
        return Objects.hash(getClass(), getCameraId());
    }
}
