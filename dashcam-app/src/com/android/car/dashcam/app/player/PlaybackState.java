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

package com.android.car.dashcam.app.player;

import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.ERROR;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.FINISHED;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.PAUSED;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.PLAYING;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.READY;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.SEEKING;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.STOPPED;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.UN_INIT;

import androidx.annotation.IntDef;

public class PlaybackState {

    @IntDef(value = {UN_INIT, READY, PLAYING, PAUSED, STOPPED, FINISHED, SEEKING, ERROR})
    public @interface PlaybackMode {
        int UN_INIT = 0;
        int READY = 1;
        int PLAYING = 2;
        int PAUSED = 3;
        int STOPPED = 4;
        int FINISHED = 5;
        int SEEKING = 6;
        int ERROR = -1;

    }
    private final long mStartTimeStampMs;
    private final long mTotalTime;
    private final long mCurrentTime;
    private final @PlaybackMode int mPlaybackMode;

    public PlaybackState() {
        mPlaybackMode = UN_INIT;
        mCurrentTime = -1L;
        mTotalTime = -1L;
        mStartTimeStampMs = -1L;
    }

    public PlaybackState(@PlaybackMode int playbackMode, long currentTime, long totalTime,
            long startTimeStampMs) {
        mPlaybackMode = playbackMode;
        mCurrentTime = currentTime;
        mTotalTime = totalTime;
        mStartTimeStampMs = startTimeStampMs;
    }

    public Long getStartTimeStamp() {
        return mStartTimeStampMs;
    }

    public long getTotalTime() {
        return mTotalTime;
    }

    public long getCurrentTime() {
        return mCurrentTime;
    }

    public int getPlaybackMode() {
        return mPlaybackMode;
    }
}
