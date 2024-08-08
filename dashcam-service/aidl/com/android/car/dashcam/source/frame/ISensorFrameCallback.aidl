package com.android.car.dashcam.source.frame;

import com.android.car.dashcam.source.frame.SensorFrameDescriptor;

/**
 * Frame callback for frame sources
 */
interface ISensorFrameCallback {

    /**
     * Called upon a new stream event
     */
    oneway void onStreamEvent(@FrameEvent int event);

    /**
     * Called when a new frame arrives
     */
    oneway void onNewFrame(in SensorFrameDescriptor buffer);
}

// FrameEvent enum for stream events
enum FrameEvent {
    FRAME_EVENT_NONE = 0,
    FRAME_EVENT_STREAM_STARTED = 1,
    FRAME_EVENT_STREAM_STOPPED = 2,
    FRAME_EVENT_FRAME_DROPPED = 3,
    FRAME_EVENT_TIMEOUT = 4,
    FRAME_EVENT_PARAMETER_CHANGED = 5,
    FRAME_EVENT_PRIMARY_OWNER_CHANGED = 6,
    FRAME_EVENT_OTHER_ERRORS = 7
}

// CarEvsError enum for error statuses
enum CarEvsError {
    ERROR_NONE = 0,
    ERROR_UNAVAILABLE = -1,
    ERROR_BUSY = -2
}