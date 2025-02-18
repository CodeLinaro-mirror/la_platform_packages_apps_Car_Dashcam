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

import com.android.car.dashcam.source.SensorGroup;
import com.android.car.dashcam.source.SensorSource;
import com.android.car.dashcam.utils.EVSCameraUtils;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/** SensorGroup for EVS camera sensors */
public class EVSSensorFrameGroup implements SensorGroup {
    private static final String TAG = EVSSensorFrameGroup.class.getSimpleName();

    private final ConcurrentHashMap<Long, SensorFrameSource> mCameraTypeToProducerMap =
            new ConcurrentHashMap<>();
    private final CarEvsManager mEvsManager;

    static final List<Integer> TYPES = List.of(SERVICE_TYPE_REARVIEW, SERVICE_TYPE_SURROUNDVIEW,
            SERVICE_TYPE_FRONTVIEW, SERVICE_TYPE_LEFTVIEW, SERVICE_TYPE_RIGHTVIEW,
            SERVICE_TYPE_DRIVERVIEW, SERVICE_TYPE_FRONT_PASSENGERSVIEW,
            SERVICE_TYPE_REAR_PASSENGERSVIEW, SERVICE_TYPE_USER_DEFINED);

    public EVSSensorFrameGroup(Car car) {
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
    public long[] getMemberIds() {
        if (mEvsManager == null) {
            Log.e(TAG, "mEvsManager == null");
            return new long[0];
        }

        return mCameraTypeToProducerMap.keySet().stream().mapToLong(
                Long::longValue).toArray();
    }

    @Override
    public long[] getSupportedIds() {
        if (mEvsManager == null) {
            Log.e(TAG, "mEvsManager == null");
            return new long[0];
        }

        return TYPES
                .stream()
                .filter(mEvsManager::isSupported)
                .mapToLong(Integer::longValue)
                .toArray();
    }

    @Override
    public SensorSource getOrCreate(long sensorId) {
        if (mEvsManager == null) {
            Log.e(TAG, "mEvsManager == null");
            return null;
        }

        SensorFrameSource sensorDataProducer = mCameraTypeToProducerMap.get(sensorId);

        if (sensorDataProducer == null) {
            sensorDataProducer = new EVSSensorFrameSource(mEvsManager, sensorId);
            mCameraTypeToProducerMap.put(sensorId, sensorDataProducer);
        }

        return sensorDataProducer;
    }

    private void evsDied() {
        Log.wtf(TAG, "evsDied!!!");
    }

    @Override
    public String getSensorGroupName() {
        return "EVS";
    }

    @Override
    public String getSensorName(long id) {
        return EVSCameraUtils.convertToEvsString((int) id);
    }
}
