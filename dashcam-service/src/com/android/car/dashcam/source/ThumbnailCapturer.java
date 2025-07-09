/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.car.dashcam.source;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.hardware.HardwareBuffer;

import com.android.car.dashcam.utils.FrameUtils;

import java.nio.ByteBuffer;

public abstract class ThumbnailCapturer {
    ThumbnailCallback mThumbnailCallback = null;
    protected boolean mShouldCaptureThumbnail = false;

    /**
     * Sets a thumbnail callback, will give the next frame as a thumbnail
     */
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        mShouldCaptureThumbnail = thumbnailCallback != null;
        mThumbnailCallback = thumbnailCallback;
    }

    /**
     * Captures thumbnail from provided hardware buffer
     */
    protected void captureThumbnailFromBuffer(HardwareBuffer hardwareBuffer, int rotationHint) {
        if (mThumbnailCallback == null) return;

        if (hardwareBuffer == null) {
            mThumbnailCallback.onThumbnailCaptured(null);
            return;
        }

        try (hardwareBuffer; hardwareBuffer) {
            ByteBuffer byteBuffer;

            if (hardwareBuffer.getFormat() == HardwareBuffer.RGBA_8888) {
                byteBuffer = FrameUtils.createRGBAByteBufferFromRGBxHardwareBuffer(hardwareBuffer);
            } else {
                try (HardwareBuffer rgbaBuffer = HardwareBuffer.create(hardwareBuffer.getWidth(),
                        hardwareBuffer.getHeight(), HardwareBuffer.RGBA_8888, 1,
                        HardwareBuffer.USAGE_CPU_WRITE_OFTEN)) {
                    FrameUtils.convertYUVToRGBA(hardwareBuffer, hardwareBuffer.getFormat(),
                            rgbaBuffer);
                    byteBuffer = FrameUtils.createRGBAByteBufferFromRGBxHardwareBuffer(rgbaBuffer);
                }
            }


            if (byteBuffer != null) {
                Bitmap rotatedBitmap;
                Bitmap bitmap = Bitmap.createBitmap(hardwareBuffer.getWidth(),
                        hardwareBuffer.getHeight(), Bitmap.Config.ARGB_8888);
                bitmap.copyPixelsFromBuffer(byteBuffer);
                int rotationDegrees = FrameUtils.getDisplayRotationDegrees(rotationHint);
                if (rotationDegrees != 0) {
                    Matrix matrix = new Matrix();
                    matrix.postRotate(rotationDegrees);
                    rotatedBitmap = Bitmap.createBitmap(bitmap, 0, 0,
                            bitmap.getWidth(), bitmap.getHeight(), matrix, true);

                    // Recycle the initial bitmap if a new rotated one was created
                    if (rotatedBitmap != bitmap) {
                        bitmap.recycle();
                    }
                } else {
                    rotatedBitmap = bitmap;
                }
                mThumbnailCallback.onThumbnailCaptured(rotatedBitmap);
            }
        } catch (Exception e) {
            mThumbnailCallback.onThumbnailCaptured(null);
        }
    }
}
