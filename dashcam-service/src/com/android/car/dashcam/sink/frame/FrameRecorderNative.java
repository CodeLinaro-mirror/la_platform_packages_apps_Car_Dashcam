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
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.utils.FrameUtils;
import com.android.car.dashcam.utils.VideoEncoderUtils;

import java.io.File;
import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.UUID;

/** Frame recorder that uses native NDK APIs */
public class FrameRecorderNative implements IFrameRecorder {

    private static final String TAG = FrameRecorderNative.class.getSimpleName();

    static {
        System.loadLibrary("dashcam");
    }

    native void setupRecorderNative(String encoderName, FileDescriptor outputFile, long sessionId);

    native void onNewFrameBufferNative(HardwareBuffer hardwareBuffer, long sessionId);

    native void stopRecordingNative(long sessionId);

    native void resumeRecordingNative(long sessionId);

    native void cleanupRecorderNative(long sessionId);

    private final File mVideoFile;
    private long mSessionId;
    private ThumbnailCallback mThumbnailCallback;
    private boolean mShouldCaptureThumbnail = false;
    private boolean mShouldRecord = false;
    private boolean mIsFirstFrame;
    private int mHeight;
    private int mWidth;

    public FrameRecorderNative(File videoFile) {
        this.mVideoFile = videoFile;
        this.mSessionId = Math.abs(UUID.randomUUID().getLeastSignificantBits());
    }

    @Override
    public void onNewFrame(SensorFrameDescriptor buffer) {
        if (mShouldRecord) {
            if (mIsFirstFrame) {
                mIsFirstFrame = false;
                mHeight = buffer.getHardwareBuffer().getHeight();
                mWidth = buffer.getHardwareBuffer().getWidth();
                setupCodec();
            } else {
                onNewFrameBufferNative(buffer.getHardwareBuffer(), mSessionId);
            }
        }

        if (mShouldCaptureThumbnail) {
            HardwareBuffer copiedHwBuffer = FrameUtils.createHardwareBufferFromHardwareBufferBuffer(
                    buffer.getHardwareBuffer());
            captureThumbnailFromBuffer(copiedHwBuffer);
            mShouldCaptureThumbnail = false;
        }
    }

    private void captureThumbnailFromBuffer(HardwareBuffer buffer) {
        try (buffer) {
            ByteBuffer byteBuffer = FrameUtils.createByteBufferFromHardwareBuffer(buffer);
            Bitmap bitmap = Bitmap.createBitmap(buffer.getWidth(),
                    buffer.getHeight(), Bitmap.Config.ARGB_8888);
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

    private void setupCodec() {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(mVideoFile,
                ParcelFileDescriptor.MODE_READ_WRITE)) {
            FileDescriptor fd = pfd.getFileDescriptor();
            MediaFormat format = VideoEncoderUtils.getMediaFormat(MediaFormat.MIMETYPE_VIDEO_AVC,
                    mWidth, mHeight, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
                    BIT_RATE, I_FRAME_S, FRAME_RATE);
            String codecName = VideoEncoderUtils.getPreferredCodec(MediaFormat.MIMETYPE_VIDEO_AVC,
                    format);
            setupRecorderNative(codecName, fd, mSessionId);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void start() {
        mShouldRecord = true;
    }

    @Override
    public void stop() {
        mShouldRecord = false;
        stopRecordingNative(mSessionId);
    }

    @Override
    public void resume() {
        mShouldRecord = true;
        resumeRecordingNative(mSessionId);
    }

    @Override
    public void cleanup() {
        mShouldRecord = false;
        cleanupRecorderNative(mSessionId);
    }

    @Override
    public boolean isRunning() {
        return mShouldRecord;
    }

    @Override
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        this.mThumbnailCallback = thumbnailCallback;
        this.mShouldCaptureThumbnail = true;
    }
}
