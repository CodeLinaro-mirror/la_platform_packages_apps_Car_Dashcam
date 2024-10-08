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

/** Indicates OEM recording location and service */
public class Record {
    private String mSaveLocation;
    private String mRecorderService;
    private int mSegmentLengthSeconds;
    private int mMaxStorageMb;
    private int mMaxAgeDays;

    public Record(String saveLocation, String recorderService, int segmentLengthSeconds,
            int maxStorageMb, int maxAgeDays) {
        this.mSaveLocation = saveLocation;
        this.mRecorderService = recorderService;
        this.mSegmentLengthSeconds = segmentLengthSeconds;
        this.mMaxStorageMb = maxStorageMb;
        this.mMaxAgeDays = maxAgeDays;
    }

    public Record() {
    }

    public String getSaveLocation() {
        return mSaveLocation;
    }

    public void setSaveLocation(String saveLocation) {
        this.mSaveLocation = saveLocation;
    }

    public String getRecorderService() {
        return mRecorderService;
    }

    public void setRecorderService(String recorderService) {
        this.mRecorderService = recorderService;
    }

    // Getters and setters for the new attributes
    public int getSegmentLengthSeconds() {
        return mSegmentLengthSeconds;
    }

    public void setSegmentLengthSeconds(int segmentLengthSeconds) {
        this.mSegmentLengthSeconds = segmentLengthSeconds;
    }

    public int getMaxStorageMb() {
        return mMaxStorageMb;
    }

    public void setMaxStorageMb(int maxStorageMb) {
        this.mMaxStorageMb = maxStorageMb;
    }

    public int getMaxAgeDays() {
        return mMaxAgeDays;
    }

    public void setMaxAgeDays(int maxAgeDays) {
        this.mMaxAgeDays = maxAgeDays;
    }
}
