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
 * Arithmetic on numbers
 *
 * @param <T> Value type
 */
public class NumberArithmetic<T extends Number> implements Arithmetic<Number> {

    @Override
    public T add(Number a, Number b) {
        if (a instanceof Integer && b instanceof Integer) {
            return (T) Integer.valueOf(a.intValue() + b.intValue());
        } else if (a instanceof Long && b instanceof Long) {
            return (T) Long.valueOf(a.longValue() + b.longValue());
        } else if (a instanceof Float && b instanceof Float) {
            return (T) Float.valueOf(a.floatValue() + b.floatValue());
        } else if (a instanceof Double && b instanceof Double) {
            return (T) Double.valueOf(a.doubleValue() + b.doubleValue());
        }

        throw new IllegalArgumentException("Unsupported number types for addition");
    }

    @Override
    public T subtract(Number a, Number b) {
        if (a instanceof Integer && b instanceof Integer) {
            return (T) Integer.valueOf(a.intValue() - b.intValue());
        } else if (a instanceof Long && b instanceof Long) {
            return (T) Long.valueOf(a.longValue() - b.longValue());
        } else if (a instanceof Float && b instanceof Float) {
            return (T) Float.valueOf(a.floatValue() - b.floatValue());
        } else if (a instanceof Double && b instanceof Double) {
            return (T) Double.valueOf(a.doubleValue() - b.doubleValue());
        }

        throw new IllegalArgumentException("Unsupported number types for subtraction");
    }

    @Override
    public T divide(Number a, Number b) {
        if (b.doubleValue() == 0) {
            throw new ArithmeticException("Division by zero");
        }

        if (a instanceof Integer && b instanceof Integer) {
            return (T) Integer.valueOf(a.intValue() / b.intValue());
        } else if (a instanceof Long && b instanceof Long) {
            return (T) Long.valueOf(a.longValue() / b.longValue());
        } else if (a instanceof Float && b instanceof Float) {
            return (T) Float.valueOf(a.floatValue() / b.floatValue());
        } else if (a instanceof Double && b instanceof Double) {
            return (T) Double.valueOf(a.doubleValue() / b.doubleValue());
        }

        throw new IllegalArgumentException("Unsupported number types for division");
    }

    @Override
    public T average(List<Number> values) {
        if (values == null || values.isEmpty()) {
            throw new IllegalArgumentException("Cannot calculate average on null or empty list");
        }

        // Calculate the sum of values
        double sum = values.stream().mapToDouble(Number::doubleValue).sum();

        // Calculate the average as a double
        double averageDouble = sum / values.size();

        // Convert the average back to the generic type T
        if (values.get(0) instanceof Integer) {
            return (T) Integer.valueOf((int) averageDouble);
        } else if (values.get(0) instanceof Long) {
            return (T) Long.valueOf((long) averageDouble);
        } else if (values.get(0) instanceof Float) {
            return (T) Float.valueOf((float) averageDouble);
        } else if (values.get(0) instanceof Double) {
            return (T) Double.valueOf(averageDouble);
        } else {
            throw new IllegalArgumentException("Unsupported number type for average");
        }
    }

    @Override
    public int compare(Number a, Number b) {
        return Double.compare(a.doubleValue(), b.doubleValue());
    }

    @Override
    public int compare(Number a, String b) {
        return Double.compare(a.doubleValue(), Double.parseDouble(b));
    }

    @Override
    public int compareAbsolute(Number a, String b) {
        return compare(Math.abs(a.doubleValue()), Double.parseDouble(b));
    }

    @Override
    public Number averageToNumber(List<Number> values) {
        return average(values);
    }
}
