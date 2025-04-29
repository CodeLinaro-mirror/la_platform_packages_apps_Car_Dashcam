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

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.util.Log;

import com.android.car.dashcam.app.R;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Storage repository, contains methods to interact with file system and volumes.
 */
public class StorageRepo implements IStorageRepository {
    private static final String TAG = StorageRepo.class.getSimpleName();
    private static final String DEFAULT_VOLUME_LABEL = "NODE NAME";

    public static final int STORAGE_NONE_FOUND = 0;
    public static final int STORAGE_INTERNAL_ONLY = -1;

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

                String storageName = "";
                String userLabel = volume.getDescription(context);
                if (userLabel != null
                        && !userLabel.isEmpty()
                        && !userLabel.equals(DEFAULT_VOLUME_LABEL)) {
                    storageName = userLabel;
                } else {
                    String uuid = volume.getUuid();
                    if (uuid != null && !uuid.isEmpty()) {
                        storageName = uuid.substring(0, 8);
                    }
                }

                StatFs stat = new StatFs(path.getPath());
                long blockSize = stat.getBlockSizeLong();
                long totalBlocks = stat.getBlockCountLong();
                long availableBlocks = stat.getAvailableBlocksLong();

                long totalSpace = totalBlocks * blockSize;
                long usedSpace = (totalBlocks - availableBlocks) * blockSize;

                storageDevices.add(new Storage(storageName, Storage.formatBytes(usedSpace),
                        Storage.formatBytes(totalSpace), findLatestM3u8ModificationTime(path), path,
                        volume));
            }
        }

        // If no removable storage is found, add internal storage
        if (storageDevices.isEmpty()) {
            File internalStorage = Environment.getDataDirectory();
            String name = context.getString(R.string.settings_storage_internal_name);
            StatFs stat = new StatFs(internalStorage.getPath());
            long blockSize = stat.getBlockSizeLong();
            long totalBlocks = stat.getBlockCountLong();
            long availableBlocks = stat.getAvailableBlocksLong();

            long totalSpace = totalBlocks * blockSize;
            long usedSpace = (totalBlocks - availableBlocks) * blockSize;

            storageDevices.add(
                    new Storage(name, Storage.formatBytes(usedSpace),
                            Storage.formatBytes(totalSpace),
                            STORAGE_INTERNAL_ONLY,
                            internalStorage, null));
        }

        return storageDevices;
    }

    @Override
    public void ejectVolume(Activity activity, StorageVolume volume,
            Consumer<Boolean> completeCallback) throws IllegalArgumentException {
        StorageManager storageManager = activity.getSystemService(StorageManager.class);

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

        // Add a broadcast receiver to listen for the result of the eject operation.
        activity.registerReceiver(new android.content.BroadcastReceiver() {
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
            Intent intentMediaEject = new Intent(Intent.ACTION_MEDIA_EJECT);
            Uri uri = Uri.parse(
                    "content://com.android.externalstorage/storage/" + volume.getUuid());
            intentMediaEject.setData(uri);

            // ACTION_APPLICATION_PREFERENCES ACTION_SETTINGS if ACTION_MEMORY_CARD_SETTINGS fails?
            Intent intentMemoryCard = new Intent(Settings.ACTION_MEMORY_CARD_SETTINGS);

            if (intentMediaEject.resolveActivity(activity.getPackageManager()) != null) {
                activity.startActivity(intentMediaEject);
            } else if (intentMemoryCard.resolveActivity(activity.getPackageManager()) != null) {
                activity.startActivity(intentMemoryCard);
            } else {
                //  Nothing can handle it.
                completeCallback.accept(false);
            }

        } catch (android.content.ActivityNotFoundException e) {
            Log.w(TAG, "No activity found to handle eject intent: " + e.getMessage());
            completeCallback.accept(false);
        }
    }

    /** We look at all the m3u8 files to see when it was used last by us */
    private long findLatestM3u8ModificationTime(File storageDirectory) {
        long latestModificationTime = 0;

        if (!storageDirectory.isDirectory()) {
            return STORAGE_NONE_FOUND; // Not a directory, cannot search for .m3u8 files
        }

        File[] files = storageDirectory.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile() && file.getName().toLowerCase().endsWith(".m3u8")) {
                    long fileModifiedTime = file.lastModified();
                    if (fileModifiedTime > latestModificationTime) {
                        latestModificationTime = fileModifiedTime;
                    }
                } else if (file.isDirectory()) {
                    long subdirectoryLatestTime = findLatestM3u8ModificationTime(file);
                    if (subdirectoryLatestTime > latestModificationTime) {
                        latestModificationTime = subdirectoryLatestTime;
                    }
                }
            }
        }
        return latestModificationTime;
    }
}
