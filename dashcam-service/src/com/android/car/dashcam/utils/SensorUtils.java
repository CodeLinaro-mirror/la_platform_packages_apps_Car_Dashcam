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

import com.android.car.dashcam.source.SensorGroup;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** Utils for Sensors */
public class SensorUtils {
    /**
     * Searches for Sensor group for a sensor ID
     *
     * <p>{@link SensorGroup#getMemberIds()}.
     */
    public static Optional<SensorGroup> getSensorGroupForId(
            long sensorId, List<SensorGroup> groups) {
        return groups.stream()
                .filter(sensor -> Arrays.stream(sensor.getSupportedIds())
                        .anyMatch(id -> id == sensorId))
                .findFirst();
    }
}
