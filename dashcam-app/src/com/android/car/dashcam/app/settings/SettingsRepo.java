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

package com.android.car.dashcam.app.settings;

import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.MutableLiveData;

import com.android.car.dashcam.DashcamManager;
import com.android.car.dashcam.source.frame.CameraDescription;

import java.util.ArrayList;
import java.util.List;

/** Implementation of ISettingsRepository */
public class SettingsRepo implements ISettingsRepository {

    private static final String CAMERA_ENABLED_SETTINGS_PREFIX = "dashcam_camera_enabled_";

    // We use a list here because postValue will drop rapid fire values - rxJava doesn't have issue
    private final MutableLiveData<List<Pair<CameraDescription, Boolean>>> mCameraSettingLiveData =
            new MutableLiveData<>();
    private final Context mContext;
    private SettingsContentObserver mSettingsObserver;

    public SettingsRepo(@NonNull Context context, @NonNull DashcamManager manager) {
        mContext = context.getApplicationContext(); // Use application context to avoid leaks

        // Initialize settings values
        readAllCameraSettings(manager.getSupportedCameras());

        // Register content observer to listen for changes
        mSettingsObserver = new SettingsContentObserver(manager,
                new Handler(Looper.getMainLooper()));

        mContext.getContentResolver().registerContentObserver(
                Settings.Global.CONTENT_URI,
                true, mSettingsObserver);
    }

    @Override
    public void setCameraEnabled(CameraDescription camera, boolean isEnabled) {
        Settings.Global.putInt(mContext.getContentResolver(),
                CAMERA_ENABLED_SETTINGS_PREFIX + camera.getName(), isEnabled ? 1 : 0);
    }

    @Override
    public boolean isCameraEnabled(CameraDescription camera) {
        boolean isEnabled = Settings.Global.getInt(mContext.getContentResolver(),
                CAMERA_ENABLED_SETTINGS_PREFIX + camera.getName(), 1) == 1;
        return isEnabled;
    }

    @Override
    public MutableLiveData<List<Pair<CameraDescription, Boolean>>> observeCameraSettings() {
        return mCameraSettingLiveData;
    }

    private void readAllCameraSettings(@Nullable List<CameraDescription> cameras) {
        if (cameras == null) return;
        List<Pair<CameraDescription, Boolean>> cameraSetting = new ArrayList<>();
        for (CameraDescription camera : cameras) {
            boolean isEnabled = isCameraEnabled(camera);
            cameraSetting.add(new Pair<>(camera, isEnabled));
        }
        mCameraSettingLiveData.postValue(cameraSetting);
    }

    // ContentObserver to listen for settings changes
    private class SettingsContentObserver extends ContentObserver {
        private final DashcamManager mDashcamManager;

        SettingsContentObserver(DashcamManager manager, Handler handler) {
            super(handler);
            this.mDashcamManager = manager;
        }

        @Override
        public void onChange(boolean selfChange, Uri uri) {
            String setting = uri.getLastPathSegment();
            if (setting != null && setting.startsWith(CAMERA_ENABLED_SETTINGS_PREFIX)) {
                readAllCameraSettings(mDashcamManager.getSupportedCameras());
            }
        }
    }

    /** Unregister the observer when no longer needed (e.g., in an onDestroy method) */
    public void unregisterSettingsObserver() {
        if (mSettingsObserver != null) {
            mContext.getContentResolver().unregisterContentObserver(mSettingsObserver);
            mSettingsObserver = null;
        }
    }
}
