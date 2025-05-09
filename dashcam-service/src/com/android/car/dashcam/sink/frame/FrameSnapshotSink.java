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

import com.android.car.dashcam.source.ThumbnailCallback;
import com.android.car.dashcam.source.frame.SensorFrameSource;

public class FrameSnapshotSink extends FrameSink {

    public static final String TAG = FrameSnapshotSink.class.getSimpleName();

    public FrameSnapshotSink(SensorFrameSource sensorFrameSource) {
        super(sensorFrameSource, INVALID_FRAME_RATE);
    }

    @Override
    public boolean isRunning() {
        return true;
    }

    @Override
    public void start() {

    }

    @Override
    public void stop() {

    }

    @Override
    public void resume() {
    }

    @Override
    public void cleanup() {
    }

    @Override
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        mSensorFrameSource.captureThumbnail(thumbnailCallback);
    }
}
