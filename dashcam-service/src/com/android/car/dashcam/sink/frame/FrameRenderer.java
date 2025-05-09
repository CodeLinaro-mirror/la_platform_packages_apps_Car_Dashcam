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

import android.hardware.HardwareBuffer;
import android.util.Log;
import android.view.Surface;

import com.android.car.dashcam.source.ThumbnailCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.source.frame.SensorFrameSource;
import com.android.car.dashcam.utils.FrameUtils;

import java.util.concurrent.locks.ReentrantLock;

/**
 * Renders a frame to a surface using public Android APIs
 */
public class FrameRenderer implements IFrameRenderer {
    private static final String TAG = FrameRenderer.class.getSimpleName();
    private final SensorFrameSource mFrameSource;
    Surface mInputSurface;
    ReentrantLock mLock = new ReentrantLock();
    private boolean mShouldRender;

    public FrameRenderer(SensorFrameSource source, Surface surface) {
        mFrameSource = source;
        mInputSurface = surface;
    }

    @Override
    public void onNewFrameBuffer(SensorFrameDescriptor buffer) {
        mLock.lock();
        try {
        if (buffer.getHardwareBuffer().isClosed()) {
            return;
        }

        if (mShouldRender && mInputSurface.isValid()) {
            renderHardwareBufferToSurface(buffer.getHardwareBuffer(), mInputSurface);
        }
    } finally {
        mLock.unlock();
    }
}

    private void renderHardwareBufferToSurface(HardwareBuffer inputBuffer, Surface surface) {
        if (inputBuffer.getFormat() == HardwareBuffer.RGBA_8888) {
            FrameUtils.bufferToSurface(inputBuffer, surface);
        } else {
            try (HardwareBuffer rgbaBuffer = HardwareBuffer.create(inputBuffer.getWidth(),
                    inputBuffer.getHeight(), HardwareBuffer.RGBA_8888, 1,
                    HardwareBuffer.USAGE_CPU_WRITE_OFTEN)) {
                FrameUtils.convertYUVToRGBA(inputBuffer, inputBuffer.getFormat(), rgbaBuffer);
                FrameUtils.bufferToSurface(rgbaBuffer, surface);
            }
        }
    }

    @Override
    public void stopRendering() {
        Log.v(TAG, "stopRendering");
        mShouldRender = false;
    }

    @Override
    public void resumeRendering() {
        Log.v(TAG, "resumeRendering");
        mShouldRender = true;
    }

    @Override
    public void cleanup() {
        mLock.lock();
        try {

            mShouldRender = false;
            if (mInputSurface.isValid()) {
                mInputSurface.release();
            }
        } finally {
            mLock.unlock();
        }
    }

    @Override
    public boolean isRunning() {
        return mInputSurface.isValid() && mShouldRender;
    }

    @Override
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        mFrameSource.captureThumbnail(thumbnailCallback);
    }
}
