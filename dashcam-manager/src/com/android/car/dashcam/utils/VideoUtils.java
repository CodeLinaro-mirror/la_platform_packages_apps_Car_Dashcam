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

package com.android.car.dashcam.utils;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.util.Log;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class VideoUtils {
    private static final String TAG = VideoUtils.class.getName();

    private static final int MAX_SAMPLE_SIZE = 8 * 1024 * 1024; // 8MB

    /** Combines all the segments in the m3u8 file into a single mp4 file. Blocks thread */
    public static String combineMp4Segments(Context context, Set<Uri> segmentFileUris,
            String outputFilePath) {
        try {
            if (segmentFileUris == null || segmentFileUris.isEmpty()) {
                return null;
            }

            MediaMuxer muxer = new MediaMuxer(outputFilePath,
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            // Track for mapping segments to tracks
            Map<Integer, Integer> trackMap = new HashMap<>();

            // Collect all track formats first
            for (Uri segmentUri : segmentFileUris) {
                MediaExtractor extractor = new MediaExtractor();
                try {
                    extractor.setDataSource(context, segmentUri, null);
                    for (int i = 0; i < extractor.getTrackCount(); i++) {
                        MediaFormat trackFormat = extractor.getTrackFormat(i);
                        trackMap.putIfAbsent(i, muxer.addTrack(trackFormat)); 
                    }
                } catch (IOException e) {
                    Log.e(TAG, "Error reading track info for " + segmentUri, e);
                    // Handle error, maybe skip this segment
                } finally {
                    extractor.release();
                }
            }

            muxer.start();

            long segmentStartTime = 0;
            for (Uri segmentUri : segmentFileUris) {
                MediaExtractor extractor = new MediaExtractor();
                try {
                    extractor.setDataSource(context, segmentUri, null);
                    long lastSampleTime = 0;

                    for (int i = 0; i < extractor.getTrackCount(); i++) {
                        Integer trackIndex = trackMap.get(i);
                        if (trackIndex == null) continue; // Skip if track wasn't added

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
                            long presentationTimeUs = segmentStartTime + sampleTime;
                            bufferInfo.presentationTimeUs = presentationTimeUs;
                            bufferInfo.flags = extractor.getSampleFlags();
                            muxer.writeSampleData(trackIndex, buffer, bufferInfo);
                            extractor.advance();
                            lastSampleTime = presentationTimeUs;
                        }
                        extractor.unselectTrack(i);
                    }
                    segmentStartTime = lastSampleTime;
                } catch (IOException e) {
                    Log.e(TAG, "Error processing segment " + segmentUri, e);
                    // Handle error, maybe skip this segment
                } finally {
                    extractor.release();
                }
            }

            muxer.stop();
            muxer.release();

            return outputFilePath;
        } catch (IOException e) {
            Log.e(TAG, "Error combining MP4 segments", e);
            return null;
        }
    }
}
