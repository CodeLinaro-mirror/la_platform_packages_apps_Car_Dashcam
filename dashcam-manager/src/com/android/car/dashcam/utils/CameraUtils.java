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

import static com.android.car.dashcam.utils.CameraUtils.CameraPositionName.FRONT;
import static com.android.car.dashcam.utils.CameraUtils.CameraPositionName.LEFT;
import static com.android.car.dashcam.utils.CameraUtils.CameraPositionName.REAR;
import static com.android.car.dashcam.utils.CameraUtils.CameraPositionName.RIGHT;

import androidx.annotation.StringDef;

/** Utils related to Cameras */
public class CameraUtils {
    @StringDef(value = {FRONT, REAR, LEFT, RIGHT})
    public @interface CameraPositionName {
        String FRONT = "front";
        String REAR = "rear";
        String LEFT = "left";
        String RIGHT = "right";
    }
}
