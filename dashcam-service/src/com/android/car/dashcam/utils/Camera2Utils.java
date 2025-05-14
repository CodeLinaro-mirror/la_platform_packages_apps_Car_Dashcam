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

import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.util.Log;
import android.util.Range;
import android.util.Size;


public class Camera2Utils {

    private static final String TAG = Camera2Utils.class.getSimpleName();

    /**
     * Finds a format in the input list that is supported by our color space conversion.
     *
     * @param supportedFormats list of camera supported formats.
     * @return format supported by our color space conversion
     */
    public static int findCompatibleFormat(int[] supportedFormats) {
        for (int format : supportedFormats) {
            if (format == ImageFormat.FLEX_RGBA_8888) {
                return format;
            }
            if (format == ImageFormat.YUV_420_888) {
                return format;
            }
        }

        throw new IllegalStateException("No valid camera2 format found.");
    }

    /**
     * Finds the closest size supported by camera for format and target size.
     */
    public static Size getOptimalSize(CameraManager cameraManager, String cameraId, int width,
                                      int height, int imageFormat) {
        try {
            CameraCharacteristics characteristics = cameraManager.getCameraCharacteristics(
                    cameraId);
            StreamConfigurationMap map = characteristics.get(
                    CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);

            if (map == null) {
                Log.w(TAG, "StreamConfigurationMap is null for camera: " + cameraId);
                return new Size(width, height);
            }

            Size[] sizes = map.getOutputSizes(imageFormat);
            if (sizes == null || sizes.length == 0) {
                Log.w(TAG, "No output sizes found for camera: " + cameraId + " and format: "
                        + imageFormat);
                return new Size(width, height);
            }

            Size optimalSize = null;
            int minDiff = Integer.MAX_VALUE;

            for (Size size : sizes) {
                if (size.getWidth() == width && size.getHeight() == height) {
                    return size;
                }
                int diff = Math.abs(size.getWidth() - width) + Math.abs(size.getHeight() - height);
                if (diff < minDiff) {
                    minDiff = diff;
                    optimalSize = size;
                }
            }

            return optimalSize;

        } catch (CameraAccessException e) {
            Log.e(TAG, "Error getting camera characteristics", e);
            return new Size(width, height);
        }
    }

    /**
     * Finds the closest supported FPS range to target range.
     */
    public static Range<Integer> selectFpsRange(Range<Integer>[] availableRanges, int targetFps) {
        Range<Integer> bestRange = null;
        int bestRangeScore = Integer.MAX_VALUE;

        for (Range<Integer> range : availableRanges) {
            int lower = range.getLower();
            int upper = range.getUpper();

            int score;
            if (lower <= targetFps && targetFps <= upper) {
                score = Math.abs(upper - targetFps) + Math.abs(lower - targetFps);
            } else {
                score = Math.abs(upper - targetFps) * 2 + Math.abs(lower - targetFps) * 2;
            }

            if (score < bestRangeScore) {
                bestRangeScore = score;
                bestRange = range;
            }
        }
        if (bestRange == null) {
            bestRange = new Range<>(targetFps, targetFps);
        }

        return bestRange;
    }
}
