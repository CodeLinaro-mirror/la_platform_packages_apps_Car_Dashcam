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

import android.car.hardware.CarPropertyValue;
import android.car.hardware.property.CarPropertyManager;

/** Data source for a VHAL sensor */
public class VHALSensorDataSource<T> extends SensorDataSource<T> {
    CarPropertyManager mCarPropertyManager;

    CarPropertyManager.CarPropertyEventCallback mCallback =
            new CarPropertyManager.CarPropertyEventCallback() {
                @Override
                public void onChangeEvent(CarPropertyValue value) {
                    if (value.getStatus() != CarPropertyValue.STATUS_AVAILABLE) return;
                    mSensorDataCallbacks.forEach(it -> it.onNextValue((T)value.getValue()));
                }

                @Override
                public void onErrorEvent(int propertyId, int zone) {
                    // Handle errors
                }
            };

    public VHALSensorDataSource(CarPropertyManager carPropertyManager, int propertyId,
            float sampleRate) {
        super(propertyId);
        mCarPropertyManager = carPropertyManager;
        mCarPropertyManager.registerCallback(mCallback, propertyId, sampleRate);
    }

    @Override
    public void addSensorDataCallback(SensorDataCallback<T> callback) {
        this.mSensorDataCallbacks.add(callback);
    }

    @Override
    public void removeSensorDataCallback(SensorDataCallback<T> callback) {
        this.mSensorDataCallbacks.remove(callback);
    }

    @Override
    void cleanup() {
        this.mCarPropertyManager.unregisterCallback(mCallback);
        this.mSensorDataCallbacks.clear();
    }
}
