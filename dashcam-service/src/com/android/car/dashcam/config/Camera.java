/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.car.dashcam.config;

import org.jetbrains.annotations.Nullable;

/** Camera definition */
public class Camera {

    private String mId;
    private int mOrientation;
    private long mPrerollLengthMs;
    private Integer mWidth;
    private Integer mHeight;

    public Camera() {
    }

    public Camera(String id, int orientation, long prerollLengthMs, Integer width, Integer height) {
        this.mId = id;
        this.mOrientation = orientation;
        this.mPrerollLengthMs = prerollLengthMs;
        this.mWidth = width;
        this.mHeight = height;
    }

    public String getId() {
        return mId;
    }

    public void setId(String id) {
        this.mId = id;
    }

    public int getOrientation() {
        return mOrientation;
    }

    public void setOrientation(int orientation) {
        this.mOrientation = orientation;
    }

    public long getPrerollLengthMs() {
        return mPrerollLengthMs;
    }

    public void setPrerollLengthMs(long prerollLengthMs) {
        this.mPrerollLengthMs = prerollLengthMs;
    }

    @Nullable
    public Integer getWidth() {
        return mWidth;
    }

    public void setWidth(@Nullable Integer width) {
        this.mWidth = width;
    }

    @Nullable
    public Integer getHeight() {
        return mHeight;
    }

    public void setHeight(@Nullable Integer height) {
        this.mHeight = height;
    }
}