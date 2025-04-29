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

import static com.android.car.dashcam.app.controllers.CameraPickerController.CameraState.SELECTED;
import static com.android.car.dashcam.utils.CameraUtils.CameraPositionName.FRONT;

import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;
import androidx.lifecycle.LifecycleOwner;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.frame.CameraDescription;

import com.google.android.material.button.MaterialButton;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class PreviewController extends Controller {

    private static final String START_CAMERA_POSITION = FRONT;
    public static final long TICK_TIME_MS = 500L;
    private boolean mIsInit = false;
    private final ViewGroup mMainSurfaceViewContainer;
    private SurfaceView mMainSurfaceView;
    private final HeaderController mHeaderController;
    private final NavController mNavController;
    private TextView mPreviewCameraName;
    private final CameraPickerController mCameraPickerController;
    private final SmallPreviewController mSmallPreviewController;
    private MaterialButton mHeaderText;
    private boolean mIsCounting;
    private long mCurrentTimeMs;
    private Runnable mCounterRunnable;
    private final Handler mHandler;
    private OutputSurface mOutputSurface;

    public PreviewController(ViewGroup container,
            CameraPickerController cameraPickerController, HeaderController headerController,
            NavController navController, SmallPreviewController smallPreviewController,
            DashcamViewModel dashcamViewModel, LifecycleOwner lifecycleOwner) {
        super(container,
                LayoutInflater.from(container.getContext()).inflate(R.layout.content_preview,
                        container, false), dashcamViewModel, lifecycleOwner);
        mHeaderController = headerController;
        mNavController = navController;
        mCameraPickerController = cameraPickerController;
        mMainSurfaceViewContainer = mContent.findViewById(R.id.main_preview_container);
        mSmallPreviewController = smallPreviewController;

        mHandler = new Handler(Looper.getMainLooper());
    }

    @Override
    public void setVisibility(int visibility) {
        mContent.setVisibility(visibility);

        mCameraPickerController.setVisibility(visibility);
        mSmallPreviewController.setVisibility(visibility);

        if (visibility == View.VISIBLE) {
            setupHeader();
            onCameraSelectionChanged(mDashcamViewModel.getSelectedCamera());
            mCameraPickerController
                    .setCameraSelectionListener(
                            (camera, position) -> onCameraSelectionChanged(camera));
        } else {
            cleanup();
        }
    }

    @Override
    public void setup() {
        mPreviewCameraName = mContent.findViewById(R.id.preview_title);
        initializeCameraPreview();
        mDashcamViewModel.observeRecordingState().observe(mLifecycleOwner,
                this::onRecordingStateChanged);
    }

    private void setupHeader() {
        mHeaderController.setHeaderContent(R.layout.header_live_mode);
        mHeaderText = mHeaderController.getHeaderView().findViewById(R.id.live_mode_header_time);

        int colorBackgroundRes = R.color.surface_container_high;
        int iconTint = R.color.on_secondary_container;
        Drawable clipsIcon = ResourcesCompat.getDrawable(mContainer.getResources(),
                R.drawable.ic_nav_history, null);
        String clipsString = mContainer.getResources().getString(R.string.nav_label_clips);
        Drawable settingsIcon = ResourcesCompat.getDrawable(mContainer.getResources(),
                R.drawable.ic_nav_settings, null);

        mHeaderController.setStartHeaderNavIconAndText(colorBackgroundRes, clipsIcon, iconTint,
                clipsString, R.color.text_primary);
        mHeaderController.setStartHeaderNavButtonCallback(
                () -> mNavController.setNavState(NavController.RECORDINGS_VIEW));

        mHeaderController.setEndHeaderNavIconAndText(colorBackgroundRes, settingsIcon, iconTint,
                null, -1);
        mHeaderController.setEndHeaderNavButtonCallback(
                () -> mNavController.setNavState(NavController.SETTINGS_VIEW));
    }

    private void initializeCameraPreview() {
        mIsInit = true;
        mDashcamViewModel.createStreamSession();

        // Start with the front camera selected, if available
        CameraDescription firstCamera = mDashcamViewModel.getEnabledCameras().isEmpty() ? null :
                mDashcamViewModel.getEnabledCameras().get(0);
        mDashcamViewModel.setSelectedCamera(mDashcamViewModel.getEnabledCameras()
                .stream()
                .filter(it -> it.getName().toLowerCase(Locale.ROOT).contains(START_CAMERA_POSITION))
                .findAny()
                .orElse(firstCamera));

        // Set up the camera picker
        setupCameraPicker();
        setupSmallPreviews();
    }

    private void setupCameraPicker() {
        mDashcamViewModel.getEnabledCameras().forEach(mCameraPickerController::addCamera);
        mCameraPickerController.updateCameraState(mDashcamViewModel.getSelectedCamera(),
                SELECTED);
    }

    private void setupSmallPreviews() {
        mSmallPreviewController.cleanup();

        boolean shouldShowThumbnails = mContainer.getContext().getResources().getBoolean(
                R.bool.show_preview_thumbnails);

        // This has to be called before adding cameras.
        mSmallPreviewController.setClickListener(this::onCameraSelectionChanged);

        if (mDashcamViewModel.getCameras() != null) {
            List<CameraDescription> sortedCameras = mDashcamViewModel.getCameras().stream().sorted(
                    Comparator.comparing(CameraDescription::getName)).toList();

            // Add cameras to preview bar
            for (CameraDescription camera : sortedCameras) {
                if (shouldShowThumbnails) {
                    mSmallPreviewController.addLivePreview(camera);
                } else {
                    mSmallPreviewController.addIcon(camera, null, null, false);
                }
            }
        }

        if (mSmallPreviewController.getChildCount() == 0) {
            if (shouldShowThumbnails) {
                mSmallPreviewController.addLivePreview(null);
            } else {
                mSmallPreviewController.addIcon(null, null, null, false);
            }
        }

        // Enabled camera.
        for (CameraDescription camera : mDashcamViewModel.getEnabledCameras()) {
            SmallPreviewController.CameraPreviewState currState =
                    mSmallPreviewController.getCameraState(camera);
            mSmallPreviewController.setCameraEnableState(camera, currState.setEnabled(true));
        }
    }

    private void startMainPreview() {
        if (!mIsInit) return;

        CameraDescription camera = mDashcamViewModel.getSelectedCamera();

        if (camera == null) return;

        int[] resolution = camera.getResolution();
        int width = resolution[0];
        int height = resolution[1];

        mPreviewCameraName.setText(camera.getName());

        mMainSurfaceView = (SurfaceView) LayoutInflater.from(mContainer.getContext())
                .inflate(R.layout.item_surface, mMainSurfaceViewContainer, false);
        mMainSurfaceViewContainer.addView(mMainSurfaceView);


        mMainSurfaceView.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(@NonNull SurfaceHolder holder) {
                holder.setFixedSize(width, height);
                mOutputSurface =
                        new OutputSurface(mMainSurfaceView.getSurfaceControl(), width, height);
                mDashcamViewModel.startPreview(mOutputSurface, camera);
            }

            @Override
            public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int w, int h) {
                if (w != width || h != height) {
                    holder.setFixedSize(width, height);
                }

                mDashcamViewModel.stopPreview(mOutputSurface, camera);
                mDashcamViewModel.startPreview(mOutputSurface, camera);
            }

            @Override
            public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
                mDashcamViewModel.stopPreview(mOutputSurface, camera);
            }
        });
    }

    private void onCameraSelectionChanged(CameraDescription selectedCamera) {
        mCameraPickerController.updateCameraState(selectedCamera, SELECTED);

        // Stop all previews.
        mDashcamViewModel.getEnabledCameras().forEach(camera ->
                mDashcamViewModel.stopPreview(mOutputSurface, camera));

        mDashcamViewModel.setSelectedCamera(selectedCamera);

        // Release all the previous surfaces
        release();

        // Restart the main preview with the newly selected camera
        startMainPreview();

        // Restart the small previews
        setupSmallPreviews();
    }

    private void onRecordingStateChanged(RecordingState individualCameraState) {
        List<RecordingState> allCameraStates = mDashcamViewModel.getRecordingStates();
        boolean isAnyCameraActuallyRecording = false;
        RecordingState activeRecordingSampleForTimer = null;

        if (allCameraStates != null) {
            for (RecordingState rs : allCameraStates) {
                if (rs.getState() == RecordingState.STATE_RECORDING) {
                    isAnyCameraActuallyRecording = true;
                    if (individualCameraState.getSensorId() != null &&
                            individualCameraState.getSensorId().equals(rs.getSensorId()) &&
                            individualCameraState.getState() == RecordingState.STATE_RECORDING) {
                        activeRecordingSampleForTimer = individualCameraState;
                    } else if (activeRecordingSampleForTimer == null) {
                        activeRecordingSampleForTimer = rs;
                    }
                }
            }
        }

        if (!isAnyCameraActuallyRecording
                && individualCameraState.getState() == RecordingState.STATE_RECORDING) {
            isAnyCameraActuallyRecording = true;
            activeRecordingSampleForTimer = individualCameraState;
        }

        if (isAnyCameraActuallyRecording) {
            if (mHeaderText != null) {
                mHeaderText.setVisibility(View.VISIBLE);
            }
            startCounting(activeRecordingSampleForTimer);
        } else {
            if (mHeaderText != null) {
                mHeaderText.setVisibility(View.GONE);
            }
            if (mIsCounting) {
                stopCounting();
            }
        }
    }
    private void startCounting(RecordingState recordingState) {
        if (mIsCounting) return;

        mIsCounting = true;
        mCurrentTimeMs = recordingState.getCurrRecordingLengthSeconds() * 1000;
        updateCounter(mCurrentTimeMs);

        mHandler.removeCallbacks(mCounterRunnable);

        mCounterRunnable = new Runnable() {
            @Override
            public void run() {
                if (mIsCounting) {
                    mCurrentTimeMs += TICK_TIME_MS;
                    updateCounter(mCurrentTimeMs);
                    mHandler.postDelayed(this, TICK_TIME_MS);
                }
            }
        };

        mHandler.postDelayed(mCounterRunnable, TICK_TIME_MS);
    }

    private void stopCounting() {
        mIsCounting = false;
        if (mCounterRunnable != null) {
            mHandler.removeCallbacks(mCounterRunnable);
            mCounterRunnable = null;
        }
        updateCounter(0L);
    }

    private void updateCounter(long timeMs) {
        long currentHours = (timeMs / 1000) / 3600;
        long currentMinutes = ((timeMs / 1000) % 3600) / 60;
        long currentSeconds = (timeMs / 1000) % 60;

        String formattedCurrentTime;

        if (currentHours > 0) {
            formattedCurrentTime = String.format(Locale.getDefault(), "%02d:%02d:%02d",
                    currentHours, currentMinutes, currentSeconds);
        } else {
            formattedCurrentTime = String.format(Locale.getDefault(), "%02d:%02d",
                    currentMinutes, currentSeconds);
        }

        if (mHeaderText != null) {
            mHeaderText.setText(formattedCurrentTime);
        }
    }

    /**
     * Cleanups current selected camera
     */
    @Override
    public void cleanup() {
        if (mDashcamViewModel.getCameras() != null) {
            for (CameraDescription camera : mDashcamViewModel.getCameras()) {
                mDashcamViewModel.stopPreview(mOutputSurface, camera);
            }
        }

        release();

        mSmallPreviewController.cleanup();
    }

    private void release() {
        if (mMainSurfaceView != null
                && mMainSurfaceView.getHolder() != null
                && mMainSurfaceView.getHolder().getSurface() != null) {
            mMainSurfaceView.getHolder().getSurface().release();
        }

        mDashcamViewModel.stopPreview(mOutputSurface, mDashcamViewModel.getSelectedCamera());
        mMainSurfaceViewContainer.removeAllViews();
        mSmallPreviewController.cleanup();
    }
}
