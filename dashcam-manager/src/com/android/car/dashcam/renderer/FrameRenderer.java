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

package com.android.car.dashcam.renderer;

import static android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT;

import android.hardware.HardwareBuffer;
import android.util.Log;
import android.view.Surface;

import com.android.car.dashcam.sink.frame.FrameReleaseCallback;
import com.android.car.dashcam.source.frame.SensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.utils.BufferUtils;

public class FrameRenderer extends SensorFrameCallback {
    public static final String TAG = FrameRenderer.class.getSimpleName();
    private final FrameReleaseCallback mFrameReleaseCallback;

    Surface mSurface;
    private boolean mShouldRender = true;

    public FrameRenderer(Surface surface, FrameReleaseCallback frameReleaseCallback) {
        Log.e(TAG, "FrameRenderer created!!!");
        this.mSurface = surface;
        this.mFrameReleaseCallback = frameReleaseCallback;

        surface.setFrameRate(25, FRAME_RATE_COMPATIBILITY_DEFAULT);
    }

    @Override
    public void onNewFrame(SensorFrameDescriptor buffer) {
        if (mShouldRender) {
            HardwareBuffer hardwareBuffer =
                    BufferUtils.createHardwareBufferFromHardwareBufferBuffer(
                            buffer.getHardwareBuffer());

            drawHardwareBufferToSurface(mSurface, hardwareBuffer);

            if (hardwareBuffer != null && !hardwareBuffer.isClosed()) {
                hardwareBuffer.close();
            }
        }
        mFrameReleaseCallback.onFrameReleased(buffer);
    }

    private void drawHardwareBufferToSurface(Surface surface, HardwareBuffer hardwareBuffer) {
        if (surface == null || !surface.isValid()) {
            Log.e(TAG, "Surface invalid");
            return;
        }

        if (hardwareBuffer == null || hardwareBuffer.isClosed()) {
            Log.e(TAG, "Buffer invalid");
            return;
        }
        BufferUtils.bufferToSurface(hardwareBuffer, surface);
    }

    /** Stops rendering */
    public void stop() {
        this.mShouldRender = false;
    }
}
