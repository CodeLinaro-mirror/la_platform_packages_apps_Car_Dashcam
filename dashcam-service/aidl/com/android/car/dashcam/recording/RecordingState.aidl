// IRecordingState.aidl

package com.android.car.dashcam.recording;

import com.android.car.dashcam.sink.data.TriggerDesc;

/**
 * Global State of recording for a camera type. Used by UI to indicate recording state for a camera
 * type.
 */
parcelable RecordingState {
    long mSessionId;
    int mCameraId;
    long mCurrRecordingLength;
    List<TriggerDesc> mTriggers;
    @State int mState;
}

// State enum for recording states
enum State {
    STATE_UNAVAILABLE = -1,
    STATE_READY = 0,
    STATE_ACCESSED = 1,
    STATE_RECORDING = 3,
    STATE_FINISHED = 4,
    STATE_ERROR = -2
}