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

package com.android.car.dashcam.utils;

import android.hardware.HardwareBuffer;
import android.util.Log;
import android.view.Surface;

/** Utils for buffer */
public class BufferUtils {

    private static final String TAG = BufferUtils.class.getSimpleName();

    static {
        System.loadLibrary("dashcammanager");
    }

    private static native void renderHardwareBufferToSurfaceNative(HardwareBuffer hardwareBuffer,
            Surface surface);

    private static native void hardwareBufferToHardwareBufferNative(HardwareBuffer srcBuffer,
            HardwareBuffer dstBuffer);

    /** Copies buffer into surface output buffer, both buffers must be same color space */
    public static void bufferToSurface(HardwareBuffer hardwareBuffer, Surface surface) {
        if (hardwareBuffer == null || hardwareBuffer.isClosed()) {
            Log.e(TAG, "bufferToSurface-> HardwareBuffer is null or closed");
            return;
        }
        if (surface == null || !surface.isValid()) {
            Log.e(TAG, "bufferToSurface-> surface is null or invalid");
            return;
        }
        renderHardwareBufferToSurfaceNative(hardwareBuffer, surface);
    }


    /**
     * Creates a new RGBA_8888 {@link HardwareBuffer} the same size as supplied HardwareBuffer,
     * copies supplied HardwareBuffer into new HardwareBuffer and returns the new HardwareBuffer.
     *
     * @param bufferToCopy HardwareBuffer to copy into new HardwareBuffer
     * @return Copy of supplied HardwareBuffer.
     */
    public static HardwareBuffer createHardwareBufferFromHardwareBufferBuffer(
            HardwareBuffer bufferToCopy) {
        try {
            if (bufferToCopy == null) {
                Log.e(TAG, "Null HardwareBuffer");
                return null;
            }

            int width = bufferToCopy.getWidth();
            int height = bufferToCopy.getHeight();

            if (width <= 0 || height <= 0) {
                Log.e(TAG,
                        "Invalid image dimensions (width: " + width + ", height: " + height + ")");
                return null;
            }

            HardwareBuffer destBuffer = HardwareBuffer.create(width, height,
                    HardwareBuffer.RGBA_8888, 1,
                    HardwareBuffer.USAGE_CPU_READ_OFTEN | HardwareBuffer.USAGE_CPU_WRITE_OFTEN);

            copyHardwareBufferToHardwareBuffer(bufferToCopy, destBuffer);

            return destBuffer;

        } catch (RuntimeException e) {
            Log.e(TAG, "Error creating HardwareBuffer from HardwareBuffer: " + e.getMessage());
        }

        return null;
    }

    /** Copies src hardware buffer to the dest hardware buffer MUST be same color space */
    public static void copyHardwareBufferToHardwareBuffer(HardwareBuffer srcBuffer,
            HardwareBuffer dstBuffer) {
        hardwareBufferToHardwareBufferNative(srcBuffer, dstBuffer);
    }
}
