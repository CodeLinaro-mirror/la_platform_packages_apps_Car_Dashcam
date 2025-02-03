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

package com.android.car.dashcam.sink.data;

import androidx.annotation.NonNull;

import com.android.car.dashcam.sink.SensorSink;
import com.android.car.dashcam.sink.data.evaluator.Arithmetic;
import com.android.car.dashcam.sink.data.evaluator.Evaluator;
import com.android.car.dashcam.source.SensorSource;
import com.android.car.dashcam.source.data.SensorDataSource;

/**
 * Base class for Data Sensor triggers
 * @param <T> value type
 */
public abstract class Trigger<T> implements SensorSink {

    public final long mTriggerCooldown;
    protected final TriggerDesc mTriggerDesc;
    @NonNull
    protected final TriggerDispatcher mTriggerDispatcher;
    @NonNull
    protected final SensorDataSource mSensorDataSource;
    @NonNull
    protected final Evaluator<T> mEvaluator;
    @NonNull
    protected final Arithmetic<T> mReckoner;
    long mLastTriggerTimeStamp = -1;
    private final String mClientId;

    public Trigger(String clientId, TriggerDesc triggerDesc,
            @NonNull TriggerDispatcher triggerDispatcher,
            @NonNull SensorDataSource sensorDataSource, @NonNull Evaluator<T> evaluator,
            @NonNull Arithmetic<T> mReckoner) {
        this.mClientId = clientId;
        this.mTriggerDesc = triggerDesc;
        this.mTriggerCooldown = triggerDesc.getTriggerCooldown();
        this.mTriggerDispatcher = triggerDispatcher;
        this.mSensorDataSource = sensorDataSource;
        this.mEvaluator = evaluator;
        this.mReckoner = mReckoner;
    }

    public String getClientId() {
        return mClientId;
    }

    @NonNull
    public Evaluator<T> getEvaluator() {
        return mEvaluator;
    }

    @NonNull
    public Arithmetic<T> getReckoner() {
        return mReckoner;
    }

    @NonNull
    public TriggerDesc getTriggerDesc() {
        return mTriggerDesc;
    }

    public SensorSource getSource() {
        return mSensorDataSource;
    }

    public long getLastTriggerTimeStamp() {
        return mLastTriggerTimeStamp;
    }

    public void setLastTriggerTimeStamp(long now) {
        this.mLastTriggerTimeStamp = now;
    }

    /** Starts listening to data source */
    public abstract void start();

    /** Stops listening to data source */
    public abstract void stop();

    @Override
    public String toString() {
        return "Trigger{" + "mTriggerDesc=" + mTriggerDesc.toString() + '}';
    }
}
