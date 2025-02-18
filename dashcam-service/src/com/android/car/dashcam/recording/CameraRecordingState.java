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
import java.util.ArrayList;
import java.util.List;

public class CameraRecordingState {
    private final CameraDescription mCameraDescription;
    private long mPreRollLengthMs;
    private FixedSizeCircularList<File> mPrerollQueue;
    private FixedSizeCircularList<File> mCurrentRecordingFiles;
    private File mCurrentFileRecording;
    //TODO: Map this to clientId
    private RecordingState mRecordingState;
    private List<Recording> mActiveRecordings;
    private FrameRecorderSink mRecorderSink;
    private boolean mIsInErrorState;
    private int mRebuildCount;

    public CameraRecordingState(CameraDescription camera,
                                int segments,
                                long preRollLengthMs,
                                RecordingState recordingState,
                                FrameRecorderSink recorderSink) {
        this.mCameraDescription = camera;
        this.mPreRollLengthMs = preRollLengthMs;
        this.mPrerollQueue =  new FixedSizeCircularList<>(segments);
        this.mCurrentRecordingFiles =
                new FixedSizeCircularList<>(segments);
        this.mCurrentFileRecording = null;
        this.mRecordingState = recordingState;
        this.mActiveRecordings = new ArrayList<>();
        this.mRecorderSink = recorderSink;
        this.mIsInErrorState = false;
        this.mRebuildCount = 0;
    }

    public CameraDescription getCameraDescription() {
        return mCameraDescription;
    }

    public long getPreRollLengthMs() {
        return mPreRollLengthMs;
    }

    public void setPreRollLengthMs(long mPreRollLength) {
        this.mPreRollLengthMs = mPreRollLength;
    }

    public FixedSizeCircularList<File> getPrerollQueue() {
        return mPrerollQueue;
    }

    public void setPrerollQueue(FixedSizeCircularList<File> prerollQueue) {
        this.mPrerollQueue = prerollQueue;
    }

    public FixedSizeCircularList<File> getCurrentRecordingFiles() {
        return mCurrentRecordingFiles;
    }

    public void setCurrentRecordingFiles(FixedSizeCircularList<File> mCurrentRecordingFiles) {
        this.mCurrentRecordingFiles = mCurrentRecordingFiles;
    }

    public File getCurrentFileRecording() {
        return mCurrentFileRecording;
    }

    public void setCurrentFileRecording(File currentFileRecording) {
        this.mCurrentFileRecording = currentFileRecording;
    }

    public RecordingState getRecordingState() {
        return mRecordingState;
    }

    public void setRecordingState(RecordingState mRecordingState) {
        this.mRecordingState = mRecordingState;
    }

    @NonNull
    public List<Recording> getActiveRecordings() {
        return mActiveRecordings;
    }

    public void setActiveRecordings(@NonNull List<Recording> mActiveRecordings) {
        this.mActiveRecordings = mActiveRecordings;
    }

    public FrameRecorderSink getRecorderSink() {
        return mRecorderSink;
    }

    public void setRecorderSink(FrameRecorderSink mRecorderSink) {
        this.mRecorderSink = mRecorderSink;
    }

    public boolean isIsInErrorState() {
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
