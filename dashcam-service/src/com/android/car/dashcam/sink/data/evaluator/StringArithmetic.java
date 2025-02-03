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

/** Arithmetic on strings */
public class StringArithmetic implements Arithmetic<String> {
    @Override
    public String add(String a, String b) {
        return a + b;
    }

    @Override
    public String subtract(String a, String b) {
        // Remove all characters from 'a' that are also in 'b'
        StringBuilder result = new StringBuilder(a);
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            result = result.deleteCharAt(result.indexOf(String.valueOf(c)));
        }
        return result.toString();
    }

    @Override
    public String divide(String a, String b) {
        // Remove common characters from both 'a' and 'b'
        StringBuilder resultA = new StringBuilder(a);
        StringBuilder resultB = new StringBuilder(b);
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            int indexInA = resultA.indexOf(String.valueOf(c));
            if (indexInA >= 0) {
                resultA.deleteCharAt(indexInA);
                resultB.deleteCharAt(resultB.indexOf(String.valueOf(c)));
            }
        }
        return resultA.toString() + resultB;
    }

    @Override
    public int compare(String a, String b) {
        return a.compareTo(b);
    }

    @Override
    public int compareAbsolute(String a, String b) {
        return a.compareTo(b);
    }

    @Override
    public Number averageToNumber(List<String> values) {
        if (values == null || values.isEmpty()) {
            throw new IllegalArgumentException("Cannot calculate average on null or empty list");
        }

        int totalLength = values.stream().mapToInt(String::length).sum();
        return (double) totalLength / values.size(); // Calculate average length as a double
    }

    @Override
    public String average(List<String> strings) {
        if (strings == null || strings.isEmpty()) {
            throw new IllegalArgumentException("Cannot calculate average on null or empty list");
        }

        int totalLength = strings.stream().mapToInt(String::length).sum();
        int averageLength = totalLength / strings.size(); // round down

        StringBuilder result = new StringBuilder();
        for (int i = 0; i < averageLength; i++) {
            int[] charCounts = new int[256]; // Assuming ASCII characters

            for (String s : strings) {
                if (i < s.length()) {
                    charCounts[s.charAt(i)]++;
                }
            }

            int maxCount = 0;
            int mostFrequentChar = 0;
            for (int j = 0; j < charCounts.length; j++) {
                if (charCounts[j] > maxCount) {
                    maxCount = charCounts[j];
                    mostFrequentChar = j;
                }
            }

            result.append((char) mostFrequentChar);
        }

        return result.toString();
    }
}
