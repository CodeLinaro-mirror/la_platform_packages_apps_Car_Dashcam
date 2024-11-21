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
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;

import com.android.car.dashcam.recording.playlist.PlaylistMetaDataElement;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ShareUtils {
    private static final String TAG = ShareUtils.class.getName();
    private static final int MAX_SAMPLE_SIZE = 4 * 1024 * 1024; // 4MB


    /** Combines all the segments in the m3u8 file into a single mp4 file. */
    public static String combineMp4Segments(Context context, List<String> segmentFilePaths,
            String outputFilePath) {
        try {

            if (segmentFilePaths == null || segmentFilePaths.isEmpty()) {
                return null;
            }

            MediaMuxer muxer = new MediaMuxer(outputFilePath,
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            // Track for mapping segments to tracks
            Map<Integer, Integer> trackMap = new HashMap<>();

            // Add all tracks before starting the muxer
            for (String segmentPath : segmentFilePaths) {
                MediaExtractor extractor = new MediaExtractor();
                extractor.setDataSource(context, Uri.fromFile(new File(segmentPath)), null);

                // Get track information
                for (int i = 0; i < extractor.getTrackCount(); i++) {
                    MediaFormat trackFormat = extractor.getTrackFormat(i);
                    trackMap.computeIfAbsent(i, it -> muxer.addTrack(trackFormat));
                }
            }

            muxer.start(); // Start the muxer after adding all tracks

            // Now write sample data for each track
            long segmentStartTime = 0;
            for (String segmentPath : segmentFilePaths) {
                MediaExtractor extractor = new MediaExtractor();
                extractor.setDataSource(context, Uri.fromFile(new File(segmentPath)), null);

                long lastSampleTime = 0;

                for (int i = 0; i < extractor.getTrackCount(); i++) {
                    int trackIndex = trackMap.get(i);
                    extractor.selectTrack(i);

                    ByteBuffer buffer = ByteBuffer.allocate(MAX_SAMPLE_SIZE);
                    MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();

                    while (true) {
                        int sampleSize = extractor.readSampleData(buffer, 0);
                        if (sampleSize < 0) {
                            break; // End of file reached
                        }

                        bufferInfo.offset = 0;
                        bufferInfo.size = sampleSize;

                        long sampleTime = extractor.getSampleTime();
                        long presentationTimeUs = Math.max(segmentStartTime,
                                sampleTime + segmentStartTime);
                        bufferInfo.presentationTimeUs = presentationTimeUs;

                        bufferInfo.flags = extractor.getSampleFlags();

                        muxer.writeSampleData(trackIndex, buffer, bufferInfo);
                        extractor.advance();

                        lastSampleTime = presentationTimeUs;
                    }
                    extractor.unselectTrack(i);
                }

                segmentStartTime = lastSampleTime;

                extractor.release();
            }

            muxer.stop();
            muxer.release();

            return outputFilePath;
        } catch (IOException e) {
            Log.e(TAG, "Error combining MP4 segments", e);
            return null;
        }
    }

    /** Converts the m3u8 into human readable JSON */
    public static String convertM3u8ToJson(List<PlaylistMetaDataElement> metaDataElements) {
        try {
            JSONObject json = getJSONObjectFromM3u8(metaDataElements);
            return json.toString(2);
        } catch (JSONException e) {
            Log.e(TAG, "Error converting M3U8 to JSON", e);
            return null;
        }
    }

    @NonNull
    private static JSONObject getJSONObjectFromM3u8(List<PlaylistMetaDataElement> playlistMetaData)
            throws JSONException {

        JSONObject json = new JSONObject();
        JSONArray timeline = new JSONArray();

        for (PlaylistMetaDataElement element : playlistMetaData) {
            JSONObject elementData = new JSONObject();
            elementData.put("timestamp", element.getEventTimestampMs());
            elementData.put("trigger", element.getEventName());
            timeline.put(elementData);
        }

        json.put("timeline", timeline);
        return json;
    }
}
