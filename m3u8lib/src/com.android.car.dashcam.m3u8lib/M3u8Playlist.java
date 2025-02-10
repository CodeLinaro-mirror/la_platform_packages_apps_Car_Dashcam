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

import com.android.car.dashcam.m3u8lib.elements.Custom;
import com.android.car.dashcam.m3u8lib.elements.Element;
import com.android.car.dashcam.m3u8lib.elements.ExtInf;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Represent an M3U8 playlist with utilities for reading a writing */
public final class M3u8Playlist {

    private final List<Element> mElements;
    private Class<? extends Element> mSegmentElement;

    public M3u8Playlist() {
        this.mElements = new ArrayList<>();
        mSegmentElement = ExtInf.class;
    }

    public M3u8Playlist(List<Element> elements) {
        this.mElements = elements;
        this.mSegmentElement = ExtInf.class;
    }

    public void setSegmentElement(Class<? extends Element> segmentElement) {
        this.mSegmentElement = segmentElement;
    }

    /** Adds element to playlist without writing it. */
    public void addElement(Element element) {
        mElements.add(element);
    }

    /** Remove the specified element */
    public void removeElement(Element element) {
        mElements.remove(element);
    }

    /** Removes the segment with the specified path */
    public void removeSegment(String segmentFilePath) {
        getSegments().removeIf(segment -> Objects.equals(
                segment.getAttributes().get(ExtInf.KEY_REQUIRED_PATH), segmentFilePath));
    }

    /** Adds an element to playlist and writes it to PrintWriter */
    public void addAndWriteElement(Element element, PrintWriter writer) throws IOException {
        mElements.add(element);
        element.write(writer);
        writer.flush();
    }

    public List<Element> getElements() {
        return mElements;
    }

    /** Returns all elements of type passed in */
    public <T extends Element> List<T> getElements(Class<T> type) {
        List<T> elements = new ArrayList<>();
        for (Element element : mElements) {
            if (type.isInstance(element)) {
                elements.add(type.cast(element)); // Cast here
            }
        }
        return elements;
    }

    /** Returns the first Element of the type passed in */
    public <T extends Element> T getElement(Class<T> type) {
        for (Element element : mElements) {
            if (type.isInstance(element)) {
                return type.cast(element);
            }
        }
        return null;
    }

    /** Checks if playlist contains element by class */
    public <T extends Element> boolean containsElement(Class<T> type) {
        if (type == null) return false;
        for (Element element : mElements) {
            if (type.isInstance(element)) {
                return true;
            }
        }
        return false;
    }

    /** Checks if playlist contains element by name. */
    public boolean containsElementByName(String elementName) {
        for (Element element : mElements) {
            // Element.KEY_ELEMENT and Custom.KEY_REQUIRED_ELEMENT_TYPE are same
            if (element.getAttributes() != null
                    && element.getAttributes().containsKey(Element.KEY_ELEMENT)
                    && element.getAttributes().get(Element.KEY_ELEMENT)
                        .equals(elementName)) {
                return true;
            }
        }
        return false;
    }

    /** Returns the all custom elements with the provided elementType in
     * {@link Element#getAttributes()} with key {@link Element#KEY_ELEMENT}.
     * @param elementType
     * @return All elements matching provided type.
     */
    public List<Custom> getCustomElements(String elementType) {
        List<Custom> elements = new ArrayList<>();
        for (Custom element : getElements(Custom.class)) {
            if (elementType.equals(element.getElementType())) {
                elements.add(element);
            }
        }
        return elements;
    }

    /** Returns the first custom element with the provided elementType in
     * {@link Element#getAttributes()} with key {@link Element#KEY_ELEMENT}.
     * @param elementType
     * @return First element matching provided type.
     */
    public Custom getCustomElement(String elementType) {
        for (Custom element : getElements(Custom.class)) {
            if (elementType.equals(element.getElementType())) {
                return element;
            }
        }
        return null;
    }

    /**
     * Returns all segments. Segment is {@link ExtInf} by default but can be changed in
     * {@link M3u8Playlist#setSegmentElement(Class)}.
     * @return List of segments.
     */
    public List<Element> getSegments() {
        return new ArrayList<>(getElements(mSegmentElement));
    }

    /** Reads a playlist and returns it as a {@link com.android.car.dashcam.m3u8lib.M3u8Playlist} */
    public static M3u8Playlist read(InputStream inputStream) throws IOException,
            IllegalArgumentException {
        M3u8Reader reader = new M3u8Reader(inputStream);
        return reader.read();
    }

    /** Writes this playlist to Printwriter */
    public void writePlaylist(PrintWriter printWriter) throws IOException {
        M3u8Writer m3u8Writer = new M3u8Writer(printWriter);
        m3u8Writer.write(mElements);
        printWriter.flush();
        printWriter.close();
    }
}
