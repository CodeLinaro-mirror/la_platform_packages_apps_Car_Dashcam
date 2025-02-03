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

package com.android.car.dashcam.sink.data.evaluator;

import com.android.car.dashcam.sink.data.TriggerDesc;

/**
 * Combines leap and peak. When a leap happens over a minimum threshold. e.g. threshold is 20 and
 * leap threshold is 10, this will be triggered with 2 values of 15 and 25 but will not be
 * triggered with value of 5 and 15 since the leap does not happen under the threshold.
 * @param <T> Value type
 */
public class LeapOver<T> extends Evaluator<T> {

    public LeapOver(TriggerDesc triggerDesc) {
        super(triggerDesc);
    }

    @Override
    public boolean evaluateNextValue(T value, Arithmetic<T> reckoner) {
        // TODO figure out how to implement this with a string extra, and a string threshold.
        return false;
    }
}
