// ISegmentMetaData.aidl

package com.android.car.dashcam.recording.playlist;

/**
* Meta data for a HLS segment
*/
parcelable SegmentMetaData {

    String mSegmentFile;
    String mTriggerName;
    long mTriggerTimestamp;
    long mSegmentTimestamp;
    long mDurationMs;
}