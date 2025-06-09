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

import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.util.Log;

import com.android.car.dashcam.config.Camera;
import com.android.car.dashcam.config.Config;
import com.android.car.dashcam.source.SensorGroup;
import com.android.car.dashcam.source.SensorSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;


/**
 * SensorGroup for Camera2 sensors
 */
public class Camera2SensorFrameGroup extends SensorFrameGroup {

    private static final String TAG = Camera2SensorFrameGroup.class.getSimpleName();
    private final static String PREFIX = "camera2";
    private final CameraManager mCameraManager;
    private final Config mConfig;
    private final ConcurrentHashMap<String, SensorFrameSource> mCameraTypeToProducerMap =
            new ConcurrentHashMap<>();

    public Camera2SensorFrameGroup(CameraManager cameraManager, Config config) {
        mCameraManager = cameraManager;
        mConfig = config;
    }

    @Override
    public SensorSource getOrCreate(String sensorId) {
        List<String> supportedIds = Arrays.stream(getSupportedIds())
                .collect(Collectors.toList());

        if (!supportedIds.contains(sensorId)) return null;

        SensorFrameSource sensorDataProducer = mCameraTypeToProducerMap.get(sensorId);

        if (sensorDataProducer == null) {
            Camera configCamera =
                    mConfig.getCameraConfig().getCameras().stream()
                            .filter(camera -> camera.getId().equals(sensorId)).
                            findAny()
                            .orElse(null);
            sensorDataProducer =
                    new Camera2SensorFrameSource(mCameraManager, String.valueOf(parseId(sensorId)),
                            configCamera);
            mCameraTypeToProducerMap.put(sensorId, sensorDataProducer);
        }

        return sensorDataProducer;
    }

    @Override
    public String[] getMemberIds() {
        if (mCameraManager == null) {
            Log.e(TAG, "mCameraManager == null");
            return new String[0];
        }

        return mCameraTypeToProducerMap.keySet().stream()
                .collect(Collectors.toUnmodifiableList())
                .toArray(new String[0]);
    }

    @Override
    public String[] getSupportedIds() {
        List<String> supportedTypes = new ArrayList<>();

        List<String> configuredCameraIds = mConfig.getCameraConfig().getCameras().stream()
                .map(camera -> camera.getId().toLowerCase(Locale.ROOT))
                .collect(Collectors.toList());

        try {
            for (String cameraId : mCameraManager.getCameraIdList()) {
                String sensorId = buildSensorId(cameraId);
                if (configuredCameraIds.contains(sensorId)) {
                    supportedTypes.add(sensorId);
                }
            }
        } catch (CameraAccessException e) {
            Log.e(TAG, "Error getting camera characteristics", e);
        }

        return supportedTypes.toArray(new String[0]);
    }

    @Override
    public String getSensorGroupName() {
        return "Camera2";
    }

    @Override
    public String getSensorName(String sensorId) {
        int cameraId = parseId(sensorId);
        try {
            CameraCharacteristics characteristics =
                    mCameraManager.getCameraCharacteristics(String.valueOf(cameraId));

            int[] automotiveLensFacingArray;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                automotiveLensFacingArray =
                        characteristics.get(CameraCharacteristics.AUTOMOTIVE_LENS_FACING);
                Integer automotiveLocation =
                        characteristics.get(CameraCharacteristics.AUTOMOTIVE_LOCATION);
                return getAutomotiveLensFacingString(automotiveLensFacingArray, automotiveLocation);
            }

            Integer lensFacing = characteristics.get(CameraCharacteristics.LENS_FACING);
            if (lensFacing != null) {
                return getLensFacingString(lensFacing);
            } else {
                return "Camera " + cameraId; // Fallback to camera ID
            }

        } catch (CameraAccessException | IllegalArgumentException e) {
            Log.w(TAG, "Failed to get camera name: " + e);
            return "Unknown";
        }
    }

    private String getAutomotiveLensFacingString(int[] automotiveLensFacingArray,
                                                 Integer automotiveLocation) {
        StringBuilder sb = new StringBuilder();
        List<String> facingDescriptions = new ArrayList<>();

        for (int automotiveLensFacing : automotiveLensFacingArray) {
            switch (automotiveLensFacing) {
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_EXTERIOR_FRONT:
                    facingDescriptions.add("Front");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_EXTERIOR_REAR:
                    facingDescriptions.add("Rear");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_EXTERIOR_LEFT:
                    facingDescriptions.add("Left");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_EXTERIOR_RIGHT:
                    facingDescriptions.add("Right");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_EXTERIOR_OTHER:
                    facingDescriptions.add("Exterior-Other");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_INTERIOR_OTHER:
                    facingDescriptions.add("Interior-Other");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_INTERIOR_SEAT_ROW_1_LEFT:
                    facingDescriptions.add("Row1Left");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_INTERIOR_SEAT_ROW_1_CENTER:
                    facingDescriptions.add("Row1Center");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_INTERIOR_SEAT_ROW_1_RIGHT:
                    facingDescriptions.add("Row1Right");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_INTERIOR_SEAT_ROW_2_LEFT:
                    facingDescriptions.add("Row2Left");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_INTERIOR_SEAT_ROW_2_CENTER:
                    facingDescriptions.add("Row2Center");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_INTERIOR_SEAT_ROW_2_RIGHT:
                    facingDescriptions.add("Row2Right");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_INTERIOR_SEAT_ROW_3_LEFT:
                    facingDescriptions.add("Row3Left");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_INTERIOR_SEAT_ROW_3_CENTER:
                    facingDescriptions.add("Row3Center");
                    break;
                case CameraCharacteristics.AUTOMOTIVE_LENS_FACING_INTERIOR_SEAT_ROW_3_RIGHT:
                    facingDescriptions.add("Row3Right");
                    break;
                default:
                    facingDescriptions.add(String.valueOf(automotiveLensFacing));
                    break;
            }
        }

        sb.append(String.join(", ", facingDescriptions));

        if (automotiveLocation != null) {
            sb.append("-").append(getAutomotiveLocationString(automotiveLocation));
        }

        return sb.toString();
    }

    private String getAutomotiveLocationString(int automotiveLocation) {
        return switch (automotiveLocation) {
            case CameraCharacteristics.AUTOMOTIVE_LOCATION_INTERIOR -> "Interior";
            case CameraCharacteristics.AUTOMOTIVE_LOCATION_EXTERIOR_OTHER -> "Exterior-Other";
            case CameraCharacteristics.AUTOMOTIVE_LOCATION_EXTERIOR_FRONT -> "Exterior-Front";
            case CameraCharacteristics.AUTOMOTIVE_LOCATION_EXTERIOR_REAR -> "Exterior-Rear";
            case CameraCharacteristics.AUTOMOTIVE_LOCATION_EXTERIOR_LEFT -> "Exterior-Left";
            case CameraCharacteristics.AUTOMOTIVE_LOCATION_EXTERIOR_RIGHT -> "Exterior-Right";
            case CameraCharacteristics.AUTOMOTIVE_LOCATION_EXTRA_OTHER -> "Extra-Other";
            case CameraCharacteristics.AUTOMOTIVE_LOCATION_EXTRA_FRONT -> "Extra-Front";
            case CameraCharacteristics.AUTOMOTIVE_LOCATION_EXTRA_REAR -> "Extra-Rear";
            case CameraCharacteristics.AUTOMOTIVE_LOCATION_EXTRA_LEFT -> "Extra-Left";
            case CameraCharacteristics.AUTOMOTIVE_LOCATION_EXTRA_RIGHT -> "Extra-Right";
            default -> "Location Unknown: " + automotiveLocation;
        };
    }

    private String getLensFacingString(int lensFacing) {
        return switch (lensFacing) {
            case CameraCharacteristics.LENS_FACING_FRONT -> "Front";
            case CameraCharacteristics.LENS_FACING_BACK -> "Rear";
            case CameraCharacteristics.LENS_FACING_EXTERNAL -> "External";
            default -> "Unknown";
        };
    }

    @Override
    public String getPrefix() {
        return PREFIX;
    }
}
