package com.android.car.dashcam.source.frame;

import android.hardware.HardwareBuffer;

parcelable SensorFrameDescriptor {
    int mId;
    HardwareBuffer mHardwareBuffer;
    long mTimestampMs;
}