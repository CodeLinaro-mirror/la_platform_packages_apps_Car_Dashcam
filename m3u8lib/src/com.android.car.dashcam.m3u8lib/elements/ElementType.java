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

/** Types of elements */
public enum ElementType {
    EXTM3U("EXTM3U"), //Must be first line
    EXTENC("EXTENC"), //Must be second line
    EXT_X_VERSION("EXT-X-VERSION"),
    // Mandatory for each mediafile URL.
    EXTINF("EXTINF"),
    // For multivariant, identifies next item is a playlist
    EXT_X_STREAM_INF("EXT-X-STREAM-INF"),
    EXTIMG("EXTIMG"),
    EXT_X_MEDIA("EXT-X-MEDIA"),
    EXT_X_DISCONTINUITY("EXT-X-DISCONTINUITY"),
    EXT_X_DISCONTINUITY_SEQUENCE("EXT-X-DISCONTINUITY-SEQUENCE"),
    EXT_X_ENDLIST("EXT-X-ENDLIST"), //Must be last line
    EXT_X_SKIP("EXT-X-SKIP"),
    EXT_X_PLAYLIST_TYPE("EXT-X-PLAYLIST-TYPE"),
    EXT_X_IFRAME_STREAM_INF("EXT-X-I-FRAME-INF"),
    EXT_X_PROGRAM_DATE_TIME("EXT-X-PROGRAM-DATE-TIME"),
    EXT_META_DATA("EXT-X-META-DATA"),
    PLAIN_LINE(""),
    CUSTOM(""),
    COMMENT("");
    private final String mElementName;

    ElementType(String elementName) {
        this.mElementName = elementName;
    }

    public String getElementName() {
        return mElementName;
    }

    /** ElementType from element Name */
    public static ElementType fromString(String elementName) {
        for (ElementType elementType : ElementType.values()) {
            if (elementType.getElementName().equals(elementName)) {
                return elementType;
            }
        }
        return CUSTOM;
    }
}
