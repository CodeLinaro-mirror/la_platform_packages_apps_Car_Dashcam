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

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.text.TextUtils;
import android.util.Log;

import com.android.car.dashcam.service.R;

import java.io.File;
import java.util.List;

/** External removable storage utils */
public class ExternalStorageUtils {
    private static final String TAG = ExternalStorageUtils.class.getSimpleName();

    /**
     * Gets the directory path for saving video files on removable external storage.
     *
     * @param context The application context.
     * @return The File object representing the video directory, or null if not available.
     */
    public static File getRecordingDirectory(Context context) {
        boolean allowInternal = context.getResources().getBoolean(R.bool.allow_internal_storage);

        String directoryName = context.getResources().getString(R.string.save_location);

        if (TextUtils.isEmpty(directoryName)) {
            directoryName = "dashcam";
        }

        File removableDir = getRemovableStorageDirectory(context, directoryName);
        if (removableDir != null) {
            return removableDir;
        } else if (!allowInternal) {
            return null;
        }

        File internalDir = getInternalStorageDirectory(directoryName);
        if (internalDir != null) {
            Log.i(TAG, "No removable external storage found. Defaulting to internal storage: "
                            + internalDir.getAbsolutePath());
            return internalDir;
        }

        Log.e(TAG, "No suitable storage found.");
        return null;
    }

    private static File getRemovableStorageDirectory(Context context, String directoryName) {
        StorageManager storageManager = context.getSystemService(StorageManager.class);

        List<StorageVolume> volumes = storageManager.getStorageVolumes();

        for (StorageVolume volume : volumes) {
            if (isRemovableExternalStorage(volume)
                    && Environment.MEDIA_MOUNTED.equals(volume.getState())) {

                File publicDir = new File(volume.getDirectory(), Environment.DIRECTORY_RECORDINGS);
                if (!publicDir.exists()) {
                    Log.e(TAG, "External storage not available.");
                    return null;
                }


                File recordingDir = new File(publicDir, directoryName);

                if (!recordingDir.exists() && !recordingDir.mkdirs()) {
                    Log.e(TAG, "Failed to create recording directory: "
                            + recordingDir.getAbsolutePath());
                    return null;
                }

                // TODO: Remove once we have multi client fully implemented.
                @SuppressLint("SetWorldReadable")
                boolean isReadable = recordingDir.setReadable(true, false);

                if (!isReadable) {
                    Log.i(TAG, "Dir created but could not make world readable : "
                            + recordingDir.getAbsolutePath());
                }

                return recordingDir;
            }
        }
        return null;
    }

    private static File getInternalStorageDirectory(String directoryName) {
        File publicDir = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_RECORDINGS);

        if (!publicDir.exists() && !publicDir.mkdirs()) {
            Log.e(TAG,
                    "Failed to create root recordings directory: " + publicDir.getAbsolutePath());
            return null;
        }

        File recordingDir = new File(publicDir, directoryName);

        if (!recordingDir.exists() && !recordingDir.mkdirs()) {
            Log.e(TAG, "Failed to create recording directory: " + recordingDir.getAbsolutePath());
            return null;
        }

        // TODO: Remove once we have multi client fully implemented.
        @SuppressLint("SetWorldReadable")
        boolean isReadable = recordingDir.setReadable(true, false);

        if (!isReadable) {
            Log.i(TAG, "Dir created but could not make world readable : "
                    + recordingDir.getAbsolutePath());
        }

        return recordingDir;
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
    public static boolean isExternalStorageWritable() {
        String state = Environment.getExternalStorageState();
        return Environment.MEDIA_MOUNTED.equals(state);
    }
}
