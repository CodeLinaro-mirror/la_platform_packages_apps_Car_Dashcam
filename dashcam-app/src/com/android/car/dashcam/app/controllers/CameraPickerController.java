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

package com.android.car.dashcam.app.controllers;

import static com.android.car.dashcam.app.controllers.CameraPickerController.CameraState.DISABLED;
import static com.android.car.dashcam.app.controllers.CameraPickerController.CameraState.ENABLED;
import static com.android.car.dashcam.app.controllers.CameraPickerController.CameraState.ERROR;
import static com.android.car.dashcam.app.controllers.CameraPickerController.CameraState.SELECTED;
import static com.android.car.dashcam.utils.CameraUtils.CameraPositionName.FRONT;
import static com.android.car.dashcam.utils.CameraUtils.CameraPositionName.LEFT;
import static com.android.car.dashcam.utils.CameraUtils.CameraPositionName.REAR;
import static com.android.car.dashcam.utils.CameraUtils.CameraPositionName.RIGHT;

import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.ColorRes;
import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.source.frame.CameraDescription;
import com.android.car.dashcam.utils.CameraUtils;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Can either use position or camera description. If mixed - it may not maintain state properly
 */
public class CameraPickerController extends Controller {

    public interface CameraPickerClickListener {
        /** Called when a camera is clicked */
        void onClick(CameraDescription cameraDescription,
                @CameraUtils.CameraPositionName String positionName);
    }

    @IntDef(value = {SELECTED, ENABLED, DISABLED, ERROR})
    @interface CameraState {
        int SELECTED = 0;
        int ENABLED = 1;
        int DISABLED = 2;
        int ERROR = -1;
    }

    private final ImageView mFrontCameraView;
    private final ImageView mRearCameraView;
    private final ImageView mLeftCameraView;
    private final ImageView mRightCameraView;
    private final ImageView mFrontSpotlightView;
    private final ImageView mRearSpotlightView;
    private final ImageView mLeftSpotlightView;
    private final ImageView mRightSpotlightView;
    // We use this when there is a camera that isn't front, rear, left or right.
    private final ImageView mPlaceholderSpotlightView;
    private final ImageView mPlaceholderView;


    private CameraDescription mFrontCamera;
    private CameraDescription mRearCamera;
    private CameraDescription mLeftCamera;
    private CameraDescription mRightCamera;
    private CameraDescription mPlaceholderCamera;
    private final Map<CameraDescription, ImageView> mCameraImageViewMap = new HashMap<>();
    private final Map<CameraDescription, ImageView> mSpotlightImageViewMap = new HashMap<>();
    private CameraDescription mSelectedCamera = null;
    private ImageView mSelectedButton = null;
    private ImageView mSelectedSpotlight = null;

    private CameraPickerClickListener mCameraPickerClickListener;

    public CameraPickerController(ViewGroup container,
            DashcamViewModel dashcamViewModel,
            LifecycleOwner lifecycleOwner) {
        super(container,
                LayoutInflater.from(container.getContext()).inflate(R.layout.card_camera_picker,
                        container, false), dashcamViewModel, lifecycleOwner);
        mFrontSpotlightView = mContent.findViewById(R.id.iv_front_spotlight);
        mRearSpotlightView = mContent.findViewById(R.id.iv_rear_spotlight);
        mLeftSpotlightView = mContent.findViewById(R.id.iv_left_spotlight);
        mRightSpotlightView = mContent.findViewById(R.id.iv_right_spotlight);

        // We use this when there is a camera that isn't front, rear, left or right.
        mPlaceholderView = mContent.findViewById(R.id.iv_placeholder_camera);
        mPlaceholderSpotlightView = mContent.findViewById(R.id.iv_placeholder_spotlight);

        mFrontCameraView = mContent.findViewById(R.id.iv_front_camera);
        mFrontCameraView.setOnClickListener((v) -> {
            if (mFrontCamera == null) {
                updateStateWithCameraPosition(mFrontCameraView, mFrontSpotlightView, SELECTED);
            } else {
                updateStateWithCameraDescription(mFrontCamera, SELECTED);
            }
            mCameraPickerClickListener.onClick(mFrontCamera, FRONT);
        });

        mRearCameraView = mContent.findViewById(R.id.iv_rear_camera);
        mRearCameraView.setOnClickListener((v) -> {
            if (mRearCamera == null) {
                updateStateWithCameraPosition(mRearCameraView, mRearSpotlightView, SELECTED);
            } else {
                updateStateWithCameraDescription(mRearCamera, SELECTED);
            }
            mCameraPickerClickListener.onClick(mRearCamera, REAR);
        });

        mLeftCameraView = mContent.findViewById(R.id.iv_left_camera);
        mLeftCameraView.setOnClickListener((v) -> {
            if (mLeftCamera == null) {
                updateStateWithCameraPosition(mLeftCameraView, mLeftSpotlightView, SELECTED);
            } else {
                updateStateWithCameraDescription(mLeftCamera, SELECTED);
            }
            mCameraPickerClickListener.onClick(mLeftCamera, LEFT);
        });

        mRightCameraView = mContent.findViewById(R.id.iv_right_camera);
        mRightCameraView.setOnClickListener((v) -> {
            if (mRightCamera == null) {
                updateStateWithCameraPosition(mRightCameraView, mRightSpotlightView, SELECTED);
            } else {
                updateStateWithCameraDescription(mRightCamera, SELECTED);
            }
            mCameraPickerClickListener.onClick(mRightCamera, REAR);
        });

        setInitialCameraStates(DISABLED, DISABLED, DISABLED, DISABLED);
    }

    @Override
    public void setVisibility(int visibility) {
        mContent.setVisibility(visibility);
    }

    @Override
    public void setup() {
        // Update based on camera settings, e.g. show disabled when disabled.
        mDashcamViewModel.observeCameraSettings().observe(mLifecycleOwner,
                settings -> settings.forEach((setting) -> {
                    if (mDashcamViewModel.getSelectedCamera() != null
                            && mDashcamViewModel.getSelectedCamera().equals(setting.first)) {
                        updateCameraState(setting.first,
                                setting.second ? SELECTED : DISABLED);
                    } else {
                        updateCameraState(setting.first,
                                setting.second ? ENABLED : DISABLED);
                    }
                }));
    }

    @Override
    public void cleanup() {
        mFrontCamera  = null;
        mRearCamera  = null;
        mLeftCamera  = null;
        mRightCamera  = null;
        mPlaceholderCamera = null;
        setInitialCameraStates(DISABLED, DISABLED, DISABLED, DISABLED);
        mCameraImageViewMap.clear();
        mSpotlightImageViewMap.clear();
        mSelectedButton = null;
        mSelectedCamera = null;
    }

    /**
     * Sets all cameras and updates state to {@link CameraState.ENABLED}
     */
    public void setCameras(CameraDescription left, CameraDescription right,
            CameraDescription front, CameraDescription rear) {
        mFrontCamera = front;
        mCameraImageViewMap.put(front, mFrontCameraView);
        mSpotlightImageViewMap.put(front, mFrontSpotlightView);
        updateStateWithCameraDescription(mFrontCamera, ENABLED);
        mRearCamera = rear;
        mCameraImageViewMap.put(rear, mRearCameraView);
        mSpotlightImageViewMap.put(rear, mRearSpotlightView);
        updateStateWithCameraDescription(mRearCamera, ENABLED);
        mLeftCamera = left;
        mCameraImageViewMap.put(left, mLeftCameraView);
        mSpotlightImageViewMap.put(left, mLeftSpotlightView);
        updateStateWithCameraDescription(mLeftCamera, ENABLED);
        mRightCamera = right;
        mCameraImageViewMap.put(right, mRightCameraView);
        mSpotlightImageViewMap.put(right, mRightSpotlightView);
        updateStateWithCameraDescription(mRightCamera, ENABLED);
    }

    /**
     * Checks camera name against {@link CameraUtils.CameraPositionName} to see which camera
     * position it is. Sets camera to {@link CameraState.ENABLED}
     *
     * @param camera camera to add, needs to have a name that contains a
     * {@link CameraUtils.CameraPositionName}
     */
    public void addCamera(CameraDescription camera) {
        if (camera == null) return;
        if (camera.getName().toLowerCase(Locale.ROOT).contains(FRONT)) {
            mFrontCamera = camera;
            mCameraImageViewMap.put(camera, mFrontCameraView);
            mSpotlightImageViewMap.put(camera, mFrontSpotlightView);
        } else if (camera.getName().toLowerCase(Locale.ROOT).contains(REAR)) {
            mRearCamera = camera;
            mCameraImageViewMap.put(camera, mRearCameraView);
            mSpotlightImageViewMap.put(camera, mRearSpotlightView);
        } else if (camera.getName().toLowerCase(Locale.ROOT).contains(LEFT)) {
            mLeftCamera = camera;
            mCameraImageViewMap.put(camera, mLeftCameraView);
            mSpotlightImageViewMap.put(camera, mLeftSpotlightView);
        } else if (camera.getName().toLowerCase(Locale.ROOT).contains(RIGHT)) {
            mRightCamera = camera;
            mCameraImageViewMap.put(camera, mRightCameraView);
            mSpotlightImageViewMap.put(camera, mRightSpotlightView);
        } else {
            //  Most likely Camera2 and malformed camera description or position isn't front,
            //  rear, left or right. Let's just store it but not show it.
            mPlaceholderCamera = camera;
            mCameraImageViewMap.put(camera, mPlaceholderView);
            mSpotlightImageViewMap.put(camera, mPlaceholderSpotlightView);
            return; // Don't update UI.
        }

        updateStateWithCameraDescription(camera, ENABLED);
    }

    /**
     * Sets all camera states, by default cameras are set to {@link CameraState.DISABLED} if not
     * set here.
     */
    public void setInitialCameraStates(@CameraState int left, @CameraState int right,
            @CameraState int front, @CameraState int rear) {
        if (mLeftCamera == null) {
            updateStateWithCameraPosition(mLeftCameraView, mLeftSpotlightView, left);
        } else {
            updateStateWithCameraDescription(mLeftCamera, left);
        }

        if (mRightCamera == null) {
            updateStateWithCameraPosition(mRightCameraView, mRightSpotlightView, right);
        } else {
            updateStateWithCameraDescription(mRightCamera, right);
        }

        if (mFrontCamera == null) {
            updateStateWithCameraPosition(mFrontCameraView, mFrontSpotlightView, front);
        } else {
            updateStateWithCameraDescription(mFrontCamera, front);
        }

        if (mRearCamera == null) {
            updateStateWithCameraPosition(mRearCameraView, mRearSpotlightView, rear);
        } else {
            updateStateWithCameraDescription(mRearCamera, rear);
        }
    }

    /**
     * Updates {@link CameraState} for the supplied camera in the camera picker. This does not
     * hit the {@link CameraPickerClickListener}
     * @param camera The camera to update.
     * @param state The state to update camera to.
     */
    public void updateCameraState(@NonNull CameraDescription camera, @CameraState int state) {
        updateStateWithCameraDescription(camera, state);
    }

    private void updateStateWithCameraDescription(CameraDescription camera,
            @CameraState int cameraState) {

        if (camera == null) return;

        if (!mCameraImageViewMap.containsKey(camera)) {
            addCamera(camera);
            // Add camera calls updateStateWithCameraDescription().
            return;
        }

        ImageView button = mCameraImageViewMap.get(camera);
        ImageView spotlight = mSpotlightImageViewMap.get(camera);

        Objects.requireNonNull(button);
        Objects.requireNonNull(spotlight);

        switch (cameraState) {
            case DISABLED:
                button.setImageResource(R.drawable.ic_circle_partial_filled);
                setImageViewTint(button, R.color.camera_picked_unavailable);
                button.setClickable(false);
                button.setEnabled(false);
                spotlight.setVisibility(View.GONE);
                break;
            case ERROR:
                button.setImageResource(R.drawable.ic_circle_strike);
                setImageViewTint(button, R.color.camera_picked_error);
                button.setClickable(false);
                button.setEnabled(false);
                spotlight.setVisibility(View.GONE);
                break;
            case SELECTED:
                updateStateWithCameraDescription(mSelectedCamera, ENABLED);
                mSelectedCamera = camera;
                mSelectedButton = button;
                mSelectedSpotlight = spotlight;
                button.setImageResource(R.drawable.ic_circle_filled);
                setImageViewTint(button, R.color.camera_picked);
                button.setClickable(false);
                button.setEnabled(true);
                spotlight.setVisibility(View.VISIBLE);
                break;
            case ENABLED:
                button.setImageResource(R.drawable.ic_circle_unfilled);
                setImageViewTint(button, R.color.camera_not_picked);
                button.setClickable(true);
                button.setEnabled(true);
                spotlight.setVisibility(View.GONE);
                break;
        }
    }

    /** Updates state when camera is unknown, doesn't update selected camera - won't update state */
    private void updateStateWithCameraPosition(ImageView button, ImageView spotlight,
            @CameraState int cameraState) {

        if (button == null) return;

        switch (cameraState) {
            case DISABLED:
                button.setImageResource(R.drawable.ic_circle_partial_filled);
                setImageViewTint(button, R.color.camera_picked_unavailable);
                button.setClickable(false);
                button.setClickable(false);
                spotlight.setVisibility(View.GONE);
                break;
            case ERROR:
                button.setImageResource(R.drawable.ic_circle_strike);
                setImageViewTint(button, R.color.camera_picked_error);
                button.setClickable(false);
                button.setClickable(false);
                spotlight.setVisibility(View.GONE);
                break;
            case SELECTED:
                updateStateWithCameraPosition(mSelectedButton, mSelectedSpotlight, ENABLED);
                mSelectedButton = button;
                mSelectedSpotlight = spotlight;
                button.setImageResource(R.drawable.ic_circle_filled);
                setImageViewTint(button, R.color.camera_picked);
                button.setClickable(false);
                button.setClickable(true);
                spotlight.setVisibility(View.VISIBLE);
                break;
            case ENABLED:
                button.setImageResource(R.drawable.ic_circle_unfilled);
                setImageViewTint(button, R.color.camera_not_picked);
                button.setClickable(true);
                button.setClickable(true);
                spotlight.setVisibility(View.GONE);
                break;
        }
    }


    private void setImageViewTint(ImageView imageView, @ColorRes int colorResource) {
        int color = ContextCompat.getColor(mContainer.getContext(), colorResource);
        ColorFilter colorFilter = new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN);
        imageView.setColorFilter(colorFilter);
    }

    /** Sets listener */
    public void setCameraSelectionListener(CameraPickerClickListener listener) {
        this.mCameraPickerClickListener = listener;
    }
}
