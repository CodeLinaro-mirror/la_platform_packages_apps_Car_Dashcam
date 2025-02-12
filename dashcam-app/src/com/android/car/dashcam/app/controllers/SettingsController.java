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

package com.android.car.dashcam.app.controllers;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.RecyclerView;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.adapters.CameraListAdapter;
import com.android.car.dashcam.app.adapters.StorageListAdapter;
import com.android.car.dashcam.app.storage.Storage;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.source.frame.CameraDescription;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

public class SettingsController extends Controller implements
        CameraListAdapter.OnCameraToggleListener {

    private static final String TAG = SettingsController.class.getSimpleName();
    private final HeaderController mHeaderController;
    private final NavController mNavController;
    private final CameraListAdapter mCameraListAdapter;
    private final StorageListAdapter mStorageListAdapter;
    private final SwitchCompat mAutomaticDetectionSwitch;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mUpdateStorageRunnable = new Runnable() {
        @Override
        public void run() {
            List<Storage> storageDevices = mDashcamViewModel.fetchStorageDevices();
            mStorageListAdapter.setStorageDevices(storageDevices);
            mHandler.postDelayed(this, STORAGE_UPDATE_DELAY);
        }
    };
    private static final long STORAGE_UPDATE_DELAY = 5_000L;


    public SettingsController(ViewGroup container, HeaderController headerController,
            NavController navController, DashcamViewModel dashcamViewModel,
            LifecycleOwner lifecycleOwner) {
        super(container,
                LayoutInflater.from(container.getContext())
                        .inflate(R.layout.content_settings, container, false),
                dashcamViewModel, lifecycleOwner);

        mHeaderController = headerController;
        mNavController = navController;
        RecyclerView cameraListRecyclerView = container.findViewById(R.id.camera_list);
        RecyclerView storageListRecyclerView = container.findViewById(R.id.storage_list);
        mAutomaticDetectionSwitch = container.findViewById(R.id.automatic_detection_switch);
        container.findViewById(R.id.automatic_detection_container).setOnClickListener(
                (v) -> mAutomaticDetectionSwitch.toggle());

        mCameraListAdapter = new CameraListAdapter(new ArrayList<>(), this);
        mStorageListAdapter = new StorageListAdapter(new ArrayList<>(),
                (volume) -> requestEject(container.getContext(), volume.getStorageVolume()));

        cameraListRecyclerView.setAdapter(mCameraListAdapter);
        storageListRecyclerView.setAdapter(mStorageListAdapter);
    }

    @Override
    public void setVisibility(int visibility) {
        mContent.setVisibility(visibility);
        // Update trigger module state since we don't have a listener
        if (visibility == View.VISIBLE) {
            boolean isEnabled = mDashcamViewModel.isTriggerModuleEnabled();
            mAutomaticDetectionSwitch.setChecked(isEnabled);
            setupHeader();
            mHandler.postDelayed(mUpdateStorageRunnable, STORAGE_UPDATE_DELAY);
        } else {
            mHandler.removeCallbacks(mUpdateStorageRunnable);
        }
    }

    private void setupHeader() {
        int colorBackgroundRes = R.color.surface_container;
        int iconTint = R.color.on_secondary_container;
        Drawable backIcon =  ResourcesCompat.getDrawable(mContainer.getResources(),
                R.drawable.ic_back_arrow, null);

        mHeaderController.setHeaderContent(R.layout.header_settings_mode);
        mHeaderController.setStartHeaderNavIconAndText(colorBackgroundRes, backIcon, iconTint, null,
                -1);
        mHeaderController.setStartHeaderNavButtonCallback(mNavController::setPreviousNavState);
        mHeaderController.setEndHeaderNavIconAndText(-1, null, -1, null, -1);
    }

    @Override
    public void setup() {
        mAutomaticDetectionSwitch.setOnCheckedChangeListener(
                (view, isChecked) -> mDashcamViewModel.setTriggerModuleEnabled(isChecked));

        // Fetch and update the list of cameras
        List<CameraDescription> cameras = mDashcamViewModel.getCameras();
        mCameraListAdapter.setCameras(cameras);

        // Update the enabled cameras in the adapter
        List<CameraDescription> enabledCameras = new ArrayList<>();
        for (CameraDescription camera : cameras) {
            if (mDashcamViewModel.isCameraEnabled(camera)) {
                enabledCameras.add(camera);
            }
        }
        mCameraListAdapter.setEnabledCameras(enabledCameras);

        // listen to changes on global settings to update UI.
        mDashcamViewModel.observeCameraSettings().observe(mLifecycleOwner,
                cameraSettings -> cameraSettings.forEach(
                        (cameraSetting) -> mCameraListAdapter.updateCameraEnabledState(
                                cameraSetting.first, cameraSetting.second)));


        // Fetch and update the list of storage devices
        List<Storage> storageDevices = mDashcamViewModel.fetchStorageDevices();
        mStorageListAdapter.setStorageDevices(storageDevices);

        mDashcamViewModel.observeStorageDevices().observe(mLifecycleOwner,
                mStorageListAdapter::setStorageDevices);
    }

    @Override
    public void cleanup() {
        mHandler.removeCallbacks(mUpdateStorageRunnable);
    }

    @Override
    public void onCameraToggled(CameraDescription camera, boolean isEnabled) {
        mDashcamViewModel.toggleCameraEnabled(camera, isEnabled);
    }

    private void requestEject(Context context, StorageVolume volume) {
        if (volume == null) {
            Log.e(TAG, "StorageVolume is null");
            return;
        }

        View dialogView =
                LayoutInflater.from(context)
                        .inflate(R.layout.dialog_layout, null);

        TextView titleTextView = dialogView.findViewById(R.id.dialog_title);
        TextView messageTextView = dialogView.findViewById(R.id.dialog_message);
        MaterialButton positiveButton = dialogView.findViewById(R.id.button_positive);
        MaterialButton negativeButton = dialogView.findViewById(R.id.button_negative);

        titleTextView.setText(R.string.eject_dialog_title);
        messageTextView.setText(context.getString(
                R.string.eject_dialog_message, volume.getDescription(context)));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, R.style.AlertDialogTheme);
        builder.setView(dialogView);

        AlertDialog dialog = builder.create();

        positiveButton.setOnClickListener(view -> {
            // ACTION_APPLICATION_PREFERENCES ACTION_SETTINGS if ACTION_MEMORY_CARD_SETTINGS fails?
            Intent intent = new Intent(Settings.ACTION_MEMORY_CARD_SETTINGS);
            // Check if there's an activity that can handle the intent, else try it ourselves
            if (intent.resolveActivity(context.getPackageManager()) != null) {
                context.startActivity(intent);
            } else {
                mDashcamViewModel.ejectDrive(volume, (success) -> showToast(R.id.footer_view,
                        success ? R.string.eject_dialog_success : R.string.eject_dialog_fail));
            }
            dialog.dismiss();
        });

        negativeButton.setOnClickListener(view -> dialog.dismiss());

        dialog.show();
    }
}
