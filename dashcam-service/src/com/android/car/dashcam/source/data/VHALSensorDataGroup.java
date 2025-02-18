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

package com.android.car.dashcam.source.data;

import android.car.Car;
import android.car.hardware.CarPropertyConfig;
import android.car.hardware.property.CarPropertyManager;
import android.util.Log;

import com.android.car.dashcam.source.SensorSource;

import java.util.concurrent.ConcurrentHashMap;

/** Data source group for VHAL sensors */
public class VHALSensorDataGroup extends SensorDataGroup {
    private static final String TAG = "dash-VHALSensorDataGroup";
    private final CarPropertyManager mCarPropertyManager;
    ConcurrentHashMap<Long, SensorDataSource> mPropertySensorMap = new ConcurrentHashMap<>();

    public VHALSensorDataGroup(Car car) {
        this.mCarPropertyManager = (CarPropertyManager) car.getCarManager(Car.PROPERTY_SERVICE);
    }

    @Override
    public long[] getMemberIds() {
        return mPropertySensorMap.keySet().stream().mapToLong(Long::longValue).toArray();
    }

    @Override
    public long[] getSupportedIds() {
        return mCarPropertyManager.getPropertyList().stream().mapToLong(
                CarPropertyConfig::getPropertyId).toArray();
    }

    @Override
    public SensorSource getOrCreate(long sensorId) {
        Log.i(TAG, "getOrCreate: " + sensorId);

        // TODO: Handle case where it is not continuous. This returns 0, in that case and then we
        // need to create a periodic query.
        float sampleRate = mCarPropertyManager.getCarPropertyConfig(
                (int) sensorId).getMaxSampleRate();
        SensorDataSource sensorDataProducer = mPropertySensorMap.get(sensorId);

        if (sensorDataProducer == null) {
            sensorDataProducer = new VHALSensorDataSource(mCarPropertyManager, sensorId,
                    sampleRate);
            mPropertySensorMap.put(sensorId, sensorDataProducer);
        }

        return sensorDataProducer;
    }

    @Override
    public String getSensorGroupName() {
        return "VHAL";
    }

    @Override
    public String getSensorName(long id) {
        return mCarPropertyManager.getCarPropertyConfig((int) id).toString();
    }
}
