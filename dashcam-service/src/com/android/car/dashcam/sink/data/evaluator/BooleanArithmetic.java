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

import java.util.List;

/**
 * Arithmetic using booleans
 */
public class BooleanArithmetic implements Arithmetic<Boolean> {
    @Override
    public Boolean add(Boolean a, Boolean b) {
        return a || b;
    }

    @Override
    public Boolean subtract(Boolean a, Boolean b) {
        return a && b;
    }

    @Override
    public Boolean divide(Boolean a, Boolean b) {
        return a ^ b;
    }

    @Override
    public int compare(Boolean a, Boolean b) {
        if (a && b) return 1;
        if (a || b) {
            return 0;
        } else {
            return -1;
        }
    }

    @Override
    public int compare(Boolean a, String b) {
        return compare(a, Boolean.parseBoolean(b));
    }

    @Override
    public int compareAbsolute(Boolean a, String b) {
        return compare(a, b);
    }

    @Override
    public Number averageToNumber(List<Boolean> values) {
        return values.stream().filter((it) -> it).count();
    }

    @Override
    public Boolean average(List<Boolean> values) {
        return values.stream().anyMatch(it -> it);
    }
}
