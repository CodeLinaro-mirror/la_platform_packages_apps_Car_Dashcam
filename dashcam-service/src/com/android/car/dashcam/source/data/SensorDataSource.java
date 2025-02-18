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

import com.android.car.dashcam.source.SensorSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Base class for Sensor that generate data */
public abstract class SensorDataSource implements SensorSource {
    List<SensorDataCallback> mSensorDataCallbacks = new ArrayList<>();
    long mSensorId;

    public SensorDataSource(long sensorId) {
        this.mSensorId = sensorId;
    }

    public long getSensorId() {
        return mSensorId;
    }

    /** Add callback */
    public abstract void addSensorDataCallback(SensorDataCallback callback);

    /** Remove callback */
    public abstract void removeSensorDataCallback(SensorDataCallback callback);

    abstract void cleanup();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        return getSensorId() == ((SensorDataSource) o).getSensorId();
    }

    @Override
    public int hashCode() {
        return Objects.hash(getClass(), getSensorId());
    }
}
