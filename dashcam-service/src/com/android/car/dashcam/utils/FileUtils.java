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

import android.os.Environment;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/** File utils */
public class FileUtils {

    private static final String TAG = FileUtils.class.getSimpleName();

    /**
     * Gets or creates a file descriptor for a new file in the specified directory.
     *
     * @param directory The directory where the file should be created.s
     * @param fileName  The name of the file to create.
     * @return The file for the created or existing file.
     * @throws IOException If there's an error creating the file or directory.
     */
    public static File getOrCreateFile(@Nullable File directory, @NonNull String fileName)
            throws IOException {
        if (directory == null) throw new IOException("Directory null");

        // Ensure the directory exists
        if (!directory.exists()) {
            if (!directory.mkdirs()) {
                Log.w(TAG, "Failed to create dir: " + directory);
            }
        }

        // Sanitize the file name by removing invalid characters
        String sanitizedFileName = fileName.replaceAll("[\\\\/:*?\"<>|]", "-");

        if (!sanitizedFileName.equals(fileName)) {
            Log.w(TAG, String.format(Locale.getDefault(),
                    "getOrCreateFile sanitized filename from: %s to: %s",
                    fileName, sanitizedFileName));
        }

        File file = new File(directory, sanitizedFileName);
        // Create the file if it doesn't exist
        if (!file.exists()) {
            if (!file.createNewFile()) {
                Log.w(TAG, "Failed to create file: " + file);
            }
        }

        boolean isReadable = file.setReadable(true, false);

        if (!isReadable) {
            Log.w(TAG, "File created but could be make world readable : "
                    + file.getAbsolutePath());
        }
        return file;
    }

    /** Deletes file */
    public static boolean deleteFile(File file) throws IOException {
        if (file.exists()) {
            if (!file.delete()) {
                Log.w(TAG, "Failed to delete file: " + file);
            }
        } else {
            Log.i(TAG, "File does not exist, cannot delete: " + file);
        }
        return true;
    }

    /**
     * Makes the dir if needed.
     *
     * @return The File object representing the video directory, or null if not available.
     */
    public static File mkdir(String location) {
        if (location == null) {
            Log.w(TAG, "Location was null");
            return null;
        }

        File file = new File(location);
        if (!file.exists() && !file.mkdirs()) {
            if (!Environment.isExternalStorageManager()) {
                Log.w(TAG, "Failed mkdir, no write permission : " + file.getAbsolutePath());
                return null;
            } else {
                Log.w(TAG, "Failed mkdir, but write permissions given : "
                        + file.getAbsolutePath());
            }
            return null;
        }
        boolean isReadable = file.setReadable(true, false);

        if (!isReadable) {
            Log.w(TAG, "File created but could be make world readable : "
                    + file.getAbsolutePath());
        }
        return file;
    }

    /** Copies files */
    public static void copyFile(File source, File destination) throws IOException {
        try (
                InputStream in = new FileInputStream(source);
                OutputStream out = new FileOutputStream(destination)) {

            // Transfer bytes from in to out
            byte[] buffer = new byte[1024];
            int length;
            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);

            }
        }
    }
}
