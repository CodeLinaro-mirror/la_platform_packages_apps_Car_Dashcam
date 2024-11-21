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
import java.util.Map;

public class MetaData extends Element{

    public static final String KEY_REQUIRED_TIME_STAMP = "TIMESTAMP";
    public static final String KEY_REQUIRED_META_DATA_NAME = "NAME";
    public MetaData(Map<String, String> attributes) {
        super(ElementType.EXT_META_DATA, attributes);
        this.mRequiredKeys.add(KEY_REQUIRED_TIME_STAMP);
        this.mRequiredKeys.add(KEY_REQUIRED_META_DATA_NAME);
        checkRequiredKeys();
    }

    @Override
    public void write(PrintWriter writer) throws IOException, IllegalStateException {

        writer.print("#" + mElementType.getElementName() + ":");

        if (mAttributes.containsKey(KEY_ELEMENT_VALUE)) {
            writer.print(mAttributes.get(KEY_ELEMENT_VALUE) + ", ");
        }

        for (Map.Entry<String, String> entry: mAttributes.entrySet()) {
            writer.print(entry.getKey() + "=" + entry.getValue() + ", ");
        }

        writer.println();
    }
}
