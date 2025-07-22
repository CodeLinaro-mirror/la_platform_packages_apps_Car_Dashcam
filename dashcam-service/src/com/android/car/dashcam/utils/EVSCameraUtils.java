/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.car.dashcam.utils;

import androidx.annotation.IntDef;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** Utils related to Cameras */
public class EVSCameraUtils {

    /** This is a default Stream event type. */
    public static final int FRAME_EVENT_NONE = 0;

    /** Stream event to notify a video stream has been started. */
    public static final int FRAME_EVENT_STREAM_STARTED = 1;

    /** Stream event to notify a video stream has been stopped. */
    public static final int FRAME_EVENT_STREAM_STOPPED = 2;

    /** Stream event to notify that a video stream is dropped. */
    public static final int FRAME_EVENT_FRAME_DROPPED = 3;

    /** Stream event occurs when a timer for a new frame's arrival is expired. */
    public static final int FRAME_EVENT_TIMEOUT = 4;

    /** Stream event occurs when a camera parameter is changed. */
    public static final int FRAME_EVENT_PARAMETER_CHANGED = 5;

    /** Stream event to notify the primary owner has been changed. */
    public static final int FRAME_EVENT_PRIMARY_OWNER_CHANGED = 6;

    /** Other Stream errors */
    public static final int FRAME_EVENT_OTHER_ERRORS = 7;
    /** Status to tell that a request is successfully processed. */
    public static final int ERROR_NONE = 0;
    /** Status to tell a requested service is not available. */
    public static final int ERROR_UNAVAILABLE = -1;
    /** Status to tell CarEvsService is busy to serve the privileged client. */
    public static final int ERROR_BUSY = -2;

    @IntDef(value = {FRAME_EVENT_NONE, FRAME_EVENT_STREAM_STARTED, FRAME_EVENT_STREAM_STOPPED,
            FRAME_EVENT_FRAME_DROPPED, FRAME_EVENT_TIMEOUT, FRAME_EVENT_PARAMETER_CHANGED,
            FRAME_EVENT_PRIMARY_OWNER_CHANGED, FRAME_EVENT_OTHER_ERRORS})
    @Retention(RetentionPolicy.SOURCE)
    public @interface FrameEvent {
    }

    @IntDef(value = {ERROR_NONE, ERROR_UNAVAILABLE, ERROR_BUSY})
    @Retention(RetentionPolicy.SOURCE)
    public @interface CarEvsError {
    }

    /** Service type to represent the rearview camera service. */
    public static final int SERVICE_TYPE_REARVIEW = 0;

    /** Service type to represent the surround view service. */
    public static final int SERVICE_TYPE_SURROUNDVIEW = 1;

    /** Service type to represent the front exterior view camera service. */
    public static final int SERVICE_TYPE_FRONTVIEW = 2;

    /**
     * Service type to represent the left exterior view camera service such as the virtual side
     * mirror.
     */
    public static final int SERVICE_TYPE_LEFTVIEW = 3;

    /**
     * Service type to represent the right exterior view camera service such as the virtual side
     * mirror.
     */
    public static final int SERVICE_TYPE_RIGHTVIEW = 4;

    /** Service type to represent the camera service that captures the scene with the driver. */
    public static final int SERVICE_TYPE_DRIVERVIEW = 5;

    /**
     * Service type to represent the camera service that captures the scene with the front-seat
     * passengers.
     */
    public static final int SERVICE_TYPE_FRONT_PASSENGERSVIEW = 6;

    /**
     * Service type to represent the camera service that captures the scene with the rear-seat
     * passengers.
     */
    public static final int SERVICE_TYPE_REAR_PASSENGERSVIEW = 7;

    /** Service type to represent the camera service that captures the scene the user defines. */
    public static final int SERVICE_TYPE_USER_DEFINED = 1000;

    /** Camera types for EVS */
    @IntDef(value = {SERVICE_TYPE_REARVIEW, SERVICE_TYPE_SURROUNDVIEW, SERVICE_TYPE_FRONTVIEW,
            SERVICE_TYPE_LEFTVIEW, SERVICE_TYPE_RIGHTVIEW, SERVICE_TYPE_DRIVERVIEW,
            SERVICE_TYPE_FRONT_PASSENGERSVIEW, SERVICE_TYPE_REAR_PASSENGERSVIEW,
            SERVICE_TYPE_USER_DEFINED})
    @Retention(RetentionPolicy.SOURCE)
    public @interface CarEvsServiceType {
    }

    /** Converts EVS ID to name */
    public static String convertToEvsString(@CarEvsServiceType int type) {
        return switch (type) {
            case SERVICE_TYPE_REARVIEW -> "Rear view";
            case SERVICE_TYPE_SURROUNDVIEW -> "Surround view";
            case SERVICE_TYPE_FRONTVIEW -> "Front view";
            case SERVICE_TYPE_LEFTVIEW -> "Left view";
            case SERVICE_TYPE_RIGHTVIEW -> "Right view";
            case SERVICE_TYPE_DRIVERVIEW -> "Driver view";
            case SERVICE_TYPE_FRONT_PASSENGERSVIEW -> "Front passenger view";
            case SERVICE_TYPE_REAR_PASSENGERSVIEW -> "Rear passenger view";
            case SERVICE_TYPE_USER_DEFINED -> "User defined";
            default -> "Unknown type " + type;
        };
    }
}
