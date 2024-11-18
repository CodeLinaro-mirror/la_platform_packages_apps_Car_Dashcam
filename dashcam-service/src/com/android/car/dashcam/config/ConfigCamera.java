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

package com.android.car.dashcam.config;

/** Preroll camera definition */
public class ConfigCamera {

    private CameraType mCameraType;
    private long mPrerollLengthMs;

    public ConfigCamera() {
    }

    public ConfigCamera(CameraType mCameraType, long prerollLengthMs) {
        this.mCameraType = mCameraType;
        this.mPrerollLengthMs = prerollLengthMs;
    }

    public CameraType getCameraType() {
        return mCameraType;
    }

    public void setCameraType(CameraType cameraType) {
        this.mCameraType = cameraType;
    }

    public long getPrerollLengthMs() {
        return mPrerollLengthMs;
    }

    public void setPrerollLengthMs(long prerollLengthMs) {
        this.mPrerollLengthMs = prerollLengthMs;
    }
}
