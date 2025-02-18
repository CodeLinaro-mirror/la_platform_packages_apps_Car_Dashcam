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
import java.util.Map;

/**
 * Stream info element (#EXT-X-STREAM-INF)
 * Required Keys: {@link StreamInfo#KEY_REQUIRED_BITRATE},
 * {@link StreamInfo#KEY_REQUIRED_RESOLUTION},
 */
public class StreamInfo extends Element {

    public static final String KEY_REQUIRED_BITRATE = "BITRATE";
    public static final String KEY_REQUIRED_RESOLUTION = "RESOLUTION";

    public StreamInfo(LinkedHashMap<String, String> attributes) {
        super(ElementType.EXT_X_STREAM_INF, attributes);
        this.mRequiredKeys.add(KEY_REQUIRED_BITRATE);
        this.mRequiredKeys.add(KEY_REQUIRED_RESOLUTION);
        checkRequiredKeys();
    }

    @Override
    public void write(PrintWriter writer) throws IOException, IllegalStateException {
        //Check if we have required keys
        if (!containsAllRequiredKeys()) {
            throw new IllegalStateException("Required keys missing");
        }

        //Write element
        writer.print("#" + mElementType.getElementName() + ":");

        if (mAttributes.containsKey(KEY_ELEMENT_VALUE)) {
            writer.print(mAttributes.get(KEY_ELEMENT_VALUE) + ", ");
        }

        for (Map.Entry<String, String> entry: mAttributes.entrySet()) {
            //Make sure we don't print the keys we don't want to print.
            if (entry.getKey().equals(KEY_PATH)
                    || entry.getKey().equals(KEY_ELEMENT_VALUE)) {
                continue;
            }

            writer.print(entry.getKey() + "=" + entry.getValue() + ", ");
        }

        //Write the path
        writer.println();
        if (mAttributes.containsKey(KEY_PATH)) {
            writer.println(mAttributes.get(KEY_PATH));
        }
    }
}
