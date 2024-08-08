// IRecordingRequest.aidl

package com.android.car.dashcam.recording;

import com.android.car.dashcam.sink.data.TriggerDesc;

/**
 * Request to record a sensor
 */
parcelable RecordingRequest {

    int mCameraType;
    long mSessionId;
    long mTimeStamp;
    List<TriggerDesc> mTriggerList;
    RecordingLength mRecordingLength; // Assuming RecordingLength is also Parcelable
    IRecordingRequestResultListener mRecordingRequestResultListener;
}