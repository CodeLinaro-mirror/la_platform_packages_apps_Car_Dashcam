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
import android.os.Handler;
import android.util.Log;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/** Data source for a SensorManager sensor */
public class SensorManagerDataSource extends SensorDataSource<List<Float>>
        implements SensorEventListener {

    private static final String TAG = SensorManagerDataSource.class.getSimpleName();

    private final SensorManager mSensorManager;
    private final Sensor mSensor;
    private boolean mIsRegistered = false;

    /**
     * Creates a data source for a specific hardware sensor.
     *
     * @param sensorManager System SensorManager instance. Cannot be null.
     * @param sensorType    The Sensor.TYPE_* constant for the desired sensor.
     * @param handler       The Handler for the thread where onSensorChanged events should be
     *                      delivered. Cannot be null.
     */
    public SensorManagerDataSource(@NonNull SensorManager sensorManager, int sensorType,
            @NonNull Handler handler) {
        super(sensorType); // Pass sensorType as the ID
        this.mSensorManager = sensorManager;

        // Get the default sensor for the requested type
        // Using wakeUp=false (default) is usually fine for continuous data like IMU
        mSensor = sensorManager.getDefaultSensor(sensorType);
        Log.i(TAG, "SensorManagerDataSource created for type " + sensorType + ". Sensor found: " + (
                mSensor != null ? mSensor.getName() : "NULL"));

        if (mSensor != null) {
            // Register the listener to receive events on the specified handler thread
            mIsRegistered = mSensorManager.registerListener(
                    this,
                    mSensor,
                    SensorManager.SENSOR_DELAY_GAME,
                    handler
            );

            if (!mIsRegistered) {
                Log.e(TAG, "FAILED to register listener for sensor: " + mSensor.getName());
            }
        } else {
            Log.e(TAG, "Could not find default sensor for type: " + sensorType);
            // When isRunning for data source is set up, we can use this to say false
        }
    }

    @Override
    public void addSensorDataCallback(SensorDataCallback<List<Float>> callback) {
        if (callback != null) {
            this.mSensorDataCallbacks.add(callback);
        }
    }

    @Override
    public void removeSensorDataCallback(SensorDataCallback<List<Float>> callback) {
        if (callback != null) {
            this.mSensorDataCallbacks.remove(callback);
        }
    }

    @Override
    public void cleanup() {
        if (mSensorManager != null && mSensor != null && mIsRegistered) {
            Log.i(TAG, "Unregistering listener for sensor: " + mSensor.getName());
            mSensorManager.unregisterListener(this, mSensor);
            mIsRegistered = false;
        }
        this.mSensorDataCallbacks.clear();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.values == null) {
            Log.w(TAG, "Received null event or values in onSensorChanged");
            return;
        }

        // Basic check if event is from the expected sensor
        if (mSensor != null && event.sensor.getType() != mSensor.getType()) {
            Log.w(TAG, "Received event from unexpected sensor type: " + event.sensor.getType());
            return;
        }

        // Convert float[] to List<Float>
        // Creating new list each time. Could optimize with pooling/reuse if performance critical.
        float[] eventValues = event.values;
        List<Float> floatList = new ArrayList<>(eventValues.length);
        for (float value : eventValues) {
            floatList.add(value); // Autoboxing
        }
        if (mSensorDataCallbacks.isEmpty()) {
            return;
        }

        for (SensorDataCallback<List<Float>> callback : mSensorDataCallbacks) {
            try {
                callback.onNextValue(floatList);
            } catch (Exception e) {
                Log.e(TAG, "SensorDataCallback " + callback.getClass().getSimpleName()
                                + " failed", e);
                mSensorDataCallbacks.remove(callback);
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        Log.d(TAG, "onAccuracyChanged for sensor: " + sensor.getName() + ", accuracy: " + accuracy);
    }
}
