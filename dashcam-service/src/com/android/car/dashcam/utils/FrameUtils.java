/*
 * Copyright 2024 The Android Open Source Project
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

import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.media.ThumbnailUtils;
import android.os.CancellationSignal;
import android.util.Log;
import android.util.Size;
import android.view.Surface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Random;

/** Utilities for frames and buffers. */
public class FrameUtils {

    private static final String TAG = "dash-FrameUtils";
    private static final Random sRandom = new Random();
    private static final int BYTES_PER_PIXEL_RGBA_8888 = 4;

    static {
        System.loadLibrary("dashcam"); // Load your native library
    }

    private static native void renderRGBAHardwareBufferToSurfaceNative(
            HardwareBuffer hardwareBuffer,
            Surface surface);

    private static native void hardwareBufferToHardwareBufferNative(HardwareBuffer srcBuffer,
            HardwareBuffer dstBuffer);

    private static native void hardwareBufferToBytebufferNative(HardwareBuffer hardwareBuffer,
            ByteBuffer byteBuffer, int codecStride);

    private static native void convertYUVToRGBANative(HardwareBuffer srcBuffer, int imageFormat,
            int srcHeight, HardwareBuffer rgbaBuffer, int rgbaWidth, int rgbaHeight);

    private static native void convertRGBAToYuvNative(HardwareBuffer hardwareBuffer,
            ByteBuffer yuvBuffer, int destWidth, int destHeight, int destStride);


    /**
     * Utility for writing a HardwareBuffer to a Surface buffer. Makes a copy of the buffer.
     * Accounts for scaling. Expects ImageFormat.RGBA_8888.
     *
     * @param hardwareBuffer Hardware buffer of source
     * @param surface        with buffer to be copied into.
     */
    public static void copyRgbaBufferToSurface(HardwareBuffer hardwareBuffer, Surface surface) {
        renderRGBAHardwareBufferToSurfaceNative(hardwareBuffer, surface);
    }


    /**
     * Creates a new {@link HardwareBuffer} the same size as supplied HardwareBuffer,
     * copies supplied HardwareBuffer into new HardwareBuffer and returns the new HardwareBuffer.
     *
     * @param bufferToCopy HardwareBuffer to copy into new HardwareBuffer
     * @return Copy of supplied HardwareBuffer.
     */
    public static HardwareBuffer createHardwareBufferFromHardwareBuffer(
            HardwareBuffer bufferToCopy) {
        try {
            if (bufferToCopy == null) {
                Log.e(TAG, "Null HardwareBuffer");
                return null;
            }

            int width = bufferToCopy.getWidth();
            int height = bufferToCopy.getHeight();
            int format = bufferToCopy.getFormat();

            if (width <= 0 || height <= 0) {
                Log.e(TAG,
                        "Invalid image dimensions (width: " + width + ", height: " + height + ")");
                return null;
            }

            HardwareBuffer destBuffer = HardwareBuffer.create(width, height, format, 1,
                    HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_CPU_WRITE_OFTEN);

            copyHardwareBufferToHardwareBuffer(bufferToCopy, destBuffer);

            return destBuffer;

        } catch (RuntimeException e) {
            Log.e(TAG, "Error creating HardwareBuffer from HardwareBuffer: " + e.getMessage());
        }

        return null;
    }

    /**
     * Creates a new {@link ByteBuffer} the same size as supplied HardwareBuffer, copies
     * supplied HardwareBuffer into new ByteBuffer and returns the ByteBuffer.
     *
     * @param bufferToCopy HardwareBuffer to copy into new HardwareBuffer
     * @return ByteBuffer filled with data from supplied HardwareBuffer.
     */
    public static ByteBuffer createRGBAByteBufferFromRGBxHardwareBuffer(
            HardwareBuffer bufferToCopy) {
        try {
            int width = bufferToCopy.getWidth();
            int height = bufferToCopy.getHeight();
            int format = bufferToCopy.getFormat();
            int bpp;
            int size;
            int stride;

            switch (format) {
                case HardwareBuffer.RGBA_8888:
                    bpp = 4;
                    break;
                case HardwareBuffer.RGB_565:
                    bpp = 2;
                    break;
                case HardwareBuffer.RGB_888:
                    bpp = 3;
                    break;
                default:
                    Log.e(TAG, "Unsupported format for ByteBuffer creation: " + format);
                    return null;
            }
            stride = bpp * width;
            size = stride * height;
            ByteBuffer byteBuffer = ByteBuffer.allocateDirect(size);
            copyHardwareBufferToByteBuffer(bufferToCopy, byteBuffer, stride);
            byteBuffer.rewind();
            return byteBuffer;
        } catch (RuntimeException e) {
            Log.e(TAG, "Error converting HardwareBuffer to ByteBuffer: " + e.getMessage());
            return null;
        }
    }

    /** Copies src hardware buffer to the dest hardware buffer expects RGBA_8888 or YUV NV12 */
    public static void copyHardwareBufferToHardwareBuffer(HardwareBuffer srcBuffer,
            HardwareBuffer dstBuffer) {
        hardwareBufferToHardwareBufferNative(srcBuffer, dstBuffer);
    }

    /** Copies src hardware buffer to the dest byte buffer expects RGBA_8888 or YUV NV12 */
    public static void copyHardwareBufferToByteBuffer(HardwareBuffer hardwareBuffer,
            ByteBuffer byteBuffer, int destStride) {
        hardwareBufferToBytebufferNative(hardwareBuffer, byteBuffer, destStride);
    }

    /**
     * Converts an RGB HardwareBuffer to a YUV ByteBuffer using native code.
     *
     * @param rgbBuffer The input ByteBuffer containing RGB data.
     * @param yuvBuffer The output ByteBuffer to store the converted YUV data.
     */
    public static void convertRgbToYuv(HardwareBuffer rgbBuffer, ByteBuffer yuvBuffer, int yuvWidth,
            int yuvHeight, int yuvStride) {
        if (rgbBuffer == null
                || yuvBuffer == null
                || yuvHeight <= 0
                || yuvWidth <= 0
                || yuvStride <= 0) {
            Log.e(TAG, "Invalid arguments for convertRgbToYuv");
            return;
        }
        convertRGBAToYuvNative(rgbBuffer, yuvBuffer, yuvWidth,
                yuvHeight, yuvStride);
    }

    /**
     * Converts a buffer from the specified format to RGBA format using lib YUV.
     *
     * @param srcBuffer   The source HardwareBuffer containing the image data.
     * @param imageFormat The format of the source image (e.g., ImageFormat.YUV_420_888).
     * @param rgbaBuffer  The destination HardwareBuffer to store the converted RGBA data.
     */
    public static void convertYUVToRGBA(HardwareBuffer srcBuffer, int imageFormat,
            HardwareBuffer rgbaBuffer) {
        if (srcBuffer == null || rgbaBuffer == null) {
            Log.e(TAG, "convertYUVToRGBA: Null buffer provided.");
            return;
        }
        if (srcBuffer.isClosed() || rgbaBuffer.isClosed()) {
            Log.e(TAG, "convertYUVToRGBA: Buffer already closed.");
            return;
        }
        convertYUVToRGBANative(srcBuffer, imageFormat, srcBuffer.getHeight(),
                rgbaBuffer, rgbaBuffer.getWidth(), rgbaBuffer.getHeight());
    }

    /**
     * Utility for generating a {@link Bitmap} thumbnail from the supplied mp4 file.
     *
     * @param sourceMp4File File pointing to mp4 file.
     * @param thumbnailFile File where bitmap thumbnail will be written.
     * @param size          desried size of thumbnail
     * @return returns true for successful writing of thumbnail.
     */
    public boolean generateBitmapFromFile(File sourceMp4File, File thumbnailFile, Size size) {
        try {
            Bitmap bitmap = ThumbnailUtils.createVideoThumbnail(sourceMp4File, size,
                    new CancellationSignal());
            if (thumbnailFile == null) {
                Log.w(TAG, "createThumbnail file creation failed.");
                return false;
            }
            try (FileOutputStream out = new FileOutputStream(thumbnailFile)) {
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out);
            } catch (IOException e) {
                Log.w(TAG, "createThumbnail saving failed! " + e.getMessage());
            }
            return true;
        } catch (IOException e) {
            Log.e(TAG, "createThumbnail failed, exception caught!", e);
            return false;
        }
    }

    /**
     * Converts {@link Surface} rotation to degrees.
     */
    public static int getDisplayRotationDegrees(int surfaceRotation) {
        return switch (surfaceRotation) {
            case Surface.ROTATION_90 -> 90;
            case Surface.ROTATION_180 -> 180;
            case Surface.ROTATION_270 -> 270;
            default -> 0; // Covers Surface.ROTATION_0
        };
    }
}
