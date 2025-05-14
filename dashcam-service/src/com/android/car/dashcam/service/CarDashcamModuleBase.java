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

package com.android.car.dashcam.service;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Build;
import android.util.Log;

import androidx.core.content.PermissionChecker;

import com.android.car.dashcam.source.SensorGroup;
import com.android.car.dashcam.source.SensorSource;
import com.android.car.dashcam.utils.SensorUtils;
import com.android.car.dashcam.utils.SessionIdGenerator;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Base class for Dashcam module implementations.
 */
public abstract class CarDashcamModuleBase {
    public static String TAG = CarDashcamModuleBase.class.getSimpleName();
    Map<Long, String> mSessionPackageMap = new HashMap<>();

    /** Enforces the list of permissions for callers UID, PID */
    void enforcePermissions(Context context, String... permissions) {
        if ("eng".equals(Build.TYPE) || "userdebug".equals(Build.TYPE)) {
            Log.w(TAG, "Skipping permission checks in userdebug/eng build");
            return;
        }

        int callingUid = Binder.getCallingUid();
        int callingPid = Binder.getCallingPid();
        String callingPackage = context.getPackageManager().getNameForUid(callingUid);
        for (String permission : permissions) {
            boolean isGranted = PermissionChecker.checkPermission(context, permission, callingPid,
                    callingUid, callingPackage) == PackageManager.PERMISSION_GRANTED;
            Log.i(TAG, String.format("callingUid : %d callingPid: %d callingPackage: %s asking for"
                            + " permission: %s isGranted: %b", callingUid, callingPid,
                    callingPackage,
                    permission, isGranted));
            if (!isGranted) {
                Log.e(TAG, String.format("Permission %s not granted to package: %s PID: %d UID:%d",
                        permission, callingPackage, callingPid, callingUid));
            }
        }
    }

    /** Searches all passed in sensorGroups for supplied sensorId. */
    public SensorSource getSource(String sensorId, List<SensorGroup> sensorGroups) {
        // Find source group with ID.
        Optional<SensorGroup> sensorGroup = SensorUtils.getSensorGroupForId(sensorId, sensorGroups);

        // get or create source from group.
        SensorSource sensorSource;
        if (sensorGroup.isPresent()) {
            sensorSource = sensorGroup.get().getOrCreate(sensorId);
        } else {
            return null;
        }

        return sensorSource;
    }

    /** Searches all passed in sensorGroups for supplied sensorId. */
    public SensorGroup getSourceGroup(String sensorId, List<SensorGroup> sensorGroups) {
        Optional<SensorGroup> sensorGroup = SensorUtils.getSensorGroupForId(sensorId, sensorGroups);
        return sensorGroup.orElse(null);
    }

    /** Returns a unique long sessionId */
    public long generateSessionId() {
        return SessionIdGenerator.generateUniqueSessionId();
    }

    /** Creates a record of package to sessionId */
    abstract long recordSessionId();
}
