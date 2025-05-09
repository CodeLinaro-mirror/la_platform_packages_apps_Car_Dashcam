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

import androidx.annotation.NonNull;

import com.android.car.dashcam.sink.SensorSink;
import com.android.car.dashcam.source.ThumbnailCallback;
import com.android.car.dashcam.source.frame.SensorFrameSource;

import java.util.Objects;

/**
 * Frame sink is an object that can consume frames. Recording and Rendering are the 2 implemented
 * subclasses.
 */
public abstract class FrameSink implements SensorSink {
    public static final int INVALID_FRAME_RATE = -1;
    final SensorFrameSource mSensorFrameSource;
    final int mFrameRate;
    protected FrameSink(@NonNull SensorFrameSource sensorFrameSource, int frameRate) {
        this.mSensorFrameSource = sensorFrameSource;
        this.mFrameRate = frameRate;
    }

    public SensorFrameSource getSource() {
        return mSensorFrameSource;
    }

    /** Check if sink is runninng */
    public abstract boolean isRunning();

    /** Start sink */
    public abstract void start();

    /** Stop sink */
    public abstract void stop();

    /** Resume sink */
    public abstract void resume();

    /** Cleanup sink */
    public abstract void cleanup();

    /** Capture thumbnail from next incoming data packet */
    public abstract void captureThumbnail(ThumbnailCallback thumbnailCallback);

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FrameSink frameSink = (FrameSink) o;
        return mSensorFrameSource.getCameraId() == frameSink.mSensorFrameSource.getCameraId();
    }

    @Override
    public int hashCode() {
        return Objects.hash(getClass(), mSensorFrameSource.getCameraId());
    }
}
