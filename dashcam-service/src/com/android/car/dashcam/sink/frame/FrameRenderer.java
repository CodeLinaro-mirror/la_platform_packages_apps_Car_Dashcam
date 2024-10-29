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

import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.util.Log;
import android.view.Surface;

import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.utils.FrameUtils;

import java.nio.ByteBuffer;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Renders a frame to a surface using public Android APIs
 */
public class FrameRenderer implements IFrameRenderer {
    private static final String TAG = FrameRenderer.class.getSimpleName();
    Surface mInputSurface;
    ReentrantLock mLock = new ReentrantLock();
    private ThumbnailCallback mThumbnailCallback;
    private boolean mShouldCaptureThumbnail = false;
    private boolean mShouldRender;

    public FrameRenderer(Surface surface) {
        mInputSurface = surface;
    }

    @Override
    public void onNewFrameBuffer(SensorFrameDescriptor buffer) {
        mLock.lock();

        if (buffer.getHardwareBuffer().isClosed()) {
            return;
        }

        if (mShouldRender && mInputSurface.isValid()) {
            renderHardwareBufferToSurface(buffer.getHardwareBuffer(), mInputSurface);
        }

        if (mShouldCaptureThumbnail) {
            HardwareBuffer copiedHwBuffer = FrameUtils.createHardwareBufferFromHardwareBufferBuffer(
                    buffer.getHardwareBuffer());
            captureThumbnailFromBuffer(copiedHwBuffer);
            mShouldCaptureThumbnail = false;
        }

        mLock.unlock();
    }

    private void renderHardwareBufferToSurface(HardwareBuffer hardwareBuffer, Surface surface) {
        FrameUtils.bufferToSurface(hardwareBuffer, surface);
    }

    private void captureThumbnailFromBuffer(HardwareBuffer hardwareBuffer) {
        try (hardwareBuffer) {
            ByteBuffer byteBuffer = FrameUtils.createByteBufferFromHardwareBuffer(hardwareBuffer);
            Bitmap bitmap = Bitmap.createBitmap(hardwareBuffer.getWidth(),
                    hardwareBuffer.getHeight(), Bitmap.Config.ARGB_8888);
            bitmap.copyPixelsFromBuffer(byteBuffer);
            if (mThumbnailCallback != null) {
                mThumbnailCallback.onThumbnailCaptured(bitmap);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error creating thumbnail: " + e.getMessage());
            if (mThumbnailCallback != null) {
                mThumbnailCallback.onThumbnailCaptured(null);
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

        mShouldRender = false;
        if (mInputSurface.isValid()) {
            mInputSurface.release();
        }

        mLock.unlock();
    }

    @Override
    public boolean isRunning() {
        return mInputSurface.isValid() && mShouldRender;
    }

    @Override
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        this.mThumbnailCallback = thumbnailCallback;
        this.mShouldCaptureThumbnail = true;
    }
}
