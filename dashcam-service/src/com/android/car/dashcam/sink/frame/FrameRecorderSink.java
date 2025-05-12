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

import android.view.Surface;

import com.android.car.dashcam.source.ThumbnailCallback;
import com.android.car.dashcam.source.frame.SensorFrameSource;

import java.io.File;

/**
 * Takes frames from frame source and hands to frame sink to be recorded.
 */
public class FrameRecorderSink extends FrameSink {
    public static final String TAG = FrameRecorderSink.class.getSimpleName();
    private File mFile;
    private IFrameRecorder mFrameRecorder;
    private Surface mSurface;

    public FrameRecorderSink(SensorFrameSource sensorFrameSource, File videoFile, int frameRate) {
        super(sensorFrameSource, frameRate);
        mFile = videoFile;
        setupRecorder(mFile);
    }

    private void setupRecorder(File videoFile) {
        int[] resolution = mSensorFrameSource.getResolution();
        int orientationHint = mSensorFrameSource.getOrientation();
        mFrameRecorder = new FrameRecorder(videoFile, resolution[0], resolution[1],
                orientationHint, mFrameRate);
        mFrameRecorder.init();
        mSurface = mFrameRecorder.getInputSurface();
        mSensorFrameSource.addSurface(mSurface);
    }

    /**
     * Change the file where new frames are saved, returns the previous file
     */
    public File updateFile(File videoFile) {
        File prevFile = mFile;
        mFile = videoFile;
        mFrameRecorder.rotateFile(mFile);
        return prevFile;
    }

    @Override
    public boolean isRunning() {
        return mSensorFrameSource.isRunning();
    }

    @Override
    public void start() {
        mSensorFrameSource.start();
        mFrameRecorder.start();
    }

    @Override
    public void stop() {
        mSensorFrameSource.removeSurface(mSurface);
        mFrameRecorder.stop();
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
        mSensorFrameSource.captureThumbnail(thumbnailCallback);
    }
}
