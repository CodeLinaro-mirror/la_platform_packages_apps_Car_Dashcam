// IRecordingMetaData.aidl

package com.android.car.dashcam.recording;

import com.android.car.dashcam.sink.data.TriggerDesc;

/**
 * Meta data for a sensor recording
 */
parcelable RecordingMetaData {

    long mSessionId;
    int mCameraType;
    String mThumbnail;
    String mM3U8File;
    long mRecordingTriggerTimeStamp;
    String mResolution;
    long mSegmentDuration;
    int mBitrate;
    String mEncoding;
    TriggerDesc mTriggerDesc;
}