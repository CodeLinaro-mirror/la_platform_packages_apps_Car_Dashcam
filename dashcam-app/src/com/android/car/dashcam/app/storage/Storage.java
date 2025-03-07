/*
 * Copyright 2024 The Android Open Source Project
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

package com.android.car.dashcam.app.storage;

import android.os.storage.StorageVolume;

import java.io.File;
import java.util.Locale;

public class Storage {
    private final String mName;
    private final String mUsedSpace;
    private final String mTotalSpace;
    private final long mLastUsedMs;
    private final File mPath;
    private final StorageVolume mStorageVolume;

    public Storage(String name, String usedSpace, String totalSpace, long lastUsedMs, File path,
            StorageVolume storageVolume) {
        this.mName = name;
        this.mUsedSpace = usedSpace;
        this.mTotalSpace = totalSpace;
        this.mLastUsedMs = lastUsedMs;
        this.mPath = path;
        this.mStorageVolume = storageVolume;
    }

    public String getName() {
        return mName;
    }

    public String getUsedSpace() {
        return mUsedSpace;
    }

    public String getTotalSpace() {
        return mTotalSpace;
    }

    public long getLastUsedMs() {
        return mLastUsedMs;
    }

    public File getPath() {
        return mPath;
    }

    public StorageVolume getStorageVolume() {
        return mStorageVolume;
    }

    /** Helper method to format bytes into a human-readable string (e.g., KB, MB, GB) */
    public static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        String pre = "KMGTPE".charAt(exp - 1) + "i";
        return String.format(Locale.getDefault(), "%.1f %sB", bytes / Math.pow(1024, exp), pre);
    }
}
