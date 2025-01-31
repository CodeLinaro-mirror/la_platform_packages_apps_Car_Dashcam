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

package com.android.car.dashcam.sink.data;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.RemoteException;
import android.util.Log;

import androidx.core.app.ActivityCompat;

import com.android.car.dashcam.recording.ErrorStatus;
import com.android.car.dashcam.recording.RecordingRequest;
import com.android.car.dashcam.recording.RecordingRequestBuilder;
import com.android.car.dashcam.service.IRecorderModule;

import java.time.Instant;
import java.util.List;

/**
 * Creates and sends {@link com.android.car.dashcam.recording.RecordingRequest}
 * from {@link Trigger}. Checks trigger cooldown before sending.
 */
public class TriggerDispatcher {
    private static final String TAG = "dashcam-TriggerDispatcher";
    private final IRecorderModule mRecordingService;
    private final LocationManager mLocationManager;
    private final Context mContext;

    /** Supplied Recording Service will be used for RecordingRequests */
    public TriggerDispatcher(Context context, IRecorderModule recordingService,
            LocationManager locationManager) {
        mContext = context;
        mRecordingService = recordingService;
        mLocationManager = locationManager;
    }

    /** Creates RecordingRequest from Trigger and sends to RecordingService. */
    public long[] dispatch(Trigger<?> trigger) throws RemoteException {
        Location location = null;

        if (ActivityCompat.checkSelfPermission(mContext,
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission(mContext,
                Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            location = mLocationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
        }

        List<RecordingRequest> recordingRequests = new RecordingRequestBuilder(
                trigger.mTriggerDesc)
                .setLocation(location)
                .build();

        if (mRecordingService == null) {
            Log.e(TAG, "Recording binder null!");
            return new long[]{ErrorStatus.INVALID_SERVICE};
        }

        Instant now = Instant.now();
        long currentTime = now.toEpochMilli();

        if ((trigger.getLastTriggerTimeStamp() + trigger.mTriggerCooldown) > currentTime) {
            Log.i(TAG, "Trigger rejected, in cooldown: " + trigger);
            return new long[]{ErrorStatus.RECORDING};
        }

        long[] results = mRecordingService.startRecordings(recordingRequests);

        boolean anyError = false;
        for (long result : results) {
            if (result < 0) {
                anyError = true;
                break;
            }
        }

        if (!anyError) {
            trigger.setLastTriggerTimeStamp(currentTime);
        }

        return results;
    }
}
