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

package com.android.car.dashcam.app.utils;

import android.text.TextUtils;

import java.io.File;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** Utils for playlist */
public class PlaylistUtils {

    /** Converts milliseconds to LocalDateTime */
    public static LocalDateTime extractTimestamp(long msTimeStamp) {
        Instant instant = Instant.ofEpochMilli(msTimeStamp);
        try {
            return LocalDateTime.ofInstant(instant, ZoneId.systemDefault());
        } catch (DateTimeParseException e) {
            return LocalDateTime.MIN; // Or another default value
        }
    }

    /** Extracts the timestamp from the m3u8 playlist filename */
    public static LocalDateTime extractTimestamp(String filePath) {
        File file = new File(filePath);
        String fileName = file.getName();
        String[] parts = fileName.split("-");
        String timestampString = parts[1];
        try {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
            return LocalDateTime.parse(timestampString, formatter);
        } catch (DateTimeParseException e) {
            return LocalDateTime.MIN;
        }
    }

    /** Extracts the camera type from the m3u8 playlist filename */
    public static String extractCamera(String filePath) {
        File file = new File(filePath);
        String fileName = file.getName();

        if (TextUtils.isEmpty(fileName)) {
            return "Unknown";
        }

        String[] parts = fileName.split("-");
        if (parts.length > 0) {
            return parts[0];
        } else {
            return "Unknown";
        }
    }

    /** Extracts the recording session ID from the m3u8 playlist filename */
    public static long extractSession(String filePath) {
        File file = new File(filePath);
        String fileName = file.getName();
        String[] parts = fileName.split("-");
        if (parts.length == 3) {
            return Long.parseLong(parts[2]);
        } else {
            return -1;
        }
    }

    /** Extracts the recording group ID from the segment filename */
    public static long extractGroup(String filePath) {
        File file = new File(filePath);
        String fileName = file.getName();
        String[] parts = fileName.split("-");
        if (parts.length == 3) {
            return Long.parseLong(parts[2]);
        } else {
            return -1;
        }
    }
}
