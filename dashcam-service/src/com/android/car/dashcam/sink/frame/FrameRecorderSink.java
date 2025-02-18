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

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.android.car.dashcam.source.frame.SensorFrameCallback;
import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.source.frame.SensorFrameSource;

import java.io.File;

/**
 * Takes frames from frame source and hands to frame sink to be recorded.
 */
public class FrameRecorderSink extends FrameSink {
    public static final String TAG = FrameRecorderSink.class.getSimpleName();
    private final boolean mIsNative;
    private IFrameRecorder mFrameRecorder;
    SensorFrameCallback mSensorFrameCallback;
    public FrameRecorderSink(SensorFrameSource sensorFrameSource,
            FrameReleaseCallback frameReleaseCallback, File videoFile, boolean nativeRecorder) {
        super(sensorFrameSource, frameReleaseCallback);
        this.mIsNative = nativeRecorder;
        this.mFrameRecorder = mIsNative
                ? new FrameRecorderNative(videoFile)
                : new FrameRecorder(videoFile);

        mSensorFrameCallback = new SensorFrameCallback() {
            @Override
            public void onStreamEvent(int event) {
                switch (event) {
                    case SensorFrameCallback.FRAME_EVENT_STREAM_STOPPED:
                    case SensorFrameCallback.FRAME_EVENT_OTHER_ERRORS:
                        Log.e(TAG, "FRAME_EVENT_STREAM_STOPPED | FRAME_EVENT_OTHER_ERRORS");
                        stop();
                        break;
                    case SensorFrameCallback.FRAME_EVENT_STREAM_STARTED:
                        Log.v(TAG, "FRAME_EVENT_STREAM_STARTED");
                        break;
                    case FRAME_EVENT_FRAME_DROPPED:
                        Log.w(TAG, "FRAME_EVENT_FRAME_DROPPED");
                        // We need to restart
                        mSensorFrameSource.start();
                        break;
                    case FRAME_EVENT_TIMEOUT:
                        Log.w(TAG, "FRAME_EVENT_TIMEOUT");
                        break;
                }
            }

            @Override
            public void onNewFrame(SensorFrameDescriptor buffer) {
                mFrameRecorder.onNewFrame(buffer);
            }
        };
    }

    /**
     * Change the file where new frames are saved
     */
    public void updateFile(File file) {
        IFrameRecorder prevFrameRecorder = mFrameRecorder;
        // Send EOS.
        prevFrameRecorder.stop();
        // Give for time for EOS cleanup after stopping.
        new Handler(Looper.getMainLooper()).postDelayed(prevFrameRecorder::cleanup, 500);

        this.mFrameRecorder = mIsNative
                ? new FrameRecorderNative(file)
                : new FrameRecorder(file);
        mFrameRecorder.start();
    }

    @Override
    public boolean isRunning() {
        return mSensorFrameSource.mStatus == SensorFrameSource.PLAYING
                && mFrameRecorder.isRunning();
    }

    @Override
    public void start() {
        mSensorFrameSource.addFrameCallback(mSensorFrameCallback);

        mFrameRecorder.start();
        mSensorFrameSource.start();
    }

    @Override
    public void stop() {
        mFrameRecorder.stop();
        mSensorFrameSource.removeFrameCallback(mSensorFrameCallback);
    }

    @Override
    public void resume() {
        mFrameRecorder.start();
    }

    @Override
    public void cleanup() {
        mFrameRecorder.cleanup();
    }

    @Override
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        mFrameRecorder.captureThumbnail(thumbnailCallback);
    }
}
