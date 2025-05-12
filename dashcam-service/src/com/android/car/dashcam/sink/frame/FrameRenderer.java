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

import com.android.car.dashcam.source.frame.SensorFrameSource;

/**
 * Renders a frame to a surface using public Android APIs
 */
public class FrameRenderer implements IFrameRenderer {
    private final SensorFrameSource mFrameSource;
    Surface mInputSurface;
    private boolean mShouldRender;

    public FrameRenderer(SensorFrameSource source, Surface surface) {
        mFrameSource = source;
        mInputSurface = surface;
    }

    @Override
    public void stopRendering() {
        mShouldRender = false;
        mFrameSource.removeSurface(mInputSurface);
    }

    @Override
    public void startRendering() {
        mShouldRender = true;
        mFrameSource.addSurface(mInputSurface);
    }

    @Override
    public void cleanup() {
        stopRendering(); // No other clean up needed, surface should be cleaned up by client.
    }

    @Override
    public boolean isRunning() {
        return mInputSurface.isValid() && mShouldRender;
    }
}
