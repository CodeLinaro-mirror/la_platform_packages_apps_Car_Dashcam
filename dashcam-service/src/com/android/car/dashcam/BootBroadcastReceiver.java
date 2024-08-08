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

package com.android.car.dashcam;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.util.Log;

import com.android.car.dashcam.service.CarDashcamService;
import com.android.car.dashcam.service.R;

/**
 * Broadcast receiver listens to BOOT_COMPLETED. If boot_startup_enabled is set to true, will start
 * {@link CarDashcamService}.
 */
public class BootBroadcastReceiver extends BroadcastReceiver {
    public static final String TAG = BootBroadcastReceiver.class.getSimpleName();

    @Override
    public void onReceive(Context context, Intent intent) {
        boolean isBootStartupEnabled =
                context.getResources().getBoolean(R.bool.boot_startup_enabled);
        Log.v(TAG, String.format("BootStartupEnabled %b with action: %s",
                isBootStartupEnabled, intent.getAction()));
        if (isBootStartupEnabled) {
            String incomingAction = intent.getAction();
            if (!TextUtils.isEmpty(incomingAction)
                    && incomingAction.equals("android.intent.action.BOOT_COMPLETED")) {
                Intent serviceIntent = new Intent(context, CarDashcamService.class);
                intent.setAction("android.intent.action.dashcam_service");
                ComponentName componentName = context.startForegroundService(serviceIntent);
                if (componentName != null) {
                    Log.v(TAG, "Attempting to start component: "
                            + componentName.flattenToShortString());
                } else {
                    Log.e(TAG, "Failed to start CarDashcamService, componentName is null");
                }
            }
        }
    }
}
