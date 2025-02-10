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


import android.util.Log;

import com.android.car.dashcam.m3u8lib.M3u8Playlist;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Base class for M3u8 elements */
public abstract class Element {

    /** What's between the "#" and the ":" e.g. #[value]: */
    public static String KEY_ELEMENT = "element";
    /** The value after the ":" - optional e.g. #EXT-XXX:[value] */
    public static String KEY_ELEMENT_VALUE = "element_value";
    /** If element has path, use this key */
    public static String KEY_PATH = "path";
    protected final ElementType mElementType;
    protected final List<String> mRequiredKeys = new ArrayList<>();
    protected final Map<String, String> mAttributes;

    protected Element(ElementType elementType, Map<String, String> attributes) {
        this.mElementType = elementType;
        this.mAttributes = attributes != null ? attributes : new HashMap<>();
    }

    /** Writes the Element to the PrintWriter */
    public abstract void write(PrintWriter writer) throws IOException, IllegalStateException;

    /**
     * Checks is all required keys in
     * {@link Element#mRequiredKeys} are present in {@link Element#mAttributes}.
     * @return boolean are all required keys present.
     */
    public boolean containsAllRequiredKeys() {
        return mAttributes.keySet().containsAll(mRequiredKeys);
    }

    /**
     * Checks is all required keys in
     * {@link Element#mRequiredKeys} are present in {@link Element#mAttributes}.
     * Throws {@link IllegalArgumentException} if not all present.
     */
    public void checkRequiredKeys() throws IllegalArgumentException {
        if (mAttributes == null || !containsAllRequiredKeys()) {
            Set<String> missingKeys = new HashSet<>(mRequiredKeys);
            if (mAttributes != null) {
                missingKeys.removeAll(mAttributes.keySet());
            }

            // Print the missing keys to the console
            if (!missingKeys.isEmpty()) {
                Log.e(M3u8Playlist.class.getSimpleName(),
                        "Missing required keys: " + String.join(", ", missingKeys));
            }

            throw new IllegalArgumentException("Missing required keys: "
                    + String.join(", ", missingKeys));
        }
    }

    public Map<String, String> getAttributes() {
        return Collections.unmodifiableMap(mAttributes);
    }
}
