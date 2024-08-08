package com.android.car.dashcam.sink.data;

/**
* Describes a Trigger from config
*/
parcelable TriggerDesc {

    String mName;
    String mDescription;
    List<String> mCameraNames;
    String mSensorType;
    String mSensorValueType;
    int mPropertyID;
    String mThresholdType;
    String mThresholdValue;
    String mThresholdExtra;
    long mRecordingLength;
    int mTriggerCooldown;
}