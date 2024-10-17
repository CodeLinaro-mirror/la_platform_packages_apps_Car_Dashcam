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

import android.app.AlertDialog;
import android.app.Dialog;
import android.util.Log;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.SwitchCompat;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.utils.CameraUtils;

import java.util.List;

/** Controller for dashcam preview UI */
public class PreviewController extends Controller {

    private static final String TAG = PreviewController.class.getSimpleName();
    private boolean mIsInit = false;
    private SurfaceHolder mSurfaceHolder;
    private SwitchCompat mRenderingModeSwitch;
    private FrameLayout mSurfaceFrame;

    public PreviewController(View container, DashcamViewModel mDashcamViewModel) {
        super(container, container.findViewById(R.id.preview_view), mDashcamViewModel);
        mContent.setOnClickListener(it -> showCameraSelectionDialog());
    }

    @Override
    public void setVisibility(int visibility) {
        mContent.setVisibility(visibility);

        if (visibility == View.GONE || visibility == View.INVISIBLE) {
            cleanup();
        } else {
            startPreview();
        }
    }

    @Override
    public void setup() {
        initializeCameraPreview();
    }

    private void initializeCameraPreview() {
        mIsInit = true;
        mDashcamViewModel.createStreamSession();

        int defaultCamera = CameraUtils.SERVICE_TYPE_REARVIEW;

        boolean hasFront = mDashcamViewModel.getCameras()
                .stream()
                .anyMatch(it -> it.getSensorId() == CameraUtils.SERVICE_TYPE_FRONTVIEW);

        if (hasFront) {
            defaultCamera = CameraUtils.SERVICE_TYPE_FRONTVIEW;
        }

        mDashcamViewModel.setCurrentCamera(mDashcamViewModel.getCamera(defaultCamera));

        mSurfaceFrame = mContent.findViewById(R.id.preview_container);

        mRenderingModeSwitch = mContent.findViewById(R.id.rendering_mode_switch);
        mRenderingModeSwitch.setVisibility(View.GONE);
        mRenderingModeSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            mDashcamViewModel.setUseLocalRendering(isChecked);
            if (mContent.getVisibility() == View.VISIBLE) {
                cleanup();
                startPreview();
            }
        });

        startPreview();
    }

    private void showCameraSelectionDialog() {
        List<CameraDescription> cameras = mDashcamViewModel.getCameras();

        if (cameras == null || cameras.isEmpty()) {
            Toast.makeText(mContainer.getContext(), R.string.toast_camera_picker_no_cameras,
                    Toast.LENGTH_SHORT).show();
            Log.w(TAG, "No available cameras found.");
            return;
        }

        String[] cameraNames = cameras
                .stream()
                .map(CameraDescription::getName)
                .toArray(String[]::new);

        AlertDialog.Builder builder = new AlertDialog.Builder(mContainer.getContext());
        builder.setTitle(R.string.dialog_camera_picker_title);
        builder.setItems(cameraNames, (dialog, which) -> {
            cleanup();
            mDashcamViewModel.setCurrentCamera(cameras.get(which));
            startPreview();
        });
        Dialog dialog = builder.show();

        WindowManager.LayoutParams layoutParams = new WindowManager.LayoutParams();
        Window window = dialog.getWindow();
        layoutParams.copyFrom(window.getAttributes());

        layoutParams.width = 800;
        layoutParams.height = 600;

        window.setAttributes(layoutParams);
    }

    private void startPreview() {
        if (!mIsInit) return;

        cleanUpSurface();

        CameraDescription camera = mDashcamViewModel.getSelectedCamera();

        if (camera == null) return;

        int[] resolution = camera.getResolution();
        int width = resolution[0];
        int height = resolution[1];

        SurfaceView cameraPreviewSurface = new SurfaceView(mSurfaceFrame.getContext());
        mSurfaceFrame.addView(cameraPreviewSurface);
        mSurfaceHolder = cameraPreviewSurface.getHolder();

        mSurfaceHolder.addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(@NonNull SurfaceHolder holder) {
                mSurfaceHolder = holder;
                holder.setFixedSize(width, height);
                if (mDashcamViewModel.isUsingLocalRendering()) {
                    mDashcamViewModel.startPreviewLocalRenderer(holder.getSurface());
                } else {
                    mDashcamViewModel.startPreview(
                            new OutputSurface(cameraPreviewSurface.getSurfaceControl(), width,
                                    height));
                }
            }

            @Override
            public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int w, int h) {
                if (w != width || h != height) {
                    holder.setFixedSize(width, height);
                }
                holder.setFixedSize(width, height);

                if (mDashcamViewModel.isUsingLocalRendering()) {
                    mDashcamViewModel.stopPreviewLocalRenderer();
                    mDashcamViewModel.startPreviewLocalRenderer(holder.getSurface());
                } else {
                    mDashcamViewModel.stopPreview();
                    mDashcamViewModel.startPreview(
                            new OutputSurface(cameraPreviewSurface.getSurfaceControl(), width,
                                    height));
                }
            }

            @Override
            public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
                if (mDashcamViewModel.isUsingLocalRendering()) {
                    mDashcamViewModel.stopPreviewLocalRenderer();
                } else {
                    mDashcamViewModel.stopPreview();
                }
                cleanUpSurface();
            }
        });
    }

    /** Cleanups current selected camera */
    @Override
    public void cleanup() {
        mDashcamViewModel.stopPreviewLocalRenderer();
        mDashcamViewModel.stopPreview();
        cleanUpSurface();
    }

    private void cleanUpSurface() {
        if (mSurfaceFrame != null) {
            mSurfaceFrame.removeAllViews();
        }

        if (mSurfaceHolder != null && mSurfaceHolder.getSurface() != null) {
            mSurfaceHolder.getSurface().release();
        }
    }
}
