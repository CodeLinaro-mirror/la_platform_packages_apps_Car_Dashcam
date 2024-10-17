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

import android.os.RemoteException;
import android.util.Log;

import androidx.annotation.NonNull;

import com.android.car.dashcam.recording.ErrorStatus;
import com.android.car.dashcam.sink.data.evaluator.Arithmetic;
import com.android.car.dashcam.sink.data.evaluator.Evaluator;
import com.android.car.dashcam.source.data.SensorDataCallback;
import com.android.car.dashcam.source.data.SensorDataSource;

import java.util.Arrays;
import java.util.List;

/**
 * Trigger using SensorManager input.
 * @param <T> input type
 */
public class SensorManagerTrigger<T extends Number> extends Trigger<List<T>> implements
        SensorDataCallback<List<T>> {
    private static final String TAG = SensorManagerTrigger.class.getSimpleName();

    public SensorManagerTrigger(String client, @NonNull TriggerDesc triggerDesc,
            @NonNull TriggerDispatcher triggerDispatcher,
            @NonNull SensorDataSource sensorDataSource, @NonNull Evaluator<List<T>> evaluator,
            @NonNull Arithmetic<List<T>> mReckoner) {
        super(client, triggerDesc, triggerDispatcher, sensorDataSource, evaluator, mReckoner);
    }

    @Override
    public void start() {
        mSensorDataSource.addSensorDataCallback(this);
    }

    @Override
    public void stop() {
        mSensorDataSource.removeSensorDataCallback(this);
    }

    @Override
    public void onNextValue(List<T> value) {
        if (getEvaluator().evaluateNextValue(value, mReckoner)) {
            try {
                long[] results = mTriggerDispatcher.dispatch(this);
                if (Arrays.stream(results).anyMatch(it -> it == ErrorStatus.INVALID_SERVICE
                        || it == ErrorStatus.RECORDING)) {
                    Log.v(TAG, "SensorManager recording failed: " + Arrays.toString(results));
                }
            } catch (RemoteException e) {
                Log.e(TAG, "failed to dispatch: " + e.getMessage());
            }
        }
    }
}
