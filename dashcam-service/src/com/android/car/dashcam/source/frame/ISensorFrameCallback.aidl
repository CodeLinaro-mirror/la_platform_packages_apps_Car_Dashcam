package com.android.car.dashcam.source.frame;

import com.android.car.dashcam.source.frame.SensorFrameDescriptor;

interface ISensorFrameCallback {
    /**
     * Called upon a new EVS stream event
     */
    void onStreamEvent(int event);

    /**
     * Called when a new EVS frame arrives
     */
    void onNewFrame(in SensorFrameDescriptor buffer);
}