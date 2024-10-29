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
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import androidx.annotation.NonNull;

import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.utils.FrameUtils;
import com.android.car.dashcam.utils.VideoEncoderUtils;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Records frames to a file.
 * Use onNewFrame to pass in new frames.
 */
public class FrameRecorder implements IFrameRecorder {

    private static final String TAG = FrameRecorder.class.getSimpleName();
    private final File mVideoFile;
    private final Handler mHandler;
    private final AtomicBoolean mShouldRecord = new AtomicBoolean(false);
    private final ReentrantLock mLock = new ReentrantLock(true);
    private final HandlerThread mHandlerThread;
    private int mWidth, mHeight;
    private MediaMuxer mMuxer;
    private MediaCodec mCodec;
    private MediaFormat mVideoFormat;
    private int mTrackIndex;
    private boolean mIsFirstFrame = true;
    private ThumbnailCallback mThumbnailCallback;
    private boolean mShouldCaptureThumbnail = false;
    private final FrameBufferPool mFrameBufferPool;
    private int mFrameId = 0;

    MediaCodec.Callback mCodecCallback = new MediaCodec.Callback() {
        @Override
        public void onInputBufferAvailable(@NonNull MediaCodec codec, int index) {
            mLock.lock();

            try {
                ByteBuffer inputBuffer = codec.getInputBuffer(index);

                if (!mShouldRecord.get() && mFrameBufferPool.isEmpty()) {
                    //Empty buffer tells codec and muxer we are done.
                    codec.queueInputBuffer(index, 0, 0, 0, 0);
                    return;
                }

                if (inputBuffer == null) {
                    Log.e(TAG, "onInputBufferAvailable: inputBuffer is null");
                    return;
                }

                SensorFrameDescriptor frameData = mFrameBufferPool.getBufferBlocking(100);

                if (frameData == null) {
                    Log.e(TAG, "null frame");
                    codec.queueInputBuffer(index, 0, 0, 0, 0);
                    return;
                }

                HardwareBuffer hardwareBuffer = frameData.getHardwareBuffer();

                FrameUtils.convertRgbToYuv(hardwareBuffer, hardwareBuffer.getWidth(),
                        hardwareBuffer.getHeight(), inputBuffer,
                        codec.getInputFormat().getInteger(MediaFormat.KEY_WIDTH),
                        codec.getInputFormat().getInteger(MediaFormat.KEY_HEIGHT),
                        codec.getInputFormat().getInteger(MediaFormat.KEY_STRIDE));

                long presentationTimeUs = getPresentationTimeUs(frameData);
                codec.queueInputBuffer(index, 0, inputBuffer.limit(), presentationTimeUs, 0);

                frameData.close();
            } catch (Exception e) {
                Log.e(TAG, "Error in onInputBufferAvailable", e);
            } finally {
                mLock.unlock();
            }
        }

        @Override
        public void onOutputBufferAvailable(@NonNull MediaCodec codec, int index,
                @NonNull MediaCodec.BufferInfo info) {
            try {
                if (mIsFirstFrame) {
                    mIsFirstFrame = false;
                    // Write AVC CSD to muxer, we don't get this from source.
                    ByteBuffer csd0 = mVideoFormat.getByteBuffer("csd-0");
                    ByteBuffer csd1 = mVideoFormat.getByteBuffer("csd-1");
                    MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
                    bufferInfo.set(0, csd0.limit(), 0, MediaCodec.BUFFER_FLAG_CODEC_CONFIG);
                    mMuxer.writeSampleData(mTrackIndex, csd0, bufferInfo);
                    bufferInfo.set(0, csd1.limit(), 0, MediaCodec.BUFFER_FLAG_CODEC_CONFIG);
                    mMuxer.writeSampleData(mTrackIndex, csd1, bufferInfo);
                }

                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    Log.d(TAG, "End of stream reached");
                }

                ByteBuffer outputBuffer = codec.getOutputBuffer(index);
                mMuxer.writeSampleData(mTrackIndex, outputBuffer, info);

                mCodec.releaseOutputBuffer(index, false);
            } catch (IllegalStateException e) {
                Log.e(TAG, "Error onOutputBufferAvailable: ", e);
            }
        }

        @Override
        public void onError(@NonNull MediaCodec codec, @NonNull MediaCodec.CodecException e) {
            Log.e(TAG, "Codec onError", e);
        }

        @Override
        public void onOutputFormatChanged(@NonNull MediaCodec codec, @NonNull MediaFormat format) {
            try {
                MediaMuxer prevMuxer = mMuxer;
                mMuxer = new MediaMuxer(mVideoFile.getAbsolutePath(),
                        MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                mVideoFormat = format;
                mTrackIndex = mMuxer.addTrack(format);
                mMuxer.start();

                if (prevMuxer != null) {
                    prevMuxer.stop(); // Stop the previous muxer
                    prevMuxer.release(); // Release the previous muxer
                }
            } catch (Exception e) {
                Log.e(TAG, "Error handling output format change", e);
            }
        }
    };

    /**
     * Pass in the file that frame should be saved to.
     *
     * @param videoFile to save frames to.
     */
    public FrameRecorder(File videoFile) {
        this.mVideoFile = videoFile;
        mHandlerThread = new HandlerThread("FrameRecorderThread");
        mHandlerThread.start();
        mHandler = new Handler(mHandlerThread.getLooper());

        mFrameBufferPool = new FrameBufferPool(3, SensorFrameDescriptor::close);
    }

    private void setupCodec() {

        try {
            mVideoFormat = VideoEncoderUtils.getMediaFormat(MediaFormat.MIMETYPE_VIDEO_AVC, mWidth,
                    mHeight, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar, BIT_RATE,
                    I_FRAME_S, FRAME_RATE);

            mMuxer = new MediaMuxer(mVideoFile.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            mTrackIndex = mMuxer.addTrack(mVideoFormat);
            mMuxer.start();

            String codecName = VideoEncoderUtils.getPreferredCodec(MediaFormat.MIMETYPE_VIDEO_AVC,
                    mVideoFormat);
            mCodec = MediaCodec.createByCodecName(codecName);
            mCodec.setCallback(mCodecCallback, mHandler);

            Bundle params = new Bundle();
            params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            mCodec.setParameters(params);

            mCodec.configure(mVideoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            mCodec.start();
        } catch (Exception e) {
            Log.e(TAG, "constructor failed: " + e.getMessage());
        }
    }

    @Override
    public void onNewFrame(SensorFrameDescriptor buffer) {
        if (buffer.getHardwareBuffer().isClosed()) {
            Log.e(TAG, "onNewFrame Frame called with closed buffer bufferId: " + buffer.getId());
            return;
        }

        if (mShouldRecord.get()) {
            if (mCodec == null) {
                mHeight = buffer.getHardwareBuffer().getHeight();
                mWidth = buffer.getHardwareBuffer().getWidth();
                setupCodec();
            }

            HardwareBuffer copiedHwBuffer = FrameUtils.createHardwareBufferFromHardwareBufferBuffer(
                    buffer.getHardwareBuffer());

            if (copiedHwBuffer != null) {
                //Adding will remove the oldest if full.
                mFrameBufferPool.addBuffer(new SensorFrameDescriptor(mFrameId++, copiedHwBuffer,
                        buffer.getTimestampMs()));
            } else {
                Log.e(TAG, "Failed to copy bb into hwb");
            }
        }

        if (mShouldCaptureThumbnail) {
            HardwareBuffer copiedHwBuffer = FrameUtils.createHardwareBufferFromHardwareBufferBuffer(
                    buffer.getHardwareBuffer());
            captureThumbnailFromBuffer(copiedHwBuffer);
            mShouldCaptureThumbnail = false;
        }
    }

    private long getPresentationTimeUs(SensorFrameDescriptor frameData) {
        long frameTimestampMs = frameData.getTimestampMs();
        return (frameTimestampMs * 1000) + 1000;
    }

    private void captureThumbnailFromBuffer(HardwareBuffer buffer) {
        try (buffer) {
            HardwareBuffer hardwareBuffer = buffer;
            ByteBuffer byteBuffer = FrameUtils.createByteBufferFromHardwareBuffer(buffer);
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
    public void start() {
        mShouldRecord.set(true);
    }

    @Override
    public void stop() {
        mShouldRecord.set(false);
    }

    @Override
    public void resume() {
        mShouldRecord.set(true);
        start();
    }

    @Override
    public void cleanup() {
        mLock.lock();

        try {
            mShouldRecord.set(false);

            //Let frames flush before we clean up.
            mHandler.postDelayed(() -> {
                if (mCodec != null) {
                    mCodec.stop();
                    mCodec.release();
                    mCodec = null;
                }

                if (mMuxer != null) {
                    mMuxer.release();
                    mMuxer = null;
                }

                mFrameBufferPool.cleanup();

                mHandlerThread.quitSafely();

            }, 1_000);
        } catch (IllegalStateException e) {
            Log.e(TAG, "Failed cleanup ", e);
        } finally {
            mLock.unlock();
        }
    }

    @Override
    public boolean isRunning() {
        return mShouldRecord.get() && mCodec != null;
    }

    @Override
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        this.mThumbnailCallback = thumbnailCallback;
        this.mShouldCaptureThumbnail = true;
    }
}
