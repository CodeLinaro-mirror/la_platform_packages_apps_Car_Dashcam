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
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Log;

import androidx.lifecycle.MutableLiveData;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Receives volume mounting intents
 */
public class StorageUpdateReceiver extends BroadcastReceiver {

    private static final String TAG = "StorageUpdateReceiver";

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

            Log.d(TAG, "Storage update received: " + action);

            // Update the LiveData with the new list of storage devices
            List<Storage> updatedStorageDevices = getRemovableStorageDevices(context);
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

    private List<Storage> getRemovableStorageDevices(Context context) {
        List<Storage> storageDevices = new ArrayList<>();
        StorageManager storageManager = context.getSystemService(StorageManager.class);

        // Get list of mounted external storage devices
        List<StorageVolume> storageVolumes = storageManager.getStorageVolumes();

        for (StorageVolume volume : storageVolumes) {
            // Check if the volume is removable and mounted
            if (volume.isRemovable() && volume.getState().equals(Environment.MEDIA_MOUNTED)) {
                File path = volume.getDirectory();
                String name = volume.getDescription(context);
                StatFs stat = new StatFs(path.getPath());
                long blockSize = stat.getBlockSizeLong();
                long totalBlocks = stat.getBlockCountLong();
                long availableBlocks = stat.getAvailableBlocksLong();

                long totalSpace = totalBlocks * blockSize;
                long usedSpace = (totalBlocks - availableBlocks) * blockSize;

                // Format the last modified time
                SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",
                        Locale.getDefault());
                String lastUsed = dateFormat.format(new Date(path.lastModified()));

                storageDevices.add(
                        new Storage(name, Storage.formatBytes(usedSpace),
                                Storage.formatBytes(totalSpace),
                                lastUsed,
                                path, volume));
            }
        }

        // If no removable storage is found, add internal storage
        if (storageDevices.isEmpty()) {
            File internalStorage = Environment.getDataDirectory();
            String name = "Internal Storage";
            StatFs stat = new StatFs(internalStorage.getPath());
            long blockSize = stat.getBlockSizeLong();
            long totalBlocks = stat.getBlockCountLong();
            long availableBlocks = stat.getAvailableBlocksLong();

            long totalSpace = totalBlocks * blockSize;
            long usedSpace = (totalBlocks - availableBlocks) * blockSize;

            // Format the last modified time
            SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",
                    Locale.getDefault());
            String lastUsed = dateFormat.format(new Date(internalStorage.lastModified()));

            storageDevices.add(
                    new Storage(name, Storage.formatBytes(usedSpace),
                            Storage.formatBytes(totalSpace),
                            lastUsed,
                            internalStorage, null));
        }

        return storageDevices;
    }
}
