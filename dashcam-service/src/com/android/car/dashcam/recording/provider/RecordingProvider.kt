/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.car.dashcam.recording.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import com.android.car.dashcam.utils.ExternalStorageUtils
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * A [ContentProvider] that provides access to recorded dashcam files (segments, thumbnails,
 * and playlists).
 *
 * Clients can query the provider using URIs built with [buildUriForFile].
 * This provider only supports opening files for reading.
 */
class RecordingProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        return true
    }

    override fun openTypedAssetFile(
        uri: Uri,
        mimeTypeFilter: String,
        opts: Bundle?
    ): AssetFileDescriptor? {
        val match = sUriMatcher.match(uri)
        val pathSegments = uri.pathSegments
        if (pathSegments.size < 3) {
            Log.e(TAG, "Invalid URI: $uri")
            throw FileNotFoundException("Invalid URI: $uri")
        }

        val fileName = pathSegments[2]
        Log.d(TAG, "Requested filename: $fileName")

        val baseDir = ExternalStorageUtils.getRecordingDirectory(context)
        if (baseDir == null) {
            Log.w(TAG, "Recording directory not available")
            throw FileNotFoundException("Recording directory not available")
        }

        val fileToOpen = File(baseDir, fileName)

        val logType: String = when (match) {
            MATCH_SEGMENT -> "segment"
            MATCH_THUMBNAIL -> "thumbnail"
            MATCH_PLAYLIST -> "playlist"
            else -> {
                Log.e(TAG, "Unknown URI match: $match for URI: $uri")
                throw IllegalArgumentException("Unknown URI: $uri")
            }
        }

        if (!fileToOpen.exists()) {
            Log.w(TAG, "Could not find $logType file: ${fileToOpen.absolutePath}")
            throw FileNotFoundException("Could not find $logType file: $fileName")
        }

        return try {
            val pfd = ParcelFileDescriptor.open(fileToOpen, ParcelFileDescriptor.MODE_READ_ONLY)
            AssetFileDescriptor(pfd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
        } catch (e: IOException) {
            Log.w(TAG, "Error opening $logType file: ${fileToOpen.absolutePath}", e)
            throw FileNotFoundException("Error opening $logType file: ${e.message}")
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?
    ): Cursor? {
        return null
    }

    override fun getType(uri: Uri): String? {
        val match = sUriMatcher.match(uri)
        return when (match) {
            MATCH_SEGMENT -> "video/mp4"
            MATCH_THUMBNAIL -> "image/jpeg"
            MATCH_PLAYLIST -> "text"
            else -> null
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?
    ): Int = 0

    companion object {
        private const val TAG = "RecordingProvider"

        private const val AUTHORITY = "com.android.car.dashcam.service.recordingprovider"
        private const val PATH_FILE = "file"
        const val TYPE_SEGMENT = "segment"
        const val TYPE_THUMBNAIL = "thumbnail"
        const val TYPE_PLAYLIST = "playlist"

        private const val MATCH_SEGMENT = 1
        private const val MATCH_THUMBNAIL = 2
        private const val MATCH_PLAYLIST = 3

        private val sUriMatcher = UriMatcher(UriMatcher.NO_MATCH)

        init {
            sUriMatcher.addURI(AUTHORITY, "$PATH_FILE/$TYPE_SEGMENT/*", MATCH_SEGMENT)
            sUriMatcher.addURI(AUTHORITY, "$PATH_FILE/$TYPE_THUMBNAIL/*", MATCH_THUMBNAIL)
            sUriMatcher.addURI(AUTHORITY, "$PATH_FILE/$TYPE_PLAYLIST/*", MATCH_PLAYLIST)
        }

        /**
         * Builds a content URI for accessing a specific dashcam recording file.
         *
         * @param type The type of the file ([TYPE_SEGMENT], [TYPE_THUMBNAIL], or [TYPE_PLAYLIST]).
         * @param fileName The name of the file.
         * @return The content URI for the specified file.
         */
        fun buildUriForFile(type: String?, fileName: String?): Uri {
            return Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(PATH_FILE)
                .appendPath(type)
                .appendPath(fileName)
                .build()
        }
    }
}
