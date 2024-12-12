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

package com.android.car.dashcam.app;

import android.app.Application;

import com.android.car.dashcam.DashcamManager;
import com.android.car.dashcam.app.settings.ISettingsRepository;
import com.android.car.dashcam.app.settings.SettingsRepo;
import com.android.car.dashcam.app.storage.IStorageRepository;
import com.android.car.dashcam.app.storage.StorageRepo;

import dagger.Module;
import dagger.Provides;
import dagger.hilt.InstallIn;
import dagger.hilt.components.SingletonComponent;

import javax.inject.Singleton;

@Module
@InstallIn(SingletonComponent.class)
public class DashcamAppModule {

    /** Provides DashcamManager */
    @Provides
    @Singleton
    public DashcamManager provideDashcamManager(Application application) {
        return new DashcamManager(application);
    }

    /** Provides StorageRepo */
    @Provides
    @Singleton
    public IStorageRepository provideStorageRepo(Application application) {
        return new StorageRepo();
    }

    /** Provides SettingsRepo */
    @Provides
    @Singleton
    public ISettingsRepository provideSettingsRepo(Application application,
            DashcamManager dashcamManager) {
        return new SettingsRepo(application, dashcamManager);
    }
}
