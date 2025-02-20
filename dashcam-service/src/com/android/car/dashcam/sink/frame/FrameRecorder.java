/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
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
public class FrameRecorder  extends ThumbnailCapturer implements IFrameRecorder {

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
    private int mTrackIndex = -1;
    private final FrameBufferPool mFrameBufferPool;
    private int mFrameId = 0;
    private boolean mStopping = false;
    private boolean mMuxerStarted = false;
    private boolean mEosSent = false; // Flag to track if EOS has been sent

    MediaCodec.Callback mCodecCallback = new MediaCodec.Callback() {
        @Override
        public void onInputBufferAvailable(@NonNull MediaCodec codec, int index) {
            if (mStopping) {
                if (!mEosSent) {
                    try {
                        codec.queueInputBuffer(index, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        mEosSent = true; // Mark EOS as sent
                    } catch (IllegalStateException e) {
                        Log.e(TAG, "Error sending EOS to encoder input", e);
                    }
                } else {
                    Log.d(TAG, "EOS already sent, ignoring input buffer request");
                }
                return;
            }

            mLock.lock();
            try {
                if (!mShouldRecord.get() || mStopping) {
                    codec.queueInputBuffer(index, 0, 0, 0, 0);
                    return;
                }

                ByteBuffer inputBuffer = codec.getInputBuffer(index);
                if (inputBuffer == null) {
                    Log.e(TAG, "onInputBufferAvailable: inputBuffer is null");
                    return;
                }

                SensorFrameDescriptor frameData = mFrameBufferPool.getBufferBlocking(100);
                if (frameData == null) {
                    Log.w(TAG, "No frame available from pool, dropping frame");
                    codec.queueInputBuffer(index, 0, 0, 0, 0);
                    return;
                }

                HardwareBuffer hardwareBuffer = frameData.getHardwareBuffer();

                if (hardwareBuffer.getFormat() == HardwareBuffer.RGBA_8888) {
                    FrameUtils.convertRgbToYuv(hardwareBuffer, inputBuffer,
                            codec.getInputFormat().getInteger(MediaFormat.KEY_WIDTH),
                            codec.getInputFormat().getInteger(MediaFormat.KEY_HEIGHT),
                            codec.getInputFormat().getInteger(MediaFormat.KEY_STRIDE));
                } else {
                    FrameUtils.copyHardwareBufferToByteBuffer(hardwareBuffer, inputBuffer,
                            codec.getInputFormat().getInteger(MediaFormat.KEY_STRIDE));
                }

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
                ByteBuffer outputBuffer = codec.getOutputBuffer(index);
                if (outputBuffer != null) {
                    if (mMuxerStarted) {
                        mMuxer.writeSampleData(mTrackIndex, outputBuffer, info);
                    } else if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        Log.i(TAG, "Ignoring BUFFER_FLAG_CODEC_CONFIG");
                        info.size = 0;
                    }
                }

                mCodec.releaseOutputBuffer(index, false);

                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    Log.i(TAG, "Received EOS from encoder output. Releasing resources.");
                    if (mCodec != null) {
                        mCodec.stop();
                        mCodec.release();
                        mCodec = null;
                    }
                    if (mMuxer != null) {
                        try {
                            mMuxer.stop();
                        } catch (IllegalStateException e) {
                            Log.e(TAG, "Muxer stop failed", e);
                        }
                        mMuxer.release();
                        mMuxer = null;
                    }
                    mMuxerStarted = false;
                    mStopping = false;
                    mEosSent = false;
                    mTrackIndex = -1;
                    mHandlerThread.quitSafely();
                }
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
                if (mMuxer != null) {
                    if (mMuxerStarted) {
                        Log.w(TAG,
                                "Output format changed after muxer started. Stopping old muxer.");
                        try {
                            mMuxer.stop();
                        } catch (IllegalStateException e) {
                            Log.e(TAG, "Muxer stop failed", e);
                        }
                        mMuxer.release();
                    }
                    mMuxer = null;
                    mMuxerStarted = false;
                    mTrackIndex = -1;
                }

                mMuxer = new MediaMuxer(mVideoFile.getAbsolutePath(),
                        MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                mVideoFormat = format;
                mTrackIndex = mMuxer.addTrack(format);
                Log.i(TAG, "Starting MediaMuxer");
                mMuxer.start();
                mMuxerStarted = true;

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

        mFrameBufferPool = new FrameBufferPool(3);
    }

    private void setupCodec() {
        try {
            mVideoFormat = VideoEncoderUtils.getMediaFormat(CODEC, mWidth, mHeight, COLOR_SPACE,
                    BIT_RATE, I_FRAME_S, FRAME_RATE);

            String codecName = VideoEncoderUtils.getPreferredCodec(CODEC, mVideoFormat);

            mCodec = MediaCodec.createByCodecName(codecName);
            mCodec.setCallback(mCodecCallback, mHandler);

            Bundle params = new Bundle();
            params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            mCodec.setParameters(params);

            mCodec.configure(mVideoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            mCodec.start();
        } catch (Exception e) {
            Log.e(TAG, "setupCodec failed: " + e.getMessage());
            cleanup(); // Clean up if setup fails
        }
    }

    @Override
    public void onNewFrame(SensorFrameDescriptor buffer) {
        if (buffer.getHardwareBuffer().isClosed()) {
            Log.e(TAG, "onNewFrame Frame called with closed buffer bufferId: " + buffer.getId());
            return;
        }

        if (mShouldRecord.get() && !mStopping) {
            if (mCodec == null) {
                mHeight = buffer.getHardwareBuffer().getHeight();
                mWidth = buffer.getHardwareBuffer().getWidth();
                setupCodec();
                if (mCodec == null) return; // Setup failed
            }

            HardwareBuffer copiedHwBuffer = FrameUtils.createHardwareBufferFromHardwareBuffer(
                    buffer.getHardwareBuffer());

            if (copiedHwBuffer != null) {
                //Adding will remove the oldest if full.
                mFrameBufferPool.addBuffer(new SensorFrameDescriptor(mFrameId++, copiedHwBuffer,
                        buffer.getFormat(), buffer.getTimestampMs()));
            } else {
                Log.e(TAG, "Failed to copy bb into hwb");
            }
        }

        if (mShouldCaptureThumbnail) {
            HardwareBuffer copiedHwBuffer = FrameUtils.createHardwareBufferFromHardwareBuffer(
                    buffer.getHardwareBuffer());
            if (copiedHwBuffer != null) {
                captureThumbnailFromBuffer(copiedHwBuffer);
                copiedHwBuffer.close();
            }
            mShouldCaptureThumbnail = false;
        }
    }

    private long getPresentationTimeUs(SensorFrameDescriptor frameData) {
        long frameTimestampMs = frameData.getTimestampMs();
        return (frameTimestampMs * 1000) + 1000;
    }

    @Override
    public void start() {
        mShouldRecord.set(true);
        mStopping = false;
        mEosSent = false;
    }

    @Override
    public void stop() {
        if (!mShouldRecord.get() && !mStopping) {
            Log.i(TAG, "Already stopped.");
            return;
        }
        Log.i(TAG, "Stopping FrameRecorder");
        mShouldRecord.set(false);
        mStopping = true;
        // The EOS will be sent on the next onInputBufferAvailable callback
    }

    @Override
    public void resume() {
        start();
    }

    @Override
    public void cleanup() {
        stop(); // Initiate a graceful stop
        try {
            mHandlerThread.join(1000); // Wait for the handler thread to finish
        } catch (InterruptedException e) {
            Log.e(TAG, "Interrupted while waiting for FrameRecorderThread to join", e);
            Thread.currentThread().interrupt();
        }
        mFrameBufferPool.cleanup();
        // mCodec and mMuxer are released in onOutputBufferAvailable
    }

    @Override
    public boolean isRunning() {
        return mShouldRecord.get() && mCodec != null && !mStopping;
    }

    @Override
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        this.mThumbnailCallback = thumbnailCallback;
        this.mShouldCaptureThumbnail = true;
    }
}