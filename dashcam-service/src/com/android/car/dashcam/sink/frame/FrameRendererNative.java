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
import java.util.UUID;

/** Frame Renderer that uses native NDK APIs */
public class FrameRendererNative implements IFrameRenderer {

    public static final String TAG = FrameRendererNative.class.getSimpleName();

    static {
        System.loadLibrary("dashcam");
    }

    native void setupSurfaceNative(Surface surface, long sessionId);

    native void onNewFrameBufferNative(HardwareBuffer frame, long sessionId);

    native void stopRenderingNative(long sessionId);

    native void resumeRenderingNative(long sessionId);

    native void cleanupSurfaceNative(long sessionId);

    private final long mSessionId;
    private ThumbnailCallback mThumbnailCallback;
    private boolean mShouldCaptureThumbnail = false;

    public FrameRendererNative(Surface surface) {
        this.mSessionId = Math.abs(UUID.randomUUID().getLeastSignificantBits());
        setupSurfaceNative(surface, mSessionId);
    }

    @Override
    public void onNewFrameBuffer(SensorFrameDescriptor buffer) {
        onNewFrameBufferNative(buffer.getHardwareBuffer(), mSessionId);

        // Capture thumbnail if needed
        if (mShouldCaptureThumbnail) {
            captureThumbnailFromBuffer(buffer);
            mShouldCaptureThumbnail = false;
        }
    }

    private void captureThumbnailFromBuffer(SensorFrameDescriptor buffer) {
        try {
            HardwareBuffer hardwareBuffer = buffer.getHardwareBuffer();
            ByteBuffer byteBuffer = FrameUtils.createByteBufferFromHardwareBuffer(
                    buffer.getHardwareBuffer());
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
        stopRenderingNative(mSessionId);
    }

    @Override
    public void resumeRendering() {
        resumeRenderingNative(mSessionId);
    }

    @Override
    public void cleanup() {
        cleanupSurfaceNative(mSessionId);
    }

    @Override
    public boolean isRunning() {
        return false;
    }

    @Override
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        this.mThumbnailCallback = thumbnailCallback;
        this.mShouldCaptureThumbnail = true;
    }
}
