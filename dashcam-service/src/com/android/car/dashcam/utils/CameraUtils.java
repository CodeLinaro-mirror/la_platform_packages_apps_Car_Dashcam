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
public class CameraUtils {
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

    /** Converts EVS name to ID */
    public static int convertToEVSServiceType(String type) {
        switch (type) {
            case "REARVIEW":
                return SERVICE_TYPE_REARVIEW;
            case "SURROUNDVIEW":
                return SERVICE_TYPE_SURROUNDVIEW;
            case "FRONTVIEW":
                return SERVICE_TYPE_FRONTVIEW;
            case "LEFTVIEW":
                return SERVICE_TYPE_LEFTVIEW;
            case "RIGHTVIEW":
                return SERVICE_TYPE_RIGHTVIEW;
            case "DRIVERVIEW":
                return SERVICE_TYPE_DRIVERVIEW;
            case "FRONT_PASSENGERSVIEW":
                return SERVICE_TYPE_FRONT_PASSENGERSVIEW;
            case "REAR_PASSENGERSVIEW":
                return SERVICE_TYPE_REAR_PASSENGERSVIEW;
            default:
                return SERVICE_TYPE_USER_DEFINED;
        }
    }

    /** Converts EVS ID to name */
    public static String convertToEvsString(@CarEvsServiceType int type) {
        switch (type) {
            case SERVICE_TYPE_REARVIEW:
                return "REARVIEW";
            case SERVICE_TYPE_SURROUNDVIEW:
                return "SURROUNDVIEW";
            case SERVICE_TYPE_FRONTVIEW:
                return "FRONTVIEW";
            case SERVICE_TYPE_LEFTVIEW:
                return "LEFTVIEW";
            case SERVICE_TYPE_RIGHTVIEW:
                return "RIGHTVIEW";
            case SERVICE_TYPE_DRIVERVIEW:
                return "DRIVERVIEW";
            case SERVICE_TYPE_FRONT_PASSENGERSVIEW:
                return "FRONT_PASSENGERVIEW";
            case SERVICE_TYPE_REAR_PASSENGERSVIEW:
                return "REAR_PASSENGERVIEW";
            case SERVICE_TYPE_USER_DEFINED:
                return "USER_DEFINED";
            default:
                return "Unknown type= " + type; // Note the corrected string concatenation
        }
    }
}
