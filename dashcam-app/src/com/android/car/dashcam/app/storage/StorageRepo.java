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

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Log;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Storage repository, contains methods to interact with file system and volumes.
 */
public class StorageRepo implements IStorageRepository {
    private static final String TAG = StorageRepo.class.getSimpleName();

    @Override
    public List<Storage> getRemovableStorageDevices(Context context) {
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

                storageDevices.add(new Storage(name, Storage.formatBytes(usedSpace),
                        Storage.formatBytes(totalSpace), lastUsed, path, volume));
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

    @Override
    public void ejectVolume(Context context, StorageVolume volume,
            Consumer<Boolean> completeCallback) throws IllegalArgumentException {
        StorageManager storageManager = context.getSystemService(StorageManager.class);

        if (storageManager == null) {
            Log.e(TAG, "StorageManager is null");
            completeCallback.accept(false);
            return;
        }

        if (volume == null) {
            Log.e(TAG, "StorageVolume is null");
            completeCallback.accept(false);
            return;
        }

        if (Objects.equals(volume.getDirectory(), Environment.getDataDirectory())) {
            Log.e(TAG, "StorageVolume is internal");
            completeCallback.accept(false);
            return;
        }

        Intent intent = new Intent(Intent.ACTION_MEDIA_EJECT);
        Uri uri = Uri.parse("content://com.android.externalstorage/storage/" + volume.getUuid());
        intent.setData(uri);

        // Add a broadcast receiver to listen for the result of the eject operation.
        context.registerReceiver(new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (Intent.ACTION_MEDIA_EJECT.equals(action)) {
                    int resultCode = intent.getIntExtra("android.intent.extra.RESULT_CODE", 0);
                    if (resultCode == android.app.Activity.RESULT_OK) {
                        Log.d(TAG, "Storage Volume Ejected Successfully");
                        completeCallback.accept(true);
                    } else {
                        Log.w(TAG, "Storage Volume Unmount/Eject Failed: " + resultCode);
                        completeCallback.accept(false);
                    }
                    context.unregisterReceiver(this);
                }
            }
        }, new android.content.IntentFilter(Intent.ACTION_MEDIA_EJECT));

        try {
            context.startActivity(intent);
        } catch (android.content.ActivityNotFoundException e) {
            Log.w(TAG, "No activity found to handle eject intent: " + e.getMessage());
            completeCallback.accept(false);
        }
    }
}
