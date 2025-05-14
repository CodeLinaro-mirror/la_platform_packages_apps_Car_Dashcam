/*
 * Copyright (C) 2025 The Android Open Source Project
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

import androidx.annotation.Nullable;

/**
 * Data class holding storage configuration parameters.
 */
public class StorageConfig {

    private Long mMaxUsageMegabytes;
    private Integer mMaxUsagePercentage;
    private Integer mMaxAgeHoursBeforePrune;

    public static final Long DEFAULT_MAX_USAGE_BYTES = 5L * 1024L * 1024L *  1024L; // 5 gb
    public static final Integer DEFAULT_MAX_USAGE_PERCENTAGE = 85;
    public static final Integer DEFAULT_MAX_AGE_HOURS = 7 * 24; // Default 7 days

    public StorageConfig() {
        this.mMaxUsageMegabytes = DEFAULT_MAX_USAGE_BYTES;
        this.mMaxUsagePercentage = DEFAULT_MAX_USAGE_PERCENTAGE;
        this.mMaxAgeHoursBeforePrune = DEFAULT_MAX_AGE_HOURS;
    }

    @Nullable
    public Long getMaxUsageMegabytes() {
        if (mMaxUsageMegabytes < 0 && mMaxUsagePercentage < 0) {
            return DEFAULT_MAX_USAGE_BYTES;
        }
        return mMaxUsageMegabytes;
    }

    @Nullable
    public Integer getMaxUsagePercentage() {
        if (mMaxUsageMegabytes < 0 && mMaxUsagePercentage < 0) {
            return DEFAULT_MAX_USAGE_PERCENTAGE;
        }
        return mMaxUsagePercentage;
    }

    @Nullable
    public Integer getMaxAgeHoursBeforePrune() {
        if (mMaxAgeHoursBeforePrune < 0) {
            return DEFAULT_MAX_AGE_HOURS;
        }
        return mMaxAgeHoursBeforePrune;
    }

    public void setMaxUsageMegabytes(@Nullable Long maxUsageMegabytes) {
        this.mMaxUsageMegabytes = maxUsageMegabytes;
    }

    public void setMaxUsagePercentage(@Nullable Integer maxUsagePercentage) {
        this.mMaxUsagePercentage = maxUsagePercentage;
    }

    public void setMaxAgeHoursBeforePrune(@Nullable Integer maxAgeHoursBeforePrune) {
        this.mMaxAgeHoursBeforePrune = maxAgeHoursBeforePrune;
    }
}