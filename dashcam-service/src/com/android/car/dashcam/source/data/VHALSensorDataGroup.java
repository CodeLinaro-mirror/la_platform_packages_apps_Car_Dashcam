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
import java.util.stream.Collectors;

/** Data source group for VHAL sensors */
public class VHALSensorDataGroup extends SensorDataGroup {
    private static final String TAG = VHALSensorDataGroup.class.getSimpleName();
    private final static String PREFIX = "vhal";
    private static final int DESIRED_SAMPLE_RATE = 30;
    private final CarPropertyManager mCarPropertyManager;
    ConcurrentHashMap<String, SensorDataSource<?>> mPropertySensorMap = new ConcurrentHashMap<>();

    public VHALSensorDataGroup(Car car) {
        this.mCarPropertyManager = (CarPropertyManager) car.getCarManager(Car.PROPERTY_SERVICE);
    }

    @Override
    public String[] getMemberIds() {
        return mPropertySensorMap.keySet().toArray(new String[0]);
    }

    @Override
    public String[] getSupportedIds() {
        return mCarPropertyManager.getPropertyList().stream()
                .map(CarPropertyConfig::getPropertyId)
                .map(String::valueOf)
                .collect(Collectors.toUnmodifiableList())
                .toArray(new String[0]);
    }

    @Override
    public SensorSource getOrCreate(String sensorId) {
        if (mCarPropertyManager == null) {
            Log.e(TAG, "CarPropertyManager not available, cannot create source for " + sensorId);
            return null;
        }

        int propId = parseId(sensorId);

        SensorDataSource<?> cachedSource = mPropertySensorMap.get(sensorId);
        if (cachedSource != null) {
            return cachedSource;
        }

        CarPropertyConfig<?> config = mCarPropertyManager.getCarPropertyConfig(propId);

        if (config == null) {
            Log.e(TAG, "Property ID not supported or found: " + propId);
            return null;
        }

        //Sample rate of 0 means continuous and we need to query. Not implemented!
        float sampleRate = Math.max(config.getMinSampleRate(), DESIRED_SAMPLE_RATE);
        sampleRate = Math.min(sampleRate, config.getMaxSampleRate());

        Class<?> propertyType = config.getPropertyType();
        SensorDataSource<?> sensorDataProducer =
                getTypedSensor(mCarPropertyManager, propertyType, propId, sampleRate);

        if (sensorDataProducer != null) {
            mPropertySensorMap.put(sensorId, sensorDataProducer);
        }

        return sensorDataProducer;
    }

    private SensorDataSource<?> getTypedSensor(CarPropertyManager carPropertyManager,
            Class<?> propertyType, int propId, float sampleRate) {
        if (propertyType == Float.class) {
            return new VHALSensorDataSource<Float>(carPropertyManager, propId, sampleRate);
        } else if (propertyType == Integer.class) {
            return new VHALSensorDataSource<Integer>(carPropertyManager, propId, sampleRate);
        } else if (propertyType == Boolean.class) {
            return new VHALSensorDataSource<Boolean>(carPropertyManager, propId, sampleRate);
        } else if (propertyType == String.class) {
            return new VHALSensorDataSource<String>(carPropertyManager, propId, sampleRate);
        } else if (propertyType == float[].class) {
            // CarPropertyValue returns primitive array float[], not Float[] wrapper array
            return new VHALSensorDataSource<float[]>(carPropertyManager, propId, sampleRate);
        } else if (propertyType == int[].class) {
            // CarPropertyValue returns primitive array int[], not Integer[] wrapper array
            return new VHALSensorDataSource<int[]>(carPropertyManager, propId, sampleRate);
        } else if (propertyType == Long.class) { // Check for Long
            return new VHALSensorDataSource<Long>(carPropertyManager, propId, sampleRate);
        } else if (propertyType == long[].class) { // Check for long[]
            return new VHALSensorDataSource<long[]>(carPropertyManager, propId, sampleRate);
        } else if (propertyType == byte[].class) { // Check for byte[] (for BYTES type)
            return new VHALSensorDataSource<byte[]>(carPropertyManager, propId, sampleRate);
        } else if (propertyType == Object[].class) { // Handle MIXED type
            Log.w(TAG, "Creating source for MIXED property type (Object[]). "
                    + "Consumers must handle type casting.");
            return new VHALSensorDataSource<Object[]>(carPropertyManager, propId, sampleRate);
        } else {
            Log.e(TAG, "Unsupported VHAL Property Type Class: " + propertyType.getName()
                    + " for propId: " + propId);
            return null; // Don't create a source for unsupported types
        }
    }

    @Override
    public String getSensorGroupName() {
        return "VHAL";
    }

    @Override
    public String getSensorName(String sensorId) {
        return mCarPropertyManager.getCarPropertyConfig(parseId(sensorId)).toString();
    }

    @Override
    public String getPrefix() {
        return PREFIX;
    }
}
