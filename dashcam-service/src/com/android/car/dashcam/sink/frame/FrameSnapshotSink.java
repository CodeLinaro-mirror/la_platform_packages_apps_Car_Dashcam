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
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import com.android.car.dashcam.source.frame.SensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.source.frame.SensorFrameSource;
import com.android.car.dashcam.utils.FrameUtils;

import java.nio.ByteBuffer;

public class FrameSnapshotSink extends FrameSink {

    public static final String TAG = FrameSnapshotSink.class.getSimpleName();

    private final Handler mHandler;
    private ThumbnailCallback mThumbnailCallback;
    private boolean mShouldCaptureThumbnail = false;
    private boolean mIsRunning = false;

    private final SensorFrameCallback mFrameCallback = new SensorFrameCallback() {
        @Override
        public void onNewFrame(SensorFrameDescriptor buffer) {
            if (mShouldCaptureThumbnail) {
                // We need to copy because we are taking the buffer to a background thread, and
                // in the main thread it gets immediately closed, so we end up trying to bitmap a
                // closed buffer if we don't copy.
                HardwareBuffer hwBuffer =
                        FrameUtils.createHardwareBufferFromHardwareBuffer(
                                buffer.getHardwareBuffer());
                mHandler.post(() -> {
                    captureThumbnailFromBuffer(hwBuffer);
                    mShouldCaptureThumbnail = false;
                    hwBuffer.close();
                });
            }
        }
    };

    public FrameSnapshotSink(SensorFrameSource sensorFrameSource) {
        super(sensorFrameSource, INVALID_FRAME_RATE);
        HandlerThread handlerThread = new HandlerThread("FrameSnapshotThread");
        handlerThread.start();
        mHandler = new Handler(handlerThread.getLooper());
    }

    @Override
    public boolean isRunning() {
        return mIsRunning;
    }

    @Override
    public void start() {
        if (mIsRunning) return;
        mIsRunning = true;
        mSensorFrameSource.removeFrameCallback(mFrameCallback);
        mSensorFrameSource.addFrameCallback(mFrameCallback);
        mSensorFrameSource.start();
    }

    @Override
    public void stop() {
        mSensorFrameSource.removeFrameCallback(mFrameCallback);
        mIsRunning = false;
    }

    @Override
    public void resume() {
    }

    @Override
    public void cleanup() {
    }

    @Override
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        this.mThumbnailCallback = thumbnailCallback;
        this.mShouldCaptureThumbnail = true;
    }

    private void captureThumbnailFromBuffer(HardwareBuffer hardwareBuffer) {
        if (mThumbnailCallback == null) return;
        try (hardwareBuffer) {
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

            Bitmap bitmap = Bitmap.createBitmap(hardwareBuffer.getWidth(),
                    hardwareBuffer.getHeight(), Bitmap.Config.ARGB_8888);
            bitmap.copyPixelsFromBuffer(byteBuffer);
            mThumbnailCallback.onThumbnailCaptured(bitmap);
        } catch (Exception e) {
            Log.e(TAG, "Error creating thumbnail: " + e.getMessage());
            mThumbnailCallback.onThumbnailCaptured(null);
        }
    }
}
