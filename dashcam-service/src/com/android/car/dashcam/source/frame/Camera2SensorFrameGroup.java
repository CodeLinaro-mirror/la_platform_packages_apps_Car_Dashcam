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

package com.android.car.dashcam.source.frame;

import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.util.Log;
import android.util.Size;

import com.android.car.dashcam.source.SensorSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;


/** SensorGroup for Camera2 sensors */
public class Camera2SensorFrameGroup extends SensorFrameGroup {

    private static final String TAG = Camera2SensorFrameSource.class.getSimpleName();
    private final CameraManager mCameraManager;
    private final ConcurrentHashMap<Integer, SensorFrameSource> mCameraTypeToProducerMap =
            new ConcurrentHashMap<>();

    static final int CAMERA = 0;
    static final int LENS = 1;

    public Camera2SensorFrameGroup(CameraManager cameraManager) {
        mCameraManager = cameraManager;
    }

    @Override
    public SensorSource getOrCreate(long sensorId) {

        try {
            int[] decodedSensorId = decodeId((int) sensorId);

            if (decodedSensorId[CAMERA] < 0) {
                return null;
            }

            Size[] sizes = mCameraManager
                    .getCameraCharacteristics(String.valueOf(decodedSensorId[CAMERA]))
                    .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    .getOutputSizes(SurfaceTexture.class);

            Size size = sizes[0];

            SensorFrameSource sensorDataProducer = mCameraTypeToProducerMap.get(sensorId);

            if (sensorDataProducer == null) {
                sensorDataProducer = new Camera2SensorFrameSource(mCameraManager, sensorId, size);
                mCameraTypeToProducerMap.put((int) sensorId, sensorDataProducer);
            }

            return sensorDataProducer;
        } catch (CameraAccessException e) {
            Log.e(TAG, "CameraAccessException: " + e);
            return null;
        }
    }

    @Override
    public long[] getMemberIds() {
        if (mCameraManager == null) {
            Log.e(TAG, "mCameraManager == null");
            return new long[0];
        }

        return mCameraTypeToProducerMap.keySet().stream()
                .mapToLong(Integer::longValue)
                .toArray();
    }

    @Override
    public long[] getSupportedIds() {
        List<Integer> supportedTypes = new ArrayList<>();

        try {
            int index = 0;
            for (String cameraId : mCameraManager.getCameraIdList()) {
                CameraCharacteristics characteristics = mCameraManager.getCameraCharacteristics(
                        cameraId);

                Integer lensFacing = characteristics.get(CameraCharacteristics.LENS_FACING);
                if (lensFacing != null) {
                    int uniqueId = encodeId(index, lensFacing);
                    supportedTypes.add(uniqueId);
                }
                index++;
            }
        } catch (CameraAccessException e) {
            Log.e(TAG, "Error getting camera characteristics", e);
        }

        // Convert the list to an array
        return supportedTypes.stream()
                .mapToLong(i -> i)
                .toArray();
    }

    @Override
    public String getSensorGroupName() {
        return "Camera2";
    }

    @Override
    public String getSensorName(long id) {
        int[] decodedId = decodeId((int) id);
        int cameraIndex = decodedId[CAMERA];
        int lens = decodedId[LENS];
        try {

            if (cameraIndex < 0) {
                return "Invalid";
            }

            return String.format(Locale.getDefault(), "Camera:%s-Lens:%s",
                    mCameraManager.getCameraIdList()[cameraIndex], getLensFacingString(lens));
        } catch (CameraAccessException e) {
            return String.format(Locale.getDefault(), "Camera:%d-Lens:%s", cameraIndex,
                    getLensFacingString(lens));
        }
    }

    // Encoding and decoding methods
    private int encodeId(int cameraType, int lensFacing) {
        int cameraNumber = cameraType + 1; // Camera numbers start from 1
        return cameraNumber * 1000 + lensFacing * 10 + 1; // Add 1 to start from 1001
    }

    static int[] decodeId(int uniqueId) {
        int lensFacing = (uniqueId % 1000) / 10; // No need to subtract anything
        int cameraNumber = (uniqueId / 1000);
        int cameraId = cameraNumber - 1; // Convert back to 0-based index
        return new int[]{cameraId, lensFacing};
    }

    private String getLensFacingString(int lensFacing) {
        return switch (lensFacing) {
            case CameraCharacteristics.LENS_FACING_FRONT -> "Front";
            case CameraCharacteristics.LENS_FACING_BACK -> "Back";
            case CameraCharacteristics.LENS_FACING_EXTERNAL -> "External";
            default -> "Unknown";
        };
    }
}
