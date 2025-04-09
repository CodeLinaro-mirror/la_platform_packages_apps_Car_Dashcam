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
import android.os.Handler;

import com.android.car.dashcam.source.SensorSource;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** Data source group for SensorManager sensors */
public class SensorManagerDataGroup extends SensorDataGroup {
    private final static String PREFIX = "sensor_manager";
    Context mContext;
    SensorManager mSensorManager;
    ConcurrentHashMap<String, SensorDataSource<List<Float>>> mSensorIdToSourceMap =
            new ConcurrentHashMap<>();

    public SensorManagerDataGroup(Context context) {
        mContext = context;
        mSensorManager = context.getSystemService(SensorManager.class);
    }

    @Override
    public SensorSource getOrCreate(String sensorId) {

        // We assume sensor manager will always use arrays of floats.
        SensorDataSource<List<Float>> sensorDataProducer = mSensorIdToSourceMap.get(sensorId);

        int sensorType = parseId(sensorId);

        if (sensorDataProducer == null) {
            sensorDataProducer = new SensorManagerDataSource(mSensorManager, sensorType,
                    new Handler(mContext.getMainLooper()));
            mSensorIdToSourceMap.put(sensorId, sensorDataProducer);
        }

        return sensorDataProducer;
    }

    @Override
    public String[] getMemberIds() {
        return mSensorIdToSourceMap.keySet().toArray(new String[0]);
    }

    @Override
    public String[] getSupportedIds() {
        List<Sensor> deviceSensors = mSensorManager.getSensorList(Sensor.TYPE_ALL);
        return deviceSensors.stream()
                .map(sensor -> buildSensorId(String.valueOf(sensor.getType())))
                .collect(Collectors.toUnmodifiableList())
                .toArray(new String[0]);
    }

    @Override
    public String getSensorGroupName() {
        return "Sensor Manager";
    }

    @Override
    public String getSensorName(String sensorId) {
        return mSensorManager.getDefaultSensor(parseId(sensorId)).getName();
    }

    @Override
    public String getPrefix() {
        return PREFIX;
    }
}
