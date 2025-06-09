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

import android.util.Log;

/** Group of sensors, e.g. SensorManager, PropertyManager */
public interface SensorGroup {
    String DELINEATOR = ":";
    /**
     * If sensor is already created, returns it, if sensor has not been built yet, it builds and
     * returns it, if sensor group does not have a sensor with that ID, returns null.
     *
     * @param sensorId - ID of sensor
     * @return Sensor if group has it, null if not in group
     */
    SensorSource getOrCreate(String sensorId);

    /**
     * Returns a list of built sensors
     * Does not return a list of all supported Ids, only which Id have been created in getOrCreate.
     */
    String[] getMemberIds();

    /**
     * Returns a list of supported sensor IDs, does not indicate if the sensor has been built in
     * getOrCreate or not.
     *
     * @return array of supported Ids
     */
    String[] getSupportedIds();

    /** Returns the name of the group, e.g. Sensor Manager, EVS */
    String getSensorGroupName();

    /** Returns the name of the sensor */
    String getSensorName(String id);

    /** Returns the sensor groups sensor Id prefix. Example: EVS ID -> "evs:1234" , prefix "evs" */
    String getPrefix();

    /**
     * Parses the numerical Id from the sensorId. Example SensorId {@code "evs:0"} will return "0"
     */
    default int parseId(String sensorId) {
        return Integer.parseInt(sensorId.split(DELINEATOR)[1]);
    }

    /**
     * Parses the sensor source from the sensorId.
     * Example SensorId {@code "evs:0"} will return "evs"
     */
    default String parseSource(String sensorId) {
        return sensorId.split(DELINEATOR)[0];
    }

    /**
     * Builds unique ID of sensor using source {@link SensorGroup#getPrefix()} and sensor Id.
     *  <p>
     *      SensorId is in the format of [source]:[sourceId]. For example EVS camera 0 would be
     *      {@code "evs:0"}. VHAL property Id 55555 would be {@code "vhal:55555"}
     *  </p>
     *  <p>
     *      This prevents collisions when 2 sensor groups have overlapping Ids.
     *      Example: EVS:0 and Camera2:0 would have collisions without a unique prefix or some
     *      encoding strategy. Unique prefix is easier to debug and less error prone than encoding.
     *  </p>
     */
    default String buildSensorId(String id) {
        return getPrefix() + DELINEATOR + id;
    }

    /** Returns whether the SensorGroup can handle the sensorId. Checks prefix */
    default boolean canHandleSensorId(String sensorId) {
        return getPrefix().equalsIgnoreCase(parseSource(sensorId));
    }
}
