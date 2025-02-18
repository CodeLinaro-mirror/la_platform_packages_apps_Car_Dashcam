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

import java.io.IOException;
import java.io.PrintWriter;
import java.util.LinkedHashMap;


/**
 * Encoding element (#EXTENC)
 * Required Key: {@link Encoding#KEY_REQUIRED_ENCODING}
 */
public class Encoding extends Element {
    public static final String KEY_REQUIRED_ENCODING = KEY_ELEMENT_VALUE;

    String mEncoding;

    public Encoding(LinkedHashMap<String, String> attributes) {
        super(ElementType.EXTENC, attributes);
        this.mRequiredKeys.add(KEY_REQUIRED_ENCODING);

        checkRequiredKeys();

        this.mEncoding = mAttributes.get(KEY_REQUIRED_ENCODING);
    }

    @Override
    public void write(PrintWriter writer) throws IOException, IllegalStateException {
        writer.println("#" + mElementType.getElementName() + ":" + mEncoding);
    }
}
