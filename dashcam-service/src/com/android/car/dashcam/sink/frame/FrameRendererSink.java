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

import android.view.Surface;

import androidx.annotation.NonNull;

import com.android.car.dashcam.source.ThumbnailCallback;
import com.android.car.dashcam.source.frame.SensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.source.frame.SensorFrameSource;

/**
 * Takes frames from frame source and hands to frame sink to be rendered.
 */
public class FrameRendererSink extends FrameSink {
    public static final String TAG = FrameRendererSink.class.getSimpleName();
    IFrameRenderer mFrameRenderer;
    SensorFrameCallback mSensorFrameCallback;
    Surface mSurface;

    public FrameRendererSink(@NonNull Surface surface, SensorFrameSource sensorFrameSource,
            int frameRate) {
        super(sensorFrameSource, frameRate);
        mSurface = surface;
        if (!surface.isValid()) {
            throw new IllegalArgumentException("Surface is null");
        }

        surface.setFrameRate(frameRate,
                Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                Surface.CHANGE_FRAME_RATE_ALWAYS);

        this.mFrameRenderer = new FrameRenderer(sensorFrameSource, surface);

        mSensorFrameCallback = new SensorFrameCallback() {
            @Override
            public void onNewFrame(SensorFrameDescriptor buffer) {
                mFrameRenderer.onNewFrameBuffer(buffer);
            }
        };
    }

    @Override
    public void start() {
        mFrameRenderer.resumeRendering();
        mSensorFrameSource.removeFrameCallback(mSensorFrameCallback);
        mSensorFrameSource.addFrameCallback(mSensorFrameCallback);
        mSensorFrameSource.start();
    }

    @Override
    public void stop() {
        mFrameRenderer.stopRendering();
        mSensorFrameSource.removeFrameCallback(mSensorFrameCallback);
    }

    @Override
    public void resume() {
        mFrameRenderer.resumeRendering();
    }

    @Override
    public boolean isRunning() {
        return mFrameRenderer.isRunning() && mSensorFrameSource.isRunning();
    }

    @Override
    public void cleanup() {
        mFrameRenderer.cleanup();
        mSurface.release();
    }

    @Override
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        mFrameRenderer.captureThumbnail(thumbnailCallback);
    }
}
