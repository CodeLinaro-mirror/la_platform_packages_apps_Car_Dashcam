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

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorManager;

import com.android.car.dashcam.source.SensorSource;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/** Data source group for SensorManager sensors */
public class SensorManagerDataGroup extends SensorDataGroup {
    Context mContext;
    SensorManager mSensorManager;

    ConcurrentHashMap<Long, SensorDataSource> mSensorIdToSourceMap = new ConcurrentHashMap<>();

    public SensorManagerDataGroup(Context context) {
        mContext = context;
        mSensorManager = context.getSystemService(SensorManager.class);
    }

    @Override
    public SensorSource getOrCreate(long sensorId) {

        SensorDataSource sensorDataProducer = mSensorIdToSourceMap.get(sensorId);

        if (sensorDataProducer == null) {
            sensorDataProducer = new SensorManagerDataSource(mSensorManager, sensorId);
            mSensorIdToSourceMap.put(sensorId, sensorDataProducer);
        }

        return sensorDataProducer;
    }

    @Override
    public long[] getMemberIds() {
        return mSensorIdToSourceMap.keySet().stream()
                .mapToLong(Long::longValue)
                .toArray();
    }

    @Override
    public long[] getSupportedIds() {
        List<Sensor> deviceSensors = mSensorManager.getSensorList(Sensor.TYPE_ALL);
        return deviceSensors.stream()
                .mapToLong(Sensor::getType)
                .toArray();
    }

    @Override
    public String getSensorGroupName() {
        return "SensorManager";
    }

    @Override
    public String getSensorName(long id) {
        return mSensorManager.getDefaultSensor((int) id).getName();
    }
}
