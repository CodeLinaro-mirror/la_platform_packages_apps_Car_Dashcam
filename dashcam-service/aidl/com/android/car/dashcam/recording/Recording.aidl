// ICompletedRecording.aidl

package com.android.car.dashcam.recording;

import com.android.car.dashcam.sink.data.TriggerDesc;
import android.location.Location;

/**
* Metadata for a completed recording
*/
parcelable Recording {
    long mSessionId;
    RecordingMetaData mRecordingMetaData;
    List<TriggerDesc> mTriggerDescs;
    Location mLocation;
    long mTimestamp;
}