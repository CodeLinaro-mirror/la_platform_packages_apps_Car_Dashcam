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

package com.android.car.dashcam.utils;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;

import java.io.UnsupportedEncodingException;

/** Utils for Video Codecs. */
public class VideoEncoderUtils {

    private static final String TAG = VideoEncoderUtils.class.getSimpleName();

    /**
     * Returns a {@link MediaFormat} for the supplied parameters.
     *
     * @param mimeType    e.g. "video/avc"
     * @param width       requested width
     * @param height      requested height
     * @param colorFormat requested color format
     * @param bitrate     requested bitrate
     * @return MediaType for the supplied parameters.
     */
    public static MediaFormat getMediaFormat(String mimeType, int width, int height,
            int colorFormat, int bitrate, int iFrame, int frameRate) {
        MediaFormat format = MediaFormat.createVideoFormat(mimeType, width, height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat);
        format.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, iFrame);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, frameRate);
        return format;
    }

    /**
     * Returns a hardware accelerated codec for the desired mimetype and {@link MediaFormat}.
     *
     * <p>If no hardware accelerated codec exists, returns a fallback codec.
     *
     * @return Codec for supplied mimetype and MediaFormat
     * @throws RuntimeException If no encoder is found.
     */
    public static String getPreferredCodec(String mimeType, MediaFormat desiredFormat)
            throws UnsupportedEncodingException {
        MediaCodecList codecList = new MediaCodecList(MediaCodecList.ALL_CODECS);
        for (MediaCodecInfo codecInfo : codecList.getCodecInfos()) {
            if (!codecInfo.isEncoder()) continue;

            String[] types = codecInfo.getSupportedTypes();
            for (String type : types) {
                if (type.equalsIgnoreCase(mimeType)) {
                    MediaCodecInfo.CodecCapabilities capabilities =
                            codecInfo.getCapabilitiesForType(mimeType);
                    boolean isHardwareAccelerated = codecInfo.isHardwareAccelerated();
                    // Check if codec supports desired format and is hardware-accelerated
                    if (capabilities.isFormatSupported(desiredFormat) && isHardwareAccelerated) {
                        return codecInfo.getName(); // Found preferred codec
                    }
                }
            }
        }

        // Fallback: choose a codec that supports the desired format (not necessarily
        // hardware-accelerated)
        for (MediaCodecInfo codecInfo : codecList.getCodecInfos()) {
            if (!codecInfo.isEncoder()) continue;

            String[] types = codecInfo.getSupportedTypes();
            for (String type : types) {
                if (type.equalsIgnoreCase(mimeType)) {
                    MediaCodecInfo.CodecCapabilities capabilities =
                            codecInfo.getCapabilitiesForType(mimeType);
                    if (capabilities.isFormatSupported(desiredFormat)) {
                        return codecInfo.getName(); // Found fallback codec
                    }
                }
            }
        }

        throw new UnsupportedEncodingException(
                "No suitable encoder found for mimeType: " + mimeType);
    }
}
