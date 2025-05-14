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

package com.android.car.dashcam.recording;

import androidx.annotation.NonNull;

import com.android.car.dashcam.sink.frame.FrameRecorderSink;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.utils.FixedSizeCircularList;

import java.io.File;
import java.util.concurrent.CopyOnWriteArraySet;

public class CameraRecordingState {
    private final CameraDescription mCameraDescription;
    private final FixedSizeCircularList<File> mPrerollQueue;
    /** This is used to maintain a history of files in the case we have several recordings in a
     * row, we won't have a proper pre roll history, so we will dip into this list.
     * TODO: Replace pre roll with this. */
    private final FixedSizeCircularList<File> mCurrentRecordingFiles;
    //TODO: Map this to clientId
    private RecordingState mRecordingState;
    private final CopyOnWriteArraySet<Recording> mActiveRecordings;
    private FrameRecorderSink mRecorderSink;
    private boolean mIsInErrorState;
    private int mRebuildCount;

    public CameraRecordingState(CameraDescription camera,
                                int segments,
                                RecordingState recordingState,
                                FrameRecorderSink recorderSink) {
        this.mCameraDescription = camera;
        this.mPrerollQueue =  new FixedSizeCircularList<>(segments);
        this.mCurrentRecordingFiles =
                new FixedSizeCircularList<>(segments);
        this.mRecordingState = recordingState;
        this.mActiveRecordings = new CopyOnWriteArraySet<>();
        this.mRecorderSink = recorderSink;
        this.mIsInErrorState = false;
        this.mRebuildCount = 0;
    }

    public CameraDescription getCameraDescription() {
        return mCameraDescription;
    }

    public FixedSizeCircularList<File> getPrerollQueue() {
        return mPrerollQueue;
    }


    public FixedSizeCircularList<File> getCurrentRecordingFiles() {
        return mCurrentRecordingFiles;
    }

    public RecordingState getRecordingState() {
        return mRecordingState;
    }

    public void setRecordingState(RecordingState mRecordingState) {
        this.mRecordingState = mRecordingState;
    }

    @NonNull
    public CopyOnWriteArraySet<Recording> getActiveRecordings() {
        return mActiveRecordings;
    }

    public FrameRecorderSink getRecorderSink() {
        return mRecorderSink;
    }

    public void setRecorderSink(FrameRecorderSink mRecorderSink) {
        this.mRecorderSink = mRecorderSink;
    }

    public boolean isInErrorState() {
        return mIsInErrorState;
    }

    public void setIsInErrorState(boolean mIsInErrorState) {
        this.mIsInErrorState = mIsInErrorState;
    }

    public int getRebuildCount() {
        return mRebuildCount;
    }

    public void setRebuildCount(int mRebuildCount) {
        this.mRebuildCount = mRebuildCount;
    }
}
