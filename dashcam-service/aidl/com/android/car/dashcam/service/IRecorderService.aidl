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

package com.android.car.dashcam.service;

import com.android.car.dashcam.recording.IRecordingStateListener;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingRequest;

interface IRecorderService {
    void startForeground();
    void addRecordingStateListener(in IRecordingStateListener listener);
    void removeRecordingStateListener(in IRecordingStateListener listener);
    //Returns recording session ID, session ID must be unique across user sessions.
    long startRecording(in RecordingRequest recordingRequest);
    long startRecordings(in  List<RecordingRequest> recordingRequest);
    Recording stopRecording(long session);
    List<RecordingRequest> getActiveRecordings();
    List<RecordingMetaData> getRecordings();
    boolean deleteRecording(in Recording recording);
}