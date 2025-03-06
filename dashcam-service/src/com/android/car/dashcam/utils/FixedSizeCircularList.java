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

package com.android.car.dashcam.utils;

import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.stream.Stream;

/**
 * Circular list with a fixed capacity. When the list reaches its capacity,
 * adding new elements will cause the oldest elements to be removed.
 * @param <T> the type of elements stored in list.
 */
public class FixedSizeCircularList<T> implements Iterable<T> {

    private final LinkedList<T> mList;
    private final int mCapacity;

    /**
     * Constructor.
     *
     * @param capacity The maximum number of elements the list can hold.
     * @throws IllegalArgumentException if the capacity is less than 1.
     */
    public FixedSizeCircularList(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("Capacity must be at least 1");
        }
        this.mList = new LinkedList<>();
        this.mCapacity = capacity;
    }

    /**
     * Constructor.
     *
     * @param collection The collection to copy into the new FixedSizeCircularList
     */
    public FixedSizeCircularList(Collection<T> collection) {
        this.mCapacity = collection.size();
        this.mList = new LinkedList<>(collection);
    }

    /**
     * Adds an element to the end of the list. If the list is at capacity,
     * the oldest element is removed.
     *
     * @param element The element to add.
     * @return The element that was removed from the head of the list, or
     *         {@code null} if the list was not at capacity.
     */
    public T add(T element) {
        T item = null;

        if (mList.size() == mCapacity) {
            item = mList.removeFirst(); // Remove the oldest element
        }
        mList.addLast(element);

        return item;
    }

    /**
     * Returns the element at the specified index.
     *
     * @param index The index of the element to return.
     * @return The element at the specified index.  

     * @throws IndexOutOfBoundsException if the index is out of range
     *                                   ({@code index < 0 || index >= size()}).
     */
    public T get(int index) {
        if (index < 0 || index >= mList.size()) {
            throw new IndexOutOfBoundsException("Invalid index: " + index);
        }
        return mList.get(index);
    }

    /**
     * Retrieves, but does not remove, the head (first element) of this list.
     *
     * @return The head of this list, or {@code null} if this list is empty.
     */
    public T peek() {
        return mList.peek();
    }

    /**
     * Retrieves and removes the head (first element) of this list.
     *
     * @return The head of this list, or {@code null} if this list is empty.
     */
    public T poll() {
        return mList.poll();
    }

    /** clear */
    public void clear() {
        mList.clear();
    }

    /**
     * Returns the number of elements in this list.
     *
     * @return The number of elements in this list.
     */
    public int size() {
        return mList.size();
    }

    /**
     * This implementation returns {@code size() == 0}.
     */
    public boolean isEmpty() {
        return mList.isEmpty();
    }

    /**
     * Adds all of the elements in the specified collection to this list.
     *
     * @param c The collection containing elements to be added to this list.
     */
    public void addAll(Collection<? extends T> c) {
        c.forEach(this::add);
    }

    /**
     * Returns an iterator over the elements in this list in proper sequence.
     *
     * @return An iterator over the elements in this list in proper sequence.
     */
    @Override
    public Iterator<T> iterator() {
        return mList.iterator();
    }

    /**
     * Returns a sequential {@code Stream} with this collection as its source.
     *
     * @return a sequential {@code Stream} over the elements in this collection
     */
    public Stream<T> stream() {
        return mList.stream();
    }

    /**
     * Returns a possibly parallel {@code Stream} with this collection as its
     * source.  It is allowable for this method to return a sequential stream.
     *
     * @return a possibly parallel {@code Stream} over the elements in this collection
     */
    public Stream<T> parallelStream() {
        return mList.parallelStream();
    }

    /** Returns the capacity set in constructor */
    public int capacity() {
        return mCapacity;
    }

    /** List contains logic */
    public boolean contains(T file) {
        return mList.contains(file);
    }
}
