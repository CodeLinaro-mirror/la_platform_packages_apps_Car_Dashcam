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

package com.android.car.dashcam.app.viewmodels;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.android.car.dashcam.CarDashcamManager;

import java.util.Objects;

/** Viewmodel factory */
public class DashcamViewModelFactory implements ViewModelProvider.Factory {

    private final Application mApplication;
    private final CarDashcamManager mDashcamManager;

    public DashcamViewModelFactory(Application application, CarDashcamManager dashcamManager) {
        this.mApplication = application;
        this.mDashcamManager = dashcamManager;
    }

    @NonNull
    @Override
    public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
        if (modelClass.isAssignableFrom(DashcamViewModel.class)) {
            // Correctly cast the created ViewModel
            return Objects.requireNonNull(
                    modelClass.cast(new DashcamViewModel(mApplication, mDashcamManager)));
        } else {
            throw new IllegalArgumentException("UnknownViewModel class");
        }
    }
}
