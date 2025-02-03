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

package com.android.car.dashcam.m3u8lib;


import com.android.car.dashcam.m3u8lib.elements.Comment;
import com.android.car.dashcam.m3u8lib.elements.Custom;
import com.android.car.dashcam.m3u8lib.elements.Element;
import com.android.car.dashcam.m3u8lib.elements.ElementMatcher;
import com.android.car.dashcam.m3u8lib.elements.ElementType;
import com.android.car.dashcam.m3u8lib.elements.Encoding;
import com.android.car.dashcam.m3u8lib.elements.ExtInf;
import com.android.car.dashcam.m3u8lib.elements.Header;
import com.android.car.dashcam.m3u8lib.elements.HeaderVersion;
import com.android.car.dashcam.m3u8lib.elements.Image;
import com.android.car.dashcam.m3u8lib.elements.MetaData;
import com.android.car.dashcam.m3u8lib.elements.PlainEntry;
import com.android.car.dashcam.m3u8lib.elements.ProgramDateTime;
import com.android.car.dashcam.m3u8lib.elements.StreamInfo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Reads m3u8 files and builds {@link M3u8Playlist}*/
final class M3u8Reader {

    private final InputStream mInputStream;
    M3u8Reader(InputStream inputStream) {
        this.mInputStream = inputStream;
    }

    /** Reads the input stream and builds a {@link com.android.car.dashcam.m3u8lib.M3u8Playlist}. */
    M3u8Playlist read() throws IOException, IllegalArgumentException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(mInputStream));
        Element element = parseElement(reader);
        List<Element> headers = new ArrayList<>();

        if (element == null) {
            throw new IOException("Empty playlist");
        }

        if (!(element instanceof Header)) {
            throw new IOException("Invalid m3u8 header");
        }
        headers.add(element);

        element = parseElement(reader);
        if (!(element instanceof Encoding)) {
            throw new IOException("Invalid encoding header");
        }
        headers.add(element);

        M3u8Playlist playlist = new M3u8Playlist(headers);
        element = parseElement(reader);

        while (element != null) {
            playlist.addElement(element);
            element = parseElement(reader);
        }
        return playlist;
    }

    private Element parseElement(BufferedReader reader) throws IOException,
            IllegalArgumentException {

        String line = reader.readLine();

        if (line == null) {
            return null;
        }

        while (line.isBlank()) {
            line = reader.readLine();
            if (line == null) {
                return null;
            }
        }

        Element element = null;

        if (!line.startsWith("#")) {
            // Plain entry without ExtInf or other track information.
            return new PlainEntry(line);
        }

        if (!line.startsWith("#EXT")) {
            return new Comment(line);
        }


        LinkedHashMap<String, String> attributes = ElementMatcher.extractElementKeyAndValues(line);

        //Read ahead and see if we have a path line. EXTINF and EXT-X-STREAMINF require path.
        // Custom can have path as well. There should only be one path per element so only need
        // to peek one line ahead.
        reader.mark(1000);
        String pathLine = reader.readLine();
        if (pathLine == null
                || pathLine.startsWith("#")
                || pathLine.isBlank()) {
            reader.reset();
        } else {
            attributes.put(Element.KEY_PATH, pathLine);
        }

        int colonIndex = line.indexOf(':');
        String elementTypeString = (colonIndex > 1) ? line.substring(1, colonIndex) :
                line.substring(1);

        ElementType elementType = ElementType.fromString(elementTypeString);

        switch (elementType) {
            case EXTM3U:
                element = new Header(attributes);
                break;
            case EXTENC:
                element = new Encoding(attributes);
                break;
            case EXT_X_VERSION:
                element = new HeaderVersion(attributes);
                break;
            case EXTINF:
                element = new ExtInf(attributes);
                break;
            case EXT_X_STREAM_INF:
                element = new StreamInfo(attributes);
                break;
            case EXTIMG:
                element = new Image(attributes);
                break;
            case EXT_X_PROGRAM_DATE_TIME:
                element = new ProgramDateTime(attributes);
                break;
            case EXT_META_DATA:
                element = new MetaData(attributes);
                break;
            case CUSTOM:
                element = new Custom(attributes);
                break;
        }

        return element;
    }
}
