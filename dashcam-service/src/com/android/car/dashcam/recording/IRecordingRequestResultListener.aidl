package com.android.car.dashcam.recording;

import com.android.car.dashcam.recording.ErrorStatus;
import com.android.car.dashcam.recording.Recording;

interface IRecordingRequestResultListener {
    void onResult(in Recording recording, in ErrorStatus errorStatus);
}