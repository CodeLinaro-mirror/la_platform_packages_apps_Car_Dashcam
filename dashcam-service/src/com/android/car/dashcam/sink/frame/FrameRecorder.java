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

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.car.dashcam.utils.FrameUtils;
import com.android.car.dashcam.utils.VideoEncoderUtils;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Records frames to a file.
 * Use onNewFrame to pass in new frames.
 */
public class FrameRecorder implements IFrameRecorder {

    private static final String TAG = FrameRecorder.class.getSimpleName();
    private final int mFrameRate;
    private File mVideoFile;
    private final int mWidth;
    private final int mHeight;
    private final int mOrientationHint;
    private final Handler mHandler;
    private final HandlerThread mHandlerThread;

    @Nullable
    private Surface mCodecInputSurface;
    @Nullable
    private MediaMuxer mMuxer;
    @Nullable
    private MediaCodec mCodec;
    @Nullable
    private MediaFormat mVideoFormat;

    private int mTrackIndex = -1;
    private final AtomicBoolean mIsInitialized = new AtomicBoolean(false);
    private final AtomicBoolean mIsRunning = new AtomicBoolean(false);
    private final AtomicBoolean mStopInProgress = new AtomicBoolean(false);
    private final AtomicBoolean mMuxerStarted = new AtomicBoolean(false);
    private final AtomicBoolean mEosSignaledToEncoder = new AtomicBoolean(false);
    private final AtomicBoolean mEosReceivedFromEncoder = new AtomicBoolean(false);
    private final ReentrantLock mLock = new ReentrantLock();


    private final MediaCodec.Callback mCodecCallback = new MediaCodec.Callback() {
        @Override
        public void onInputBufferAvailable(@NonNull MediaCodec codec, int index) {
            Log.w(TAG, "onInputBufferAvailable called unexpectedly in Surface input mode.");
        }

        @Override
        public void onOutputBufferAvailable(@NonNull MediaCodec codec, int index,
                @NonNull MediaCodec.BufferInfo info) {
            mLock.lock();
            try {
                if (!mIsInitialized.get() || mCodec == null) {
                    Log.w(TAG,
                            "onOutputBufferAvailable: Not initialized or codec released, dropping"
                                    + " buffer " + index);
                    try {
                        codec.releaseOutputBuffer(index, false);
                    } catch (IllegalStateException e) {
                        Log.w(TAG,
                                "onOutputBufferAvailable: Codec already released while trying to "
                                        + "release buffer in uninitialized state.", e);
                    }
                    return;
                }

                ByteBuffer outputBuffer = null;

                try {
                    if (!mIsRunning.get() && !mStopInProgress.get()) {
                        codec.releaseOutputBuffer(index, /* render= */ false);
                        return;
                    }

                    outputBuffer = codec.getOutputBuffer(index);

                    if (outputBuffer == null) {
                        Log.w(TAG, "onOutputBufferAvailable: getOutputBuffer null:" + index);
                        codec.releaseOutputBuffer(index, /* render= */ false);
                        return;
                    }
                } catch (IllegalStateException e) {
                    Log.e(TAG, "onOutputBufferAvailable: codec.getOutputBuffer failed", e);
                    return;
                }

                if (mMuxer != null && mMuxerStarted.get() && mTrackIndex >= 0 && info.size > 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        outputBuffer.position(info.offset);
                        outputBuffer.limit(info.offset + info.size);
                        try {
                            mMuxer.writeSampleData(mTrackIndex, outputBuffer, info);
                        } catch (IllegalStateException e) {
                            Log.e(TAG, "Muxer writeSampleData failed. ", e);
                        } catch (IllegalArgumentException e) {
                            Log.e(TAG, "Muxer writeSampleData failed with invalid args.", e);
                        }
                    }
                }

                codec.releaseOutputBuffer(index, /* render= */ false);

                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    mEosReceivedFromEncoder.set(true);
                    if (mStopInProgress.get() || !mIsRunning.get()) {
                        handleStopAndReleaseInternal();
                    } else {
                        Log.w(TAG, "EOS received from encoder unexpectedly while still running.");
                        mHandler.post(FrameRecorder.this::handleStopAndReleaseInternal);
                    }
                }
            } catch (IllegalStateException e) {
                Log.e(TAG, "IllegalStateException in onOutputBufferAvailable.", e);
                mHandler.post(FrameRecorder.this::handleStopAndReleaseInternal);
            } catch (Exception e) { // Catch any other unexpected errors
                Log.e(TAG, "Unexpected error in onOutputBufferAvailable", e);
                mHandler.post(FrameRecorder.this::handleStopAndReleaseInternal);
            } finally {
                mLock.unlock();
            }
        }

        @Override
        public void onError(@NonNull MediaCodec codec, @NonNull MediaCodec.CodecException e) {
            Log.e(TAG, "MediaCodec.Callback onError", e);
            mLock.lock();
            try {
                mIsRunning.set(false);
                mStopInProgress.set(true);
            } finally {
                mLock.unlock();
            }
            mHandler.post(FrameRecorder.this::handleStopAndReleaseInternal);
        }

        @Override
        public void onOutputFormatChanged(@NonNull MediaCodec codec, @NonNull MediaFormat format) {
            mLock.lock();
            try {
                if (!mIsInitialized.get() || mMuxer == null) {
                    mVideoFormat = format;
                    return;
                }

                if (mMuxerStarted.get()) {
                    Log.e(TAG, "Output format changed after muxer started. Current format: "
                            + mVideoFormat + ", New format: " + format);
                    // This is problematic. The best we can do is stop the current segment.
                    // The calling layer (e.g., RecordingOrchestrator) should handle restarting
                    // with a new FrameRecorder.
                    mIsRunning.set(false);
                    mStopInProgress.set(true);
                    mLock.unlock(); // Unlock before posting to handler
                    mHandler.post(FrameRecorder.this::handleStopAndReleaseInternal);
                    mLock.lock(); // Relock
                    return;
                }

                mVideoFormat = format;
                try {
                    mTrackIndex = mMuxer.addTrack(mVideoFormat);
                    mMuxer.start();
                    mMuxerStarted.set(true);
                } catch (IllegalStateException | IllegalArgumentException e) {
                    Log.e(TAG, "Failed to add track or start MediaMuxer with new format.", e);
                    mLock.unlock(); // Unlock before posting to handler
                    mHandler.post(FrameRecorder.this::handleStopAndReleaseInternal);
                    mLock.lock(); // Finally will unlock.
                }
            } finally {
                mLock.unlock();
            }
        }
    };

    public FrameRecorder(File videoFile, int width, int height, int orientationHint,
            int frameRate) {
        this.mVideoFile = videoFile;
        this.mWidth = width;
        this.mHeight = height;
        this.mOrientationHint = orientationHint;
        this.mFrameRate = frameRate;

        mHandlerThread = new HandlerThread("FrameRecorderCodecThread");
        mHandlerThread.start();
        mHandler = new Handler(mHandlerThread.getLooper());
    }

    @Override
    public void rotateFile(File newFile) {
        mHandler.post(() -> {
            mLock.lock();
            try {
                releaseMuxerLocked();

                mVideoFile = newFile;

                if (!setupMuxerLocked()) {
                    Log.e(TAG, "Failed to setup muxer for new file: " + newFile.getName()
                            + ". Stopping recording.");
                    mIsRunning.set(false);
                    mStopInProgress.set(true);
                }
            } finally {
                mLock.unlock();
            }
        });
    }

    private boolean setupCodecAndSurfaceLocked() {
        if (mCodec != null || mCodecInputSurface != null) {
            Log.w(TAG, "Codec already exists. Releasing before setup.");
            releaseCodecAndSurfaceLocked(); // Release existing first
        }
        try {
            MediaFormat desiredFormat =
                    VideoEncoderUtils.getMediaFormat(CODEC, mWidth, mHeight,
                            COLOR_SPACE, BIT_RATE, I_FRAME_S, mFrameRate);
            String codecName = VideoEncoderUtils.getPreferredCodec(CODEC, desiredFormat);
            if (codecName == null) {
                Log.e(TAG, "No suitable codec found for " + CODEC);
                return false;
            }

            mCodec = MediaCodec.createByCodecName(codecName);
            mCodec.setCallback(mCodecCallback, mHandler);
            mCodec.configure(desiredFormat, /* surface= */ null, /* crypto= */ null,
                    MediaCodec.CONFIGURE_FLAG_ENCODE);
            mCodecInputSurface = mCodec.createInputSurface();
            mCodec.start();
            mEosSignaledToEncoder.set(false);
            mEosReceivedFromEncoder.set(false);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "setupCodecAndSurfaceLocked failed", e);
            releaseCodecAndSurfaceLocked();
            return false;
        }
    }

    private boolean setupMuxerLocked() {
        if (mMuxer != null) {
            Log.w(TAG, "setupMuxerLocked called but muxer already exists. Releasing old one.");
            releaseMuxerLocked(); // Ensure old one is gone
        }

        try {
            mMuxer = new MediaMuxer(mVideoFile.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            mMuxer.setOrientationHint(FrameUtils.getDisplayRotationDegrees(mOrientationHint));
            mMuxerStarted.set(false);
            mTrackIndex = -1;

            if (mVideoFormat != null) {
                try {
                    mTrackIndex = mMuxer.addTrack(mVideoFormat);
                    mMuxer.start();
                    mMuxerStarted.set(true);
                } catch (IllegalStateException | IllegalArgumentException e) {
                    Log.e(TAG, "Failed to add track or start MediaMuxer setupMuxerLocked.", e);
                    mMuxerStarted.set(false);
                    mTrackIndex = -1;
                }
            }
            return true;
        } catch (IOException e) {
            Log.e(TAG, "MediaMuxer creation failed for " + mVideoFile.getName(), e);
            mMuxer = null;
            return false;
        }
    }

    private void releaseCodecAndSurfaceLocked() {
        if (mCodec != null) {
            try {
                if (mIsInitialized.get()
                        || mIsRunning.get()
                        || mStopInProgress.get()) {
                    mCodec.stop();
                }
            } catch (IllegalStateException e) {
                Log.w(TAG, "Error stopping codec: ", e);
            }
            try {
                mCodec.release();
            } catch (IllegalStateException e) {
                Log.w(TAG, "Error releasing codec (might be already released)", e);
            }
            mCodec = null;
        }
        if (mCodecInputSurface != null) {
            try {
                mCodecInputSurface.release();
            } catch (Exception e) {
                Log.w(TAG, "Error releasing codec input surface", e);
            }
            mCodecInputSurface = null;
        }

        mVideoFormat = null;
        mEosSignaledToEncoder.set(false);
        mEosReceivedFromEncoder.set(false);
    }

    private void releaseMuxerLocked() {
        if (mMuxer != null) {
            if (mMuxerStarted.get()) {
                try {
                    mMuxer.stop();
                    Log.i(TAG, "MediaMuxer stopped.");
                } catch (IllegalStateException e) {
                    Log.w(TAG, "Failed to stop MediaMuxer: ", e);
                }
            }
            try {
                mMuxer.release();
            } catch (IllegalStateException e) {
                Log.w(TAG, "Failed to release MediaMuxer (might be already released)", e);
            }
            mMuxer = null;
        }
        mMuxerStarted.set(false);
        mTrackIndex = -1;
    }

    /**
     * Centralized method to handle full stop and release, posted to the handler thread.
     */
    private void handleStopAndReleaseInternal() {
        mLock.lock();
        try {
            mIsRunning.set(false);
            mStopInProgress.set(false);
            mIsInitialized.set(false);

            releaseCodecAndSurfaceLocked();
            releaseMuxerLocked();

            quitHandlerThreadLocked();
        } finally {
            mLock.unlock();
        }
    }

    @Override
    public boolean init() {
        mLock.lock();
        try {
            if (mIsInitialized.get()) {
                Log.w(TAG, "Already initialized.");
                return true;
            }
            if (!setupCodecAndSurfaceLocked()) {
                Log.e(TAG, "init() failed: Codec setup failed.");
                mIsInitialized.set(false);
                releaseCodecAndSurfaceLocked();
                quitHandlerThreadLocked();
                return false;
            }
            if (!setupMuxerLocked()) {
                Log.e(TAG, "init() failed: Muxer setup failed.");
                mIsInitialized.set(false);
                releaseCodecAndSurfaceLocked();
                quitHandlerThreadLocked();
                return false;
            }
            mIsInitialized.set(true);
            mStopInProgress.set(false);
            mEosSignaledToEncoder.set(false);
            mEosReceivedFromEncoder.set(false);
            return true;
        } finally {
            mLock.unlock();
        }
    }

    @Override
    public void start() {
        mHandler.post(() -> {
            mLock.lock();
            try {
                if (!mIsInitialized.get()) {
                    Log.e(TAG, "Cannot start recording, not initialized. Call init() first.");
                    return;
                }
                if (mIsRunning.get()) {
                    Log.w(TAG, "start() called but already running.");
                    return;
                }

                // Reset flags for a fresh start/resume
                mStopInProgress.set(false);
                mEosSignaledToEncoder.set(false);
                mEosReceivedFromEncoder.set(false);

                if (mCodec == null) {
                    Log.e(TAG, "Cannot start, codec is null. Please call init().");
                    mIsInitialized.set(false);
                    return;
                }

                if (mMuxer == null) {
                    Log.w(TAG, "Muxer is null on start(), attempting to set it up.");
                    if (!setupMuxerLocked()) {
                        Log.e(TAG, "Failed to setup muxer on start(). Cannot start recording.");
                        mIsInitialized.set(false);
                        releaseCodecAndSurfaceLocked();
                        quitHandlerThreadLocked();
                        return;
                    }
                }

                if (mMuxer != null && !mMuxerStarted.get() && mVideoFormat != null
                        && mTrackIndex == -1) {
                    try {
                        mTrackIndex = mMuxer.addTrack(mVideoFormat);
                        mMuxer.start();
                        mMuxerStarted.set(true);
                    } catch (IllegalStateException | IllegalArgumentException e) {
                        Log.e(TAG, "Failed to add track or start MediaMuxer in start().", e);
                        releaseMuxerLocked();
                        mIsInitialized.set(false);
                        releaseCodecAndSurfaceLocked();
                        quitHandlerThreadLocked();
                        return;
                    }
                }

                mIsRunning.set(true);
            } finally {
                mLock.unlock();
            }
        });
    }

    @Override
    public void stop() {
        mLock.lock();
        try {
            if (!mIsInitialized.get() && !mIsRunning.get() && !mStopInProgress.get()) {
                Log.w(TAG, "stop() called but not initialized or already stopped/stopping.");
                // If not initialized, but thread might be alive from a failed init, ensure it's
                // quit.
                if (mHandlerThread.isAlive()) {
                    quitHandlerThreadLocked();
                }
                return;
            }

            if (mStopInProgress.get()) {
                Log.w(TAG, "stop() called but stop is already in progress.");
                return;
            }
            mStopInProgress.set(true);
            mIsRunning.set(false);
        } finally {
            mLock.unlock();
        }

        mHandler.post(() -> {
            mLock.lock();
            try {
                if (mCodec != null && mIsInitialized.get() && !mEosSignaledToEncoder.get()) {
                    try {
                        mCodec.signalEndOfInputStream();
                        mEosSignaledToEncoder.set(true);
                        // Cleanup will happen when BUFFER_FLAG_END_OF_STREAM is received
                    } catch (IllegalStateException e) {
                        Log.e(TAG, "Failed to signal EOS, codec might be in a wrong state.", e);
                        // If EOS signal fails, proceed to direct cleanup.
                        handleStopAndReleaseInternal();
                    }
                } else if (mCodec == null || !mIsInitialized.get()) {
                    Log.w(TAG,
                            "Stop requested, but codec is null or not initialized. Performing "
                                    + "direct cleanup.");
                    handleStopAndReleaseInternal();
                } else if (mEosSignaledToEncoder.get()) {
                    Log.w(TAG,
                            "Stop requested, EOS already signaled. Waiting for EOS from encoder "
                                    + "output.");
                }
            } finally {
                mLock.unlock();
            }
        });
    }

    @Override
    public void cleanup() {
        stop();
        mHandler.post(this::handleStopAndReleaseInternal);
    }

    private void quitHandlerThreadLocked() {
        if (mHandlerThread != null && mHandlerThread.isAlive()) {
            boolean quitResult = mHandlerThread.quitSafely();
            if (!quitResult) {
                mHandlerThread.quit();
            }
        }
    }


    @Override
    public boolean isRunning() {
        return mIsRunning.get() && mIsInitialized.get();
    }
    @Override
    @Nullable
    public Surface getInputSurface() {
        mLock.lock();
        try {
            return mCodecInputSurface;
        } finally {
            mLock.unlock();
        }
    }
}
