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

/** Top level config class */
public class Config {
    private StorageConfig mStorageConfig;
    private CameraConfig mCameraConfig;
    private EventConfig mEventConfig;

    public Config(StorageConfig storageConfig, CameraConfig cameraConfig, EventConfig eventConfig) {
        this.mStorageConfig = storageConfig;
        this.mCameraConfig = cameraConfig;
        this.mEventConfig = eventConfig;
    }

    public Config() {
    }

    public StorageConfig getStorageConfig() {
        return mStorageConfig;
    }

    public void setStorageConfig(StorageConfig storageConfig) {
        mStorageConfig = storageConfig;
    }

    public CameraConfig getCameraConfig() {
        return mCameraConfig;
    }

    public void setCameraConfig(CameraConfig cameraConfig) {
        this.mCameraConfig = cameraConfig;
    }

    public EventConfig getEventConfig() {
        return mEventConfig;
    }

    public void setEventConfig(EventConfig eventConfig) {
        this.mEventConfig = eventConfig;
    }
}