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

import java.util.List;

/**
 * Evaluates input to either true or false
 * @param <T> Value type
 */
public class Binary<T> extends Evaluator<T> {

    private final boolean mTriggerValue;

    public Binary(TriggerDesc triggerDesc) {
        super(triggerDesc);
        mTriggerValue = makeBoolean(triggerDesc.getThresholdValue());
    }

    @Override
    public boolean evaluateNextValue(T value, Arithmetic<T> reckoner) {
        return mTriggerValue == makeBoolean(value);
    }

    private Boolean makeBoolean(Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Number) {
            return ((Number) value).floatValue() > 0.0;
        }
        if (value instanceof String) {
            return Boolean.parseBoolean((String) value);
        }

        if (value instanceof List) {
            return ((List<?>) value).stream().allMatch(this::makeBoolean);
        }

        // Enum or object, for now we just check ref.
        return value != null;
    }
}
