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

package com.android.car.dashcam.source;

/** Group of sensors, e.g. SensorManager, PropertyManager */
public interface SensorGroup {
    /**
     * If sensor is already created, returns it, if sensor has not been built yet, it builds and
     * returns it, if sensor group does not have a sensor with that ID, returns null.
     *
     * @param sensorId - ID of sensor
     * @return Sensor if group has it, null if not in group
     */
    SensorSource getOrCreate(long sensorId);

    /**
     * Returns a list of built sensors
     * Does not return a list of all supported Ids, only which Id have been created in getOrCreate.
     */
    long[] getMemberIds();

    /**
     * Returns a list of supported sensor IDs, does not indicate if the sensor has been built in
     * getOrCreate or not.
     *
     * @return array of supported Ids
     */
    long[] getSupportedIds();

    /** Returns the name of the group, e.g. SensorManager, EVS */
    String getSensorGroupName();

    /** Returns the name of the sensor */
    String getSensorName(long id);
}
