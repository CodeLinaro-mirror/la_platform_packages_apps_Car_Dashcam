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

package com.android.car.dashcam.m3u8lib.elements;

import static com.android.car.dashcam.m3u8lib.elements.Element.KEY_ELEMENT;
import static com.android.car.dashcam.m3u8lib.elements.Element.KEY_ELEMENT_VALUE;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Contains utilities to parse M3u8 files */
public class ElementMatcher {

    private ElementMatcher() {

    }

    /**
     * Extracts the element type (between '#' and ':') and key-value pairs from an input string.
     * Key value pair is expected to be [KEY]=[PAIR].
     *
     * @param inputString The input string to process.
     *
     * @return An ordered map containing the element type as a key with a null value, and other
     * extracted keys and their corresponding values.
     *
     * @throws IllegalArgumentException if the input string has an invalid format.
     */
    public static LinkedHashMap<String, String> extractElementKeyAndValues(String inputString)
            throws IllegalArgumentException {
        LinkedHashMap<String, String> resultMap = new LinkedHashMap<>();

        if (inputString.startsWith("#")) {
            int colonIndex = inputString.indexOf(':');
            if (colonIndex > 1) {
                String elementType = inputString.substring(1, colonIndex);
                resultMap.put(KEY_ELEMENT, elementType);

                if (colonIndex < inputString.length() - 1) {
                    String keyValuePart = inputString.substring(colonIndex + 1).trim();

                    List<String> parts = splitWithQuotes(keyValuePart);

                    StringBuilder elementValueBuilder = new StringBuilder();
                    for (String part : parts) {
                        part = part.trim();
                        if (part.contains("=")) {
                            String[] keyValue = part.split("=");
                            // Remove quotes from values if present
                            String value = keyValue[1].trim();
                            if (value.startsWith("\"") && value.endsWith("\"")) {
                                value = value.substring(1, value.length() - 1);
                            }
                            resultMap.put(keyValue[0].trim(), value);
                        } else if (!part.isEmpty()) {
                            if (elementValueBuilder.length() > 0) {
                                elementValueBuilder.append(",");
                            }
                            elementValueBuilder.append(part);
                        }
                    }

                    if (elementValueBuilder.length() > 0) {
                        resultMap.put(KEY_ELEMENT_VALUE, elementValueBuilder.toString());
                    }
                }
            } else {
                throw new IllegalArgumentException("Invalid element type format: " + inputString);
            }
        } else {
            throw new IllegalArgumentException("Input string must start with '#'");
        }

        return resultMap;
    }

    private static List<String> splitWithQuotes(String input) {
        List<String> result = new ArrayList<>();
        boolean inQuotes = false;
        StringBuilder currentPart = new StringBuilder();

        for (char c : input.toCharArray()) {
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                result.add(currentPart.toString());
                currentPart = new StringBuilder();
            } else {
                currentPart.append(c);
            }
        }

        // Add the last part
        if (currentPart.length() > 0) {
            result.add(currentPart.toString());
        }

        return result;
    }
}
