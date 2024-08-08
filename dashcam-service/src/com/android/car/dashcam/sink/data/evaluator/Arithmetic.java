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
 * Defines interface for arithmetic on sensor data
 * @param <T> value type
 */
public interface Arithmetic<T> {
    /** Add two values */
    T add(T a, T b);

    /** Subtract two values */
    T subtract(T a, T b);

    /** Divide two values */
    T divide(T a, T b);

    /** Compare two values - positive number indicates a is greater, negative indicates b is
     * greater 0 value indicates equal */
    int compare(T a, T b);

    /** Compare two values, parse b as type T*/
    int compare(T a, String b);

    /** Compare two values, parsing b as type T using Math.absolute. */
    int compareAbsolute(T a, String b);

    /** Compare a as number and b parsed as number*/
    default int compare(Number a, String b) {
        return (int) (a.doubleValue() - Double.parseDouble(b));
    }

    /** Average all values, and return a number representing the average */
    Number averageToNumber(List<T> values);

    /** Average all values and return average*/
    T average(List<T> values);

    /** Check equality with a tolerance*/
    default boolean almostEqual(double num1, double num2, double tolerance) {
        return Math.abs(num1 - num2) <= tolerance;
    }
}
