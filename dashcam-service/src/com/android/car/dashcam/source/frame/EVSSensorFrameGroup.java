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

import static com.android.car.dashcam.utils.EVSCameraUtils.SERVICE_TYPE_DRIVERVIEW;
import static com.android.car.dashcam.utils.EVSCameraUtils.SERVICE_TYPE_FRONTVIEW;
import static com.android.car.dashcam.utils.EVSCameraUtils.SERVICE_TYPE_FRONT_PASSENGERSVIEW;
import static com.android.car.dashcam.utils.EVSCameraUtils.SERVICE_TYPE_LEFTVIEW;
import static com.android.car.dashcam.utils.EVSCameraUtils.SERVICE_TYPE_REARVIEW;
import static com.android.car.dashcam.utils.EVSCameraUtils.SERVICE_TYPE_REAR_PASSENGERSVIEW;
import static com.android.car.dashcam.utils.EVSCameraUtils.SERVICE_TYPE_RIGHTVIEW;
import static com.android.car.dashcam.utils.EVSCameraUtils.SERVICE_TYPE_SURROUNDVIEW;
import static com.android.car.dashcam.utils.EVSCameraUtils.SERVICE_TYPE_USER_DEFINED;

import android.car.Car;
import android.car.evs.CarEvsManager;
import android.os.IBinder;
import android.util.Log;

import com.android.car.dashcam.config.Camera;
import com.android.car.dashcam.config.Config;
import com.android.car.dashcam.source.SensorGroup;
import com.android.car.dashcam.source.SensorSource;
import com.android.car.dashcam.utils.EVSCameraUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** SensorGroup for EVS camera sensors */
public class EVSSensorFrameGroup implements SensorGroup {
    private static final String TAG = EVSSensorFrameGroup.class.getSimpleName();
    private final static String PREFIX = "evs";
    private final Config mConfig;
    private final ConcurrentHashMap<String, SensorFrameSource> mCameraTypeToProducerMap =
            new ConcurrentHashMap<>();
    private final CarEvsManager mEvsManager;

    static final List<Integer> TYPES = List.of(SERVICE_TYPE_REARVIEW, SERVICE_TYPE_SURROUNDVIEW,
            SERVICE_TYPE_FRONTVIEW, SERVICE_TYPE_LEFTVIEW, SERVICE_TYPE_RIGHTVIEW,
            SERVICE_TYPE_DRIVERVIEW, SERVICE_TYPE_FRONT_PASSENGERSVIEW,
            SERVICE_TYPE_REAR_PASSENGERSVIEW, SERVICE_TYPE_USER_DEFINED);

    public EVSSensorFrameGroup(Car car, Config config) {
        this.mConfig = config;

        mEvsManager = (CarEvsManager) car.getCarManager("car_evs_service");

        if (mEvsManager == null) {
            Log.e(TAG, "mEvsManager == null");
            return;
        }

        try {
            IBinder evsToken = mEvsManager.generateSessionToken();
            if (evsToken == null) {
                Log.e(TAG, "EVS token is null");
                evsDied();
                return;
            }
            evsToken.linkToDeath(this::evsDied, 0);
        } catch (Exception e) {
            evsDied();
        }
    }

    @Override
    public String[] getMemberIds() {
        if (mEvsManager == null) {
            Log.e(TAG, "mEvsManager == null");
            return new String[0];
        }

        return mCameraTypeToProducerMap.keySet().stream()
                .map(String::valueOf)
                .collect(Collectors.toUnmodifiableList())
                .toArray(new String[0]);
    }

    @Override
    public String[] getSupportedIds() {
        if (mEvsManager == null) {
            Log.e(TAG, "mEvsManager == null");
            return new String[0];
        }

        if (mConfig == null || mConfig.getCameraConfig() == null) {
            Log.w(TAG, "Config not available, cannot filter supported EVS IDs");
            return new String[0];
        }

        List<String> configuredCameraIds = mConfig.getCameraConfig().getCameras().stream()
                .map(camera -> camera.getId().toLowerCase(Locale.ROOT))
                .collect(Collectors.toList());

        List<String> supportedIds = new ArrayList<>();
        for (Integer type : TYPES) {
            if (mEvsManager.isSupported(type)) {
                String sensorId = buildSensorId(String.valueOf(type));
                if (configuredCameraIds.contains(sensorId.toLowerCase(Locale.ROOT))) {
                    supportedIds.add(sensorId);
                }
            }
        }

        return supportedIds.toArray(new String[0]);
    }

    @Override
    public SensorSource getOrCreate(String sensorId) {
        if (mEvsManager == null) {
            Log.e(TAG, "mEvsManager == null");
            return null;
        }

        SensorFrameSource sensorDataProducer = mCameraTypeToProducerMap.get(sensorId);

        if (sensorDataProducer == null) {
            Camera configCamera =
                    mConfig.getCameraConfig().getCameras().stream()
                            .filter(camera -> camera.getId().equals(sensorId)).
                            findAny()
                            .orElse(null);
            sensorDataProducer = new EVSSensorFrameSource(mEvsManager, parseId(sensorId),
                    configCamera);
            mCameraTypeToProducerMap.put(sensorId, sensorDataProducer);
        }

        return sensorDataProducer;
    }

    private void evsDied() {
        Log.w(TAG, "evsDied");
    }

    @Override
    public String getSensorGroupName() {
        return "EVS";
    }

    @Override
    public String getSensorName(String sensorId) {
        return EVSCameraUtils.convertToEvsString(parseId(sensorId));
    }

    @Override
    public String getPrefix() {
        return PREFIX;
    }
}
