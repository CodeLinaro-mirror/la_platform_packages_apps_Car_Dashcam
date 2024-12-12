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

import android.content.Context;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Log;

import com.android.car.dashcam.service.R;

import java.io.File;
import java.util.List;

/** External removable storage utils */
public class ExternalStorageUtils {
    private static final String TAG = ExternalStorageUtils.class.getSimpleName();
    private static final String VIDEO_DIRECTORY_NAME = "dashcam";

    /**
     * Gets the directory path for saving video files on removable external storage.
     *
     * @param context The application context.
     * @return The File object representing the video directory, or null if not available.
     */
    public static File getRemovableVideoDirectory(Context context) {
        File dir = null;
        if (context.getResources().getBoolean(R.bool.allow_internal_storage)) {
            Log.e(TAG, "Internal storage allowed.");
            dir = getPublicInternalVideoDirectory();
        }

        // Ensure external storage is writable before proceeding
        if (!isExternalStorageWritable()) {
            Log.e(TAG, "External storage is not writable.");
            return dir;
        }

        StorageManager storageManager = context.getSystemService(StorageManager.class);
        List<StorageVolume> volumes = storageManager.getStorageVolumes();
        Log.e(TAG, "volumes count: " + volumes.size());
        for (StorageVolume volume : volumes) {
            Log.e(TAG, "volume: " + volume.getDirectory().toString());

            if (isRemovableExternalStorage(volume)
                    && Environment.MEDIA_MOUNTED.equals(volume.getState())) {
                File directory = new File(volume.getDirectory(), VIDEO_DIRECTORY_NAME);
                if (!directory.exists() && !directory.mkdirs()) {
                    Log.e(TAG, "Failed to create video directory: " + directory.getAbsolutePath());
                    continue;
                }

                boolean isReadable = dir.setReadable(true, false);

                if (!isReadable) {
                    Log.e(TAG, "Dir created but could be make world readable : "
                            + dir.getAbsolutePath());
                }

                return directory;
            }
        }

        Log.e(TAG, "No suitable removable external storage found. Defaulting to: " + dir);
        return dir;
    }

    private static File getPublicInternalVideoDirectory() {
        File publicInternalDir = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_RECORDINGS);
        File dashcamDirectory = new File(publicInternalDir, VIDEO_DIRECTORY_NAME);
        if (!dashcamDirectory.exists()) {
            if (!dashcamDirectory.mkdirs()) {
                Log.e(TAG, "Failed to create dashcam directory: "
                        + dashcamDirectory.getAbsolutePath());
                return null;
            }

            boolean isReadable = dashcamDirectory.setReadable(true, false);

            if (!isReadable) {
                Log.e(TAG, "Dir created but could be make world readable : "
                        + dashcamDirectory.getAbsolutePath());
            }
        }
        return dashcamDirectory;
    }

    /**
     * Checks if a StorageVolume represents removable external storage.
     *
     * @param volume The StorageVolume to check.
     * @return True if the volume is removable and not emulated, false otherwise.
     */
    private static boolean isRemovableExternalStorage(StorageVolume volume) {
        return volume.isRemovable() && !volume.isEmulated();
    }

    /**
     * Checks if external storage is writable.
     *
     * @return True if external storage is writable, false otherwise.
     */
    private static boolean isExternalStorageWritable() {
        String state = Environment.getExternalStorageState();
        return Environment.MEDIA_MOUNTED.equals(state);
    }

    /** Checks if we have any writable removable external storage. */
    public static boolean canWriteToExternal(Context context) {
        if (context.getResources().getBoolean(R.bool.allow_internal_storage)) {
            return true;
        } else {
            StorageManager storageManager = context.getSystemService(StorageManager.class);
            List<StorageVolume> volumes = storageManager.getStorageVolumes();
            for (StorageVolume volume : volumes) {
                if (isRemovableExternalStorage(volume)
                        && Environment.MEDIA_MOUNTED.equals(volume.getState())) {
                    return true;
                }
            }
            return false;
        }
    }
}
