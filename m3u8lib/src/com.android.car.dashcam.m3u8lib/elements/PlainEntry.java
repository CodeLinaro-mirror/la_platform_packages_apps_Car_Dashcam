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

/**  Plain path entry. */
public final class PlainEntry extends Element {

    public PlainEntry(String path) {
        super(ElementType.PLAIN_LINE, new LinkedHashMap<>());
        this.mAttributes.put(KEY_PATH, path);
    }

    @Override
    public void write(PrintWriter writer) throws IOException {
        writer.println(mAttributes.get(KEY_PATH));
    }
}
