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
    private static final int BYTES_PER_PIXEL = 4;

    static {
        System.loadLibrary("dashcam"); // Load your native library
    }

    private static native void renderHardwareBufferToSurface(HardwareBuffer hardwareBuffer,
            Surface surface);

    private static void byteBufferToHardwareBuffer(HardwareBuffer hardwareBuffer,
            ByteBuffer byteBuffer, int width, int height) {
        byteBufferToHardwareBufferNative(hardwareBuffer, byteBuffer, width, height);
    }

    private static native void hardwareBufferToHardwareBufferNative(HardwareBuffer srcBuffer,
            HardwareBuffer dstBuffer);

    private static native void hardwareBufferToBytebufferNative(HardwareBuffer hardwareBuffer,
            ByteBuffer byteBuffer);

    private static native void byteBufferToHardwareBufferNative(HardwareBuffer hardwareBuffer,
            ByteBuffer byteBuffer, int width, int height);

    private static native void convertRgbToYuvNative(ByteBuffer rgbBuffer, int width, int height,
            ByteBuffer yuvBuffer, int yuvWidht, int yuvHeight);

    private static native void convertImageToRGBANative(
            HardwareBuffer srcBuffer, int imageFormat, int srcWidth, int srcHeight,
            HardwareBuffer rgbaBuffer, int rgbaWidth, int rgbaHeight);

    private static native void convertHardwareBufferToYuvNative(
            HardwareBuffer hardwareBuffer,
            int srcWidth,
            int srcHeight,
            ByteBuffer yuvBuffer,
            int destWidth,
            int destHeight,
            int destStride);


        /**
         * Utility for writing a HardwareBuffer to a Surface buffer. Makes a copy of the buffer.
         * Accounts for scaling.
         *
         * @param hardwareBuffer Hardware buffer of source
         * @param surface        with buffer to be copied into.
         */
    public static void bufferToSurface(HardwareBuffer hardwareBuffer, Surface surface) {
        renderHardwareBufferToSurface(hardwareBuffer, surface);
    }

    /**
     * Creates a randomly colored RGBA_8888 {@link ByteBuffer}.
     *
     * @param width  of ByteBuffer
     * @param height of ByteBuffer
     * @return ByteBuffer with random colors in each pixel.
     */
    public static ByteBuffer createRandomRgbaBuffer(int width, int height) {
        int bufferSize = width * height * BYTES_PER_PIXEL;
        ByteBuffer buffer = ByteBuffer.allocateDirect(bufferSize);

        for (int i = 0; i < bufferSize; i += 4) {
            buffer.put(i, (byte) sRandom.nextInt(256)); // Red (0-255)
            buffer.put(i + 1, (byte) sRandom.nextInt(256)); // Green
            buffer.put(i + 2, (byte) sRandom.nextInt(256)); // Blue
            buffer.put(i + 3, (byte) 255); // Alpha (fully opaque)
        }

        buffer.rewind(); // Reset position for reading/use
        return buffer;
    }

    /**
     * Creates an RBGA_8888 {@link ByteBuffer} and fills with the supplied color.
     *
     * @param width  of ByteBuffer
     * @param height of ByteBuffer
     * @param red    value of pixel color
     * @param green  value of pixel color
     * @param blue   of pixel color
     * @param alpha  of pixel color
     * @return ByteBuffer filled with specified color.
     */
    public static ByteBuffer createRgbaBuffer(int width, int height, int red, int green, int blue,
            int alpha) {
        int bufferSize = width * height * BYTES_PER_PIXEL;
        ByteBuffer buffer = ByteBuffer.allocateDirect(bufferSize);

        for (int i = 0; i < bufferSize; i += BYTES_PER_PIXEL) {
            buffer.put(i, (byte) red);
            buffer.put(i + 1, (byte) green);
            buffer.put(i + 2, (byte) blue);
            buffer.put(i + 3, (byte) alpha);
        }

        buffer.rewind();
        return buffer;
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
                    HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_CPU_WRITE_OFTEN);

            if (destBuffer == null) {
                Log.e(TAG, "Failed to created HardwareBuffer");
                return null;
            }

            copyHardwareBufferToHardwareBuffer(bufferToCopy, destBuffer);

            return destBuffer;

        } catch (RuntimeException e) {
            Log.e(TAG, "Error creating HardwareBuffer from HardwareBuffer: " + e.getMessage());
        }

        return null;
    }

    /**
     * Creates a new RGBA_8888 {@link ByteBuffer} the same size as supplied HardwareBuffer, copies
     * supplied HardwareBuffer into new ByteBuffer and returns the ByteBuffer.
     *
     * @param bufferToCopy HardwareBuffer to copy into new HardwareBuffer
     * @return ByteBuffer filled with data from supplied HardwareBuffer.
     */
    public static ByteBuffer createByteBufferFromHardwareBuffer(HardwareBuffer bufferToCopy) {
        try {
            int width = bufferToCopy.getWidth();
            int height = bufferToCopy.getHeight();
            int size = width * height * BYTES_PER_PIXEL; // Assuming RGBA_8888, format 1
            ByteBuffer byteBuffer = ByteBuffer.allocateDirect(size);
            copyHardwareBufferToByteBuffer(bufferToCopy, byteBuffer);
            return byteBuffer;
        } catch (RuntimeException e) {
            Log.e(TAG, "Error converting HardwareBuffer to ByteBuffer: " + e.getMessage());
            return null;
        }
    }

    /**
     * Creates a new RGBA_8888 {@link HardwareBuffer} with the specified size, copies supplied
     * ByteBuffer into new HardwareBuffer and returns the HardwareBuffer.
     *
     * @param byteBuffer HardwareBuffer to copy into returned new HardwareBuffer
     * @return ByteBuffer filled with data from supplied HardwareBuffer.
     */
    public static HardwareBuffer createHardwareBufferFromByteBuffer(ByteBuffer byteBuffer,
            int width, int height) {
        try {
            if (width <= 0 || height <= 0) {
                Log.e(TAG, "Invalid image dimensions (width: " + width + ", height: "
                        + height + ")");
                return null;
            }

            if (byteBuffer == null) {
                Log.e(TAG, "Null byteBuffer");
                return null;
            }

            HardwareBuffer hardwareBuffer = HardwareBuffer.create(width, height,
                    HardwareBuffer.RGBA_8888, 1,
                    HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_CPU_WRITE_OFTEN);

            if (hardwareBuffer == null) {
                Log.e(TAG, "Failed to created HardwareBuffer");
                return null;
            }

            byteBufferToHardwareBuffer(hardwareBuffer, byteBuffer, width, height);

            return hardwareBuffer;

        } catch (RuntimeException e) {
            Log.e(TAG, "Error creating HardwareBuffer from ByteBuffer: " + e.getMessage());
        }

        return null;
    }

    /** Copies src hardware buffer to the dest hardware buffer MUST be same color space */
    public static void copyHardwareBufferToHardwareBuffer(HardwareBuffer srcBuffer,
            HardwareBuffer dstBuffer) {
        hardwareBufferToHardwareBufferNative(srcBuffer, dstBuffer);
    }

    /** Copies src hardware buffer to the dest byte buffer MUST be same color space*/
    public static void copyHardwareBufferToByteBuffer(HardwareBuffer hardwareBuffer,
            ByteBuffer byteBuffer) {
        hardwareBufferToBytebufferNative(hardwareBuffer, byteBuffer);
    }

    /**
     * Converts an RGB HardwareBuffer to a YUV ByteBuffer using native code.
     *
     * @param rgbBuffer    The input ByteBuffer containing RGB data.
     * @param width        The width of the image in pixels.
     * @param height       The height of the image in pixels.
     * @param yuvBuffer    The output ByteBuffer to store the converted YUV data.
     */
    public static void convertRgbToYuv(HardwareBuffer rgbBuffer, int width, int height,
            ByteBuffer yuvBuffer, int yuvWidth, int yuvHeight, int yuvStride) {
        convertHardwareBufferToYuvNative(rgbBuffer, width, height, yuvBuffer, yuvWidth, yuvHeight,
                yuvStride);
    }

    /**
     * Converts an RGB ByteBuffer to a YUV ByteBuffer using native code.
     *
     * @param rgbBuffer    The input ByteBuffer containing RGB data.
     * @param width        The width of the image in pixels.
     * @param height       The height of the image in pixels.
     * @param yuvBuffer    The output ByteBuffer to store the converted YUV data.
     */
    public static void convertRgbToYuv(ByteBuffer rgbBuffer, int width, int height,
            ByteBuffer yuvBuffer, int yuvWidth, int yuvHeight) {
        convertRgbToYuvNative(rgbBuffer, width, height, yuvBuffer, yuvWidth, yuvHeight);
    }


    /**
     * Converts an image from the specified format to RGBA format using native code.
     *
     * @param srcBuffer The source HardwareBuffer containing the image data.
     * @param imageFormat The format of the source image (e.g., ImageFormat.YUV_420_888).
     * @param srcWidth The width of the source image in pixels.
     * @param srcHeight The height of the source image in pixels.
     * @param rgbaBuffer The destination HardwareBuffer to store the converted RGBA data.
     * @param rgbaWidth The width of the destination RGBA image in pixels.
     * @param rgbaHeight The height of the destination RGBA image in pixels.
     */
    public static void convertImageToRGBA(
            HardwareBuffer srcBuffer, int imageFormat, int srcWidth, int srcHeight,
            HardwareBuffer rgbaBuffer, int rgbaWidth, int rgbaHeight) {
        convertImageToRGBANative(srcBuffer, imageFormat, srcWidth, srcHeight,
                rgbaBuffer, rgbaWidth, rgbaHeight);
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
}
