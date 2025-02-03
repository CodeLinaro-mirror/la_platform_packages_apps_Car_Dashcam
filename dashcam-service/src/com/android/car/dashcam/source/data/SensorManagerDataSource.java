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

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/** Data source for a SensorManager sensor */
public class SensorManagerDataSource extends SensorDataSource implements SensorEventListener {
    SensorManager mSensorManager;
    Sensor mSensor;

    public SensorManagerDataSource(SensorManager sensorManager, long sensorId) {
        super((int) sensorId);
        this.mSensorManager = sensorManager;
        mSensor = sensorManager.getDefaultSensor((int) sensorId, true);
        Log.v("SensorManagerDataSource", "mSensor: " + mSensor);
        mSensorManager.registerListener(this, mSensor, SensorManager.SENSOR_DELAY_UI);
    }

    @Override
    public void addSensorDataCallback(SensorDataCallback callback) {
        this.mSensorDataCallbacks.add(callback);
    }

    @Override
    public void removeSensorDataCallback(SensorDataCallback callback) {
        this.mSensorDataCallbacks.remove(callback);
    }

    @Override
    void cleanup() {
        mSensorManager.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        // We need to convert float[] to List<Float> for NumberArrayArithmetic.
        float[] eventValues = event.values;
        List<Float> floatValues = new ArrayList<>();
        for (float value : eventValues) {
            floatValues.add(value);
        }
        mSensorDataCallbacks.forEach(callback -> callback.onNextValue(floatValues));
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
