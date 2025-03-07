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

package com.android.car.dashcam.app.storage;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import androidx.lifecycle.MutableLiveData;

import java.util.List;

/**
 * Receives volume mounting intents
 */
public class StorageUpdateReceiver extends BroadcastReceiver {

    private final MutableLiveData<List<Storage>> mStorageDevicesLiveData;

    public StorageUpdateReceiver(MutableLiveData<List<Storage>> storageDevicesLiveData) {
        mStorageDevicesLiveData = storageDevicesLiveData;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (Intent.ACTION_MEDIA_MOUNTED.equals(action)
                || Intent.ACTION_MEDIA_UNMOUNTED.equals(action)
                || Intent.ACTION_MEDIA_EJECT.equals(action)) {

            // Update the LiveData with the new list of storage devices
            List<Storage> updatedStorageDevices =
                    new StorageRepo().getRemovableStorageDevices(context);
            mStorageDevicesLiveData.postValue(updatedStorageDevices);
        }
    }

    /** Returns the intent filter */
    public static IntentFilter getIntentFilter() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_MEDIA_MOUNTED);
        filter.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        filter.addAction(Intent.ACTION_MEDIA_EJECT);
        // Important to receive broadcasts about media on external storage
        filter.addDataScheme("file");
        return filter;
    }
}
