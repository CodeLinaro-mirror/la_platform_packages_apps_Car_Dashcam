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

import android.util.Pair;

import androidx.lifecycle.MutableLiveData;

import com.android.car.dashcam.source.frame.CameraDescription;

import java.util.List;

public interface ISettingsRepository {
    /** Sets camera enablement state */
    void setCameraEnabled(CameraDescription camera, boolean isEnabled);
    /** returns camera enable */
    boolean isCameraEnabled(CameraDescription camera);
    /** Returns Livedata for camera enablement */
    MutableLiveData<List<Pair<CameraDescription, Boolean>>> observeCameraSettings();
    /** Returns Livedata for camera enablement */
    void unregisterSettingsObserver();
}
