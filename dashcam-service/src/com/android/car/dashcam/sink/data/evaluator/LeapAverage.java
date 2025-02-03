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

import java.util.ArrayList;
import java.util.List;

/**
 * When a leap average, i.e. x many values rolling average jumps past a delta threshold. e.g. we
 * have a threshold of 15 and a range of 5. We start with an average of 25, then several values
 * of 50 that take the average to 40. This will trigger as the leap in average is above the
 * threshold.
 * @param <T> Value type
 */
public class LeapAverage<T> extends Evaluator<T> {

    List<T> mValues = new ArrayList<>();
    int mRange;
    Number mPreviousAverage;

    public LeapAverage(TriggerDesc triggerDesc) {
        super(triggerDesc);
        // With average we can add range for the average with the threshold extra.
        try {
            mRange = Integer.parseInt(mTriggerDesc.getThresholdExtra());
        } catch (NumberFormatException exception) {
            mRange = 10;
        }
    }

    @Override
    public boolean evaluateNextValue(T value, Arithmetic<T> reckoner) {
        mValues.add(value);
        if (mValues.size() > mRange) {
            mValues.remove(mValues.size() - 1);
            Number currAverage = reckoner.averageToNumber(mValues);

            if (mPreviousAverage == null) {
                mPreviousAverage = currAverage;
                return false;
            }

            return reckoner.compare(mPreviousAverage.doubleValue() - currAverage.doubleValue(),
                    mTriggerDesc.getThresholdValue()) < -0.1;
        }
        return false;
    }
}
