package com.android.car.dashcam.recording;

import com.android.car.dashcam.recording.RecordingState;

interface IRecordingStateListener {
    void onStateUpdate(in RecordingState state);
}