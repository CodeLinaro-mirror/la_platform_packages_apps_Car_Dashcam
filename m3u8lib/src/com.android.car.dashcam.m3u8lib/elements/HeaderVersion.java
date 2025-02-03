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

import androidx.annotation.Nullable;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.LinkedHashMap;

/**
 * Header version element (#EXT-X-VERSION) Required key
 * {@link HeaderVersion#KEY_REQUIRED_VERSION}
 */
public class HeaderVersion extends Element {

    public static final String KEY_REQUIRED_VERSION = KEY_ELEMENT_VALUE;
    private final int mVersion;

    public HeaderVersion(@Nullable LinkedHashMap<String, String> attributes) {
        super(ElementType.EXT_X_VERSION, attributes);
        this.mRequiredKeys.add(KEY_REQUIRED_VERSION);
        checkRequiredKeys();
        mVersion = Integer.parseInt(attributes.getOrDefault(KEY_REQUIRED_VERSION, "-1"));
    }

    @Override
    public void write(PrintWriter writer) throws IOException {
        writer.println("#" + mElementType.getElementName() + ":" + mVersion);
    }
}
