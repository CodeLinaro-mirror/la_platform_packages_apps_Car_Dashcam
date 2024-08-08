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

package com.android.car.dashcam.sink.frame;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.car.dashcam.source.frame.SensorFrameDescriptor;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Buffer pool for SensorFrameDescriptor */
public class FrameBufferPool {
    private static final String TAG = FrameBufferPool.class.getSimpleName();
    private final BlockingQueue<SensorFrameDescriptor> mAvailableBuffers;
    private final int mMaxSize;
    private final FrameReleaseCallback mFrameReleaseCallback;

    public FrameBufferPool(int numBuffers, FrameReleaseCallback frameReleaseCallback) {
        mMaxSize = numBuffers;
        mFrameReleaseCallback = frameReleaseCallback;
        mAvailableBuffers = new LinkedBlockingQueue<>();
    }

    /** Add a buffer to the buffer pool */
    public void addBuffer(@NonNull SensorFrameDescriptor buffer) {
        boolean result = mAvailableBuffers.offer(buffer);
        if (!result) {
            Log.e(TAG, "FrameBufferPool#addBuffer failed!");
        }
        if (mAvailableBuffers.size() > mMaxSize) {
            releaseBuffer(mAvailableBuffers.poll());
        }
    }

    /** Returns the oldest frame */
    public SensorFrameDescriptor getBuffer() {
        return mAvailableBuffers.poll();
    }

    /** Returns isEmpty */
    public boolean isEmpty() {
        return mAvailableBuffers.isEmpty();
    }

    /** Blocks until we have a buffer */
    public SensorFrameDescriptor getBufferBlocking(long waitMs) {
        try {
            return mAvailableBuffers.poll(waitMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Log.e(TAG, "FrameBufferPool#getBufferBlocking: " + e);
            return null;
        }
    }

    private void releaseBuffer(@Nullable SensorFrameDescriptor buffer) {
        if (buffer == null) return;
        mFrameReleaseCallback.onFrameReleased(buffer);
    }

    /** close all open buffers */
    public void cleanup() {
        while (!mAvailableBuffers.isEmpty()) {
            releaseBuffer(mAvailableBuffers.poll());
        }
    }
}
