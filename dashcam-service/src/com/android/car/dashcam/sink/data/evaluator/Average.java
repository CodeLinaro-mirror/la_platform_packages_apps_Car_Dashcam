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
 * When a rolling average of x set readings goes above a threshold.
 * @param <T> Value type
 */
public class Average<T> extends Evaluator<T> {
    List<T> mValues = new ArrayList<>();
    int mRange;

    public Average(TriggerDesc triggerDesc) {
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
        mValues.add(0, value);

        if (mValues.size() > mRange) {
            mValues.remove(mValues.size() - 1);
            return reckoner.compare(reckoner.average(mValues), mTriggerDesc.getThresholdValue())
                    > MARGIN_ERROR;
        }

        //We don't consider an average until we have full range.
        return false;
    }
}
