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

import java.util.ArrayList;
import java.util.List;

/**
 * Sensors from SensorManager return a float array. Use this class to run arithmetic on those sensor
 * values.
 */
public class NumberArrayArithmetic implements Arithmetic<List<Number>> {

    @Override
    public List<Number> add(List<Number> a, List<Number> b) {
        if (a.size() != b.size()) {
            throw new IllegalArgumentException("Lists must have the same size");
        }
        List<Number> result = new ArrayList<>(a.size());
        for (int i = 0; i < a.size(); i++) {
            result.add(a.get(i).doubleValue() + b.get(i).doubleValue());
        }
        return result;
    }

    @Override
    public List<Number> subtract(List<Number> a, List<Number> b) {
        if (a.size() != b.size()) {
            throw new IllegalArgumentException("Lists must have the same size");
        }
        List<Number> result = new ArrayList<>(a.size());
        for (int i = 0; i < a.size(); i++) {
            result.add(a.get(i).doubleValue() - b.get(i).doubleValue());
        }
        return result;
    }

    @Override
    public List<Number> divide(List<Number> a, List<Number> b) {
        if (a.size() != b.size()) {
            throw new IllegalArgumentException("Lists must have the same size");
        }
        List<Number> result = new ArrayList<>(a.size());
        for (int i = 0; i < a.size(); i++) {
            if (b.get(i).doubleValue() == 0) {
                throw new ArithmeticException("Division by zero at index " + i);
            }
            result.add(a.get(i).doubleValue() / b.get(i).doubleValue());
        }
        return result;
    }

    @Override
    public int compare(List<Number> a, List<Number> b) {
        double sumA = a.stream().mapToDouble(Number::doubleValue).sum();
        double sumB = b.stream().mapToDouble(Number::doubleValue).sum();
        return Double.compare(sumA, sumB);
    }

    @Override
    public int compare(List<Number> a, String b) {
        double numB;
        try {
            numB = Double.parseDouble(b);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid string: cannot be converted to a double.");
        }

        for (Number numA : a) {
            if (numA.doubleValue() < numB) {
                return -1;
            } else if (numA.doubleValue() > numB) {
                return 1;
            }
        }

        return 0;
    }

    @Override
    public int compareAbsolute(List<Number> a, String b) {
        double numB;
        try {
            numB = Double.parseDouble(b);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid string: cannot be converted to a double.");
        }

        for (Number numA : a) {
            numA = Math.abs((Double) numA);
            if (numA.doubleValue() < numB) {
                return -1;
            } else if (numA.doubleValue() > numB) {
                return 1;
            }
        }

        return 0;
    }

    @Override
    public Number averageToNumber(List<List<Number>> values) {
        return values.stream().flatMap(List::stream).mapToDouble(
                Number::doubleValue).average().orElse(0.0); // Default to 0.0 for empty lists
    }

    @Override
    public List<Number> average(List<List<Number>> values) {
        // Calculate the average of each position across all lists
        int numLists = values.size();
        if (numLists == 0) {
            return new ArrayList<>();
        }

        int listSize = values.get(0).size();
        List<Number> averages = new ArrayList<>(listSize); // pre-allocate

        for (int i = 0; i < listSize; i++) {
            double sum = 0;
            for (List<Number> list : values) {
                sum += list.get(i).doubleValue();
            }
            averages.add(sum / numLists);
        }

        return averages;
    }
}
