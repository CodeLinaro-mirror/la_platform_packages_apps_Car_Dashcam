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

import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.view.Surface;

import java.io.File;

/**
 * Records frames.
 */
public interface IFrameRecorder {

    int BIT_RATE = 6_000_000;
    int I_FRAME_S = 1;
    String CODEC = MediaFormat.MIMETYPE_VIDEO_AVC;
    int COLOR_SPACE = MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface;

    /**
     * Initializes the recorder.
     * @return Success or fail of initialization.
     */
    boolean init();

    /** Start recording incoming frames */
    void start();

    /** Stop recording incoming frames */
    void stop();

    /**
     * Starts writing to a new file
     */
    void rotateFile(File newFile);

    /**
     * Returns the input surface for the recorder.
     */
    Surface getInputSurface();

    /** Cleanup recorder */
    void cleanup();

    /** Check if recorder is running */
    boolean isRunning();
}
