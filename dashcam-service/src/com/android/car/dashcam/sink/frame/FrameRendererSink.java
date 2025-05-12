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
import com.android.car.dashcam.source.frame.SensorFrameSource;

/**
 * Takes frames from frame source and hands to frame sink to be rendered.
 */
public class FrameRendererSink extends FrameSink {
    public static final String TAG = FrameRendererSink.class.getSimpleName();
    IFrameRenderer mFrameRenderer;
    Surface mSurface;

    public FrameRendererSink(@NonNull Surface surface, SensorFrameSource sensorFrameSource,
            int frameRate) {
        super(sensorFrameSource, frameRate);
        mSurface = surface;

        if (!surface.isValid()) {
            throw new IllegalArgumentException("Surface is null");
        }

        this.mFrameRenderer = new FrameRenderer(sensorFrameSource, surface);
    }

    @Override
    public void start() {
        mFrameRenderer.startRendering();
        if (!mSensorFrameSource.isRunning()) {
            mSensorFrameSource.start();
        }
    }

    @Override
    public void stop() {
        mFrameRenderer.stopRendering();
    }

    @Override
    public void resume() {
        mFrameRenderer.startRendering();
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
        mSensorFrameSource.captureThumbnail(thumbnailCallback);
    }
}
