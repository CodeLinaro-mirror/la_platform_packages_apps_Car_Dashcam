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
 *  When value jumps a delta threshold between readings.
 * @param <T> Value type
 */
public class Leap<T> extends Evaluator<T> {
    T mPrevious;

    public Leap(TriggerDesc triggerDesc) {
        super(triggerDesc);
    }

    @Override
    public boolean evaluateNextValue(T value, Arithmetic<T> reckoner) {
        if (mPrevious == null) {
            mPrevious = value;
            return false;
        }

        boolean shouldTrigger = reckoner.compareAbsolute(reckoner.subtract(mPrevious, value),
                mTriggerDesc.getThresholdValue()) >= 1;

        mPrevious = value;

        return shouldTrigger;
    }
}
