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

import static com.android.car.dashcam.app.controllers.SmallPreviewController.CameraPreviewState.ICON;
import static com.android.car.dashcam.app.controllers.SmallPreviewController.CameraPreviewState.LIVE;
import static com.android.car.dashcam.app.controllers.SmallPreviewController.CameraPreviewState.THUMBNAIL;
import static com.android.car.dashcam.recording.RecordingState.STATE_RECORDING;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.lifecycle.LifecycleOwner;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.sink.frame.OutputSurface;
import com.android.car.dashcam.source.frame.CameraDescription;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Controller for side bar small previews. Usage: Call setCLickListener before adding camera.
 * Added cameras are added in the disabled state.
 */
public class SmallPreviewController extends Controller {

    public static class CameraPreviewState {
        public static final int ICON = 0;
        public static final int LIVE = 1;
        public static final int THUMBNAIL = 2;

        @IntDef(flag = true, value = {ICON, LIVE, THUMBNAIL})
        public @interface Type {
        }

        @IntDef(flag = true, value = {DISABLED, ENABLED, FOCUSED, RECORDING})
        public @interface State {
        }

        public static final int DISABLED = 0;
        public static final int ENABLED = 1;
        public static final int FOCUSED = 1 << 1; // or 2
        public static final int RECORDING = 1 << 2; // or 4

        private @State int mState = DISABLED;
        private @Type int mType = ICON;
        public View viewGroup = null;

        public void setState(@State int newState) {
            mState = newState;
        }

        public @State int getState() {
            return mState;
        }

        public CameraPreviewState setEnabled(boolean enabled) {
            if (enabled) {
                mState |= ENABLED; // Set the ENABLED bit
            } else {
                mState &= ~ENABLED; // Clear the ENABLED bit
            }
            return this;
        }

        public CameraPreviewState setFocused(boolean focused) {
            if (focused) {
                mState |= FOCUSED;  // Set the FOCUSED bit
            } else {
                mState &= ~FOCUSED; // Clear the FOCUSED bit
            }
            return this;
        }

        public CameraPreviewState setRecording(boolean recording) {
            if (recording) {
                mState |= RECORDING; // Set the RECORDING bit
            } else {
                mState &= ~RECORDING; // Clear the RECORDING bit
            }
            return this;
        }

        public boolean isEnabled() {
            return (mState & ENABLED) != 0;
        }

        public boolean isFocused() {
            return (mState & FOCUSED) != 0;
        }

        public boolean isRecording() {
            return (mState & RECORDING) != 0;
        }

        public @Type int getType() {
            return mType;
        }

        public void setType(@Type int newType) {
            this.mType = newType;
        }
    }

    ViewGroup mContentContainer;
    SmallPreviewClickListener mClickListener;
    Map<CameraDescription, CameraPreviewState> mCameraToStateMap = new HashMap<>();

    public SmallPreviewController(ViewGroup container, DashcamViewModel dashcamViewModel,
            LifecycleOwner lifecycleOwner) {
        super(container,
                LayoutInflater.from(container.getContext()).inflate(R.layout.card_camera_previews,
                        container, false), dashcamViewModel, lifecycleOwner);
        mContentContainer = mContent.findViewById(R.id.small_previews_container);
    }

    public interface SmallPreviewClickListener {
        /** Callback when preview or thumbnail is clicked */
        void onSmallPreviewClicked(CameraDescription cameraDescription);
    }

    @Override
    public void setVisibility(int visibility) {
        // Container so settings can slide over.
        mContainer.setVisibility(visibility);
    }

    @Override
    public void setup() {
        // Update based on camera settings, e.g. show disabled when disabled.
        mDashcamViewModel.observeCameraSettings().observe(mLifecycleOwner,
                settings -> settings.forEach((setting) -> {
                    CameraPreviewState state = mCameraToStateMap.computeIfAbsent(setting.first,
                            (key) -> new CameraPreviewState());

                    state.setEnabled(setting.second);

                    if (Objects.equals(mDashcamViewModel.getSelectedCamera(), setting.first)) {
                        state.setFocused(setting.second);
                    }

                    setRowState(state);
                }));

        mDashcamViewModel.observePlayingRecording().observe(mLifecycleOwner,
                recording -> {
                    CameraDescription camera = mDashcamViewModel.getCamera(recording.getSensorId());
                    CameraPreviewState state = mCameraToStateMap.computeIfAbsent(camera,
                            (key) -> new CameraPreviewState());

                    state.setFocused(true);
                    setRowState(state);
                });


        mDashcamViewModel.observeRecordingState().observe(mLifecycleOwner,
                recordingState -> {

                    CameraDescription cameraDescription =
                            mDashcamViewModel.getCamera(recordingState.getCameraId());
                    @RecordingState.State int recState = recordingState.getState();

                    CameraPreviewState previewState = mCameraToStateMap.get(cameraDescription);

                    if (previewState != null) {
                        previewState.setRecording(recState == STATE_RECORDING);
                        setRowState(previewState);
                    }
                });
    }

    @Override
    public void cleanup() {
        if (mContentContainer != null) {
            for (int i = 0; i < mContentContainer.getChildCount(); i++) {
                View child = mContentContainer.getChildAt(i);
                SurfaceView surfaceView = child.findViewById(R.id.small_preview_surface);
                if (surfaceView != null) {
                    surfaceView.getHolder().getSurface().release();
                }
            }
            mContentContainer.removeAllViews();
        }
        mCameraToStateMap.clear();
    }

    /** Sets is camera is enabled. Defaults to false when first adding, call this to enabled */
    public void setCameraEnableState(CameraDescription camera,
            @NonNull CameraPreviewState newState) {
        CameraPreviewState state = mCameraToStateMap.put(camera, newState);

        if (state.viewGroup == null) return;

        if (state.isEnabled()) {
            state.viewGroup.setOnClickListener(v -> mClickListener.onSmallPreviewClicked(camera));
        } else {
            state.viewGroup.setOnClickListener(null);
            state.viewGroup.setEnabled(false);
        }

        setRowState(state);
    }

    /** Returns the preview state for the camera */
    public CameraPreviewState getCameraState(CameraDescription camera) {
        return mCameraToStateMap.computeIfAbsent(camera, (c) -> new CameraPreviewState());
    }

    /** Adds icon and label */
    public void addIcon(@Nullable CameraDescription camera, @Nullable Recording displayRecording,
            @Nullable Recording playingRecording, boolean isRecording) {
        View smallPreviewItem = LayoutInflater.from(mContainer.getContext()).inflate(
                R.layout.item_small_preview_icon, mContentContainer, false);
        CameraPreviewState state = mCameraToStateMap.computeIfAbsent(camera,
                (key) -> new CameraPreviewState());
        state.viewGroup = smallPreviewItem;
        state.mType = ICON;
        if (isRecording) {
            state.setFocused(Objects.equals(displayRecording, playingRecording));
        } else {
            state.setFocused(Objects.equals(camera, mDashcamViewModel.getSelectedCamera()));
        }

        smallPreviewItem.setOnClickListener((v) -> {
            if (state.isEnabled()) mClickListener.onSmallPreviewClicked(camera);
        });

        mContentContainer.addView(smallPreviewItem);

        if (camera != null) {
            ((TextView) smallPreviewItem.findViewById(R.id.small_preview_label)).setText(
                    camera.getName());
        }

        state.setEnabled((displayRecording != null || (!isRecording && camera != null)));

        setRowState(state);
    }

    /**
     * Add a camera preview - uses surfaceView Call setCameraEnabledState to enable,
     * defaults to disabled
     */
    public void addLivePreview(@Nullable CameraDescription camera) {
        if (camera == null) {
            addBlankPreview();
            return;
        }

        View smallPreviewItem = LayoutInflater.from(mContainer.getContext()).inflate(
                R.layout.item_small_preview_surface, mContentContainer, false);
        CameraPreviewState state = mCameraToStateMap.computeIfAbsent(camera,
                (key) -> new CameraPreviewState());
        state.viewGroup = smallPreviewItem;
        state.setFocused(camera.equals(mDashcamViewModel.getSelectedCamera()));
        state.mType = LIVE;
        smallPreviewItem.setOnClickListener((v) -> {
            if (state.isEnabled()) mClickListener.onSmallPreviewClicked(camera);
        });
        mContentContainer.addView(smallPreviewItem);

        // Set up label
        ((TextView) smallPreviewItem.findViewById(R.id.small_preview_label))
                .setText(camera.getName());

        // Set Up surface
        SurfaceView surfaceView = smallPreviewItem.findViewById(R.id.small_preview_surface);
        int[] resolution = camera.getResolution();
        int width = resolution[0];
        int height = resolution[1];

        // Set up the SurfaceHolder.Callback for the SurfaceView
        SurfaceHolder surfaceHolder = surfaceView.getHolder();
        surfaceHolder.addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(@NonNull SurfaceHolder holder) {
                // Start the preview for this camera
                if (mDashcamViewModel.isUsingLocalRendering()) {
                    mDashcamViewModel.startPreviewLocalRenderer(holder.getSurface(), camera);
                } else {
                    mDashcamViewModel.startPreview(
                            new OutputSurface(surfaceView.getSurfaceControl(), width, height),
                            camera);
                }
            }

            @Override
            public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int w,
                    int h) {
                if (w != width || h != height) {
                    holder.setFixedSize(width, height);
                }

                if (mDashcamViewModel.isUsingLocalRendering()) {
                    mDashcamViewModel.stopPreviewLocalRenderer(camera);
                    mDashcamViewModel.startPreviewLocalRenderer(holder.getSurface(), camera);
                } else {
                    mDashcamViewModel.stopPreview(camera);
                    mDashcamViewModel.startPreview(
                            new OutputSurface(surfaceView.getSurfaceControl(), width, height),
                            camera);
                }
            }

            @Override
            public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
                if (mDashcamViewModel.isUsingLocalRendering()) {
                    mDashcamViewModel.stopPreviewLocalRenderer(camera);
                } else {
                    mDashcamViewModel.stopPreview(camera);
                }
            }
        });

        setRowState(state);
    }

    private void addBlankPreview() {
        View smallPreviewItem = LayoutInflater.from(mContainer.getContext()).inflate(
                R.layout.item_small_preview_surface, mContentContainer, false);
        ViewGroup container = smallPreviewItem.findViewById(R.id.small_preview_container);
        int bgColor = ResourcesCompat.getColor(mContent.getResources(),
                R.color.dashcam_black, null);
        container.setBackgroundColor(bgColor);
        ImageView imageView = smallPreviewItem.findViewById(R.id.small_preview_selected);
        imageView.setImageResource(R.drawable.ic_video_camera_strike);
        imageView.setVisibility(View.VISIBLE);
        mContentContainer.addView(smallPreviewItem);
    }

    /**
     * Add a recording thumbnail preview - uses ImageView, Call setCameraEnabledState to enable,
     * defaults to disabled
     */
    public void addRecordingThumbnail(
            @Nullable CameraDescription camera,
            @Nullable Recording displayRec,
            @Nullable Recording focusedRec) {

        if (camera == null || displayRec == null) {
            addBlankThumbnail();
            return;
        }

        View smallPreviewItem = LayoutInflater.from(mContainer.getContext()).inflate(
                R.layout.item_small_preview_thumbnail, mContentContainer, false);

        CameraPreviewState state = mCameraToStateMap.computeIfAbsent(camera,
                (key) -> new CameraPreviewState());
        state.viewGroup = smallPreviewItem;
        state.setEnabled(true);
        state.setFocused(Objects.equals(displayRec, focusedRec));
        state.mType = THUMBNAIL;

        smallPreviewItem.setOnClickListener((v) -> {
            if (state.isEnabled()) mClickListener.onSmallPreviewClicked(camera);
        });

        populateRecordingThumbnail((ViewGroup) smallPreviewItem, camera, displayRec);
        mContentContainer.addView(smallPreviewItem);

        setRowState(state);
    }

    private void addBlankThumbnail() {
        View smallPreviewItem = LayoutInflater.from(mContainer.getContext()).inflate(
                R.layout.item_small_preview_thumbnail, mContentContainer, false);
        ViewGroup container = smallPreviewItem.findViewById(R.id.small_preview_container);
        int bgColor = ResourcesCompat.getColor(mContent.getResources(),
                R.color.dashcam_black, null);
        container.setBackgroundColor(bgColor);
        ImageView thumbnail = smallPreviewItem.findViewById(R.id.small_preview_thumbnail);
        thumbnail.setVisibility(View.GONE);
        ImageView imageView = smallPreviewItem.findViewById(R.id.small_preview_selected);
        imageView.setImageResource(R.drawable.ic_video_camera_strike);
        imageView.setVisibility(View.VISIBLE);
        mContentContainer.addView(smallPreviewItem);
    }

    private void populateRecordingThumbnail(ViewGroup viewGroup,
            CameraDescription cameraDescription,
            @Nullable Recording rmd) {
        ImageView imageView = viewGroup.findViewById(R.id.small_preview_thumbnail);

        if (rmd != null && rmd.getThumbnailUri() != null) {
            try (FileInputStream fis = new FileInputStream(rmd.getThumbnailUri())) {
                Bitmap bitmap = BitmapFactory.decodeStream(fis);
                imageView.setImageBitmap(bitmap);
            } catch (IOException e) {
                imageView.setImageResource(R.drawable.ic_video_camera);
            }
        }

        if (cameraDescription != null) {
            ((TextView) viewGroup.findViewById(R.id.small_preview_label)).setText(
                    cameraDescription.getName());
        }
    }

    private void setRowState(CameraPreviewState state) {
        if (state.viewGroup == null) return;

        ViewGroup container = state.viewGroup.findViewById(R.id.small_preview_container);

        if (state.mType == ICON) {
            updateIconRowState(container, state);
        } else if (state.mType == THUMBNAIL) {
            updateThumbnailRowState(container, state);
        } else {
            updateSurfaceRowState(container, state);
        }
    }

    private void updateIconRowState(View viewGroup, CameraPreviewState state) {
        if (state.isRecording()) {
            setBackgroundAndLabelColor(viewGroup, R.drawable.background_white_outline,
                    R.color.dashcam_black, R.color.dashcam_black);
            setImageViewIconAndColor(viewGroup.findViewById(R.id.small_preview_icon),
                    R.drawable.ic_video_camera, R.color.dashcam_white);
        } else if (state.isFocused()) {
            setBackgroundAndLabelColor(viewGroup, R.drawable.background_white_outline,
                    R.color.dashcam_black, R.color.dashcam_black);
            setImageViewIconAndColor(viewGroup.findViewById(R.id.small_preview_icon),
                    R.drawable.ic_video_camera, R.color.on_primary);
        } else if (state.isEnabled()) {
            setBackgroundAndLabelColor(viewGroup,  0, R.color.dashcam_black,
                    R.color.text_primary);
            setImageViewIconAndColor(viewGroup.findViewById(R.id.small_preview_icon),
                    R.drawable.ic_video_camera, R.color.text_primary);
        } else {
            setBackgroundAndLabelColor(viewGroup,  0, R.color.dashcam_black,
                    R.color.text_secondary);
            setImageViewIconAndColor(viewGroup.findViewById(R.id.small_preview_icon),
                    R.drawable.ic_video_camera_strike, R.color.text_secondary);
        }
    }

    private void updateThumbnailRowState(View viewGroup, CameraPreviewState state) {
        if (state.isRecording()) {
            viewGroup.findViewById(R.id.small_preview_thumbnail).setVisibility(View.GONE);
            setBackgroundAndLabelColor(viewGroup, R.drawable.background_white_outline,
                    R.color.dashcam_black, R.color.dashcam_black);
            setImageViewIconAndColor(viewGroup.findViewById(R.id.small_preview_selected),
                    R.drawable.ic_camera_inverse, R.color.dashcam_white);
        } else if (state.isFocused()) {
            viewGroup.findViewById(R.id.small_preview_thumbnail).setVisibility(View.GONE);
            setBackgroundAndLabelColor(viewGroup, R.drawable.background_white_outline,
                    R.color.dashcam_black, R.color.dashcam_black);
            setImageViewIconAndColor(viewGroup.findViewById(R.id.small_preview_selected),
                    R.drawable.ic_camera_inverse, R.color.dashcam_white);
        } else if (state.isEnabled()) {
            viewGroup.findViewById(R.id.small_preview_selected).setVisibility(View.GONE);
            viewGroup.findViewById(R.id.small_preview_thumbnail).setVisibility(View.VISIBLE);
            setBackgroundAndLabelColor(viewGroup,  0, R.color.dashcam_black,
                    R.color.dashcam_white);
        } else {
            viewGroup.findViewById(R.id.small_preview_thumbnail).setVisibility(View.GONE);
            setBackgroundAndLabelColor(viewGroup,  0, R.color.dashcam_black,
                    R.color.text_secondary);
            setImageViewIconAndColor(viewGroup.findViewById(R.id.small_preview_selected),
                    R.drawable.ic_video_camera_strike, R.color.text_secondary);
        }
    }

    private void updateSurfaceRowState(View viewGroup, CameraPreviewState state) {
        if (state.isRecording()) {
            viewGroup.findViewById(R.id.small_preview_surface).setVisibility(View.INVISIBLE);
            setBackgroundAndLabelColor(viewGroup, R.drawable.background_white_outline,
                    R.color.dashcam_black, R.color.dashcam_black);
            setImageViewIconAndColor(viewGroup.findViewById(R.id.small_preview_selected),
                    R.drawable.ic_camera_inverse, R.color.dashcam_white);
        } else if (state.isFocused()) {
            viewGroup.findViewById(R.id.small_preview_surface).setVisibility(View.INVISIBLE);
            setBackgroundAndLabelColor(viewGroup, R.drawable.background_white_outline,
                    R.color.dashcam_black, R.color.dashcam_black);
            setImageViewIconAndColor(viewGroup.findViewById(R.id.small_preview_selected),
                    R.drawable.ic_camera_inverse, R.color.dashcam_white);
        } else if (state.isEnabled()) {
            viewGroup.findViewById(R.id.small_preview_surface).setVisibility(View.VISIBLE);
            viewGroup.findViewById(R.id.small_preview_selected).setVisibility(View.GONE);
            setBackgroundAndLabelColor(viewGroup,  0, R.color.dashcam_black,
                    R.color.dashcam_white);
        } else {
            viewGroup.findViewById(R.id.small_preview_surface).setVisibility(View.INVISIBLE);
            setBackgroundAndLabelColor(viewGroup,  0, R.color.dashcam_black,
                    R.color.text_secondary);
            setImageViewIconAndColor(viewGroup.findViewById(R.id.small_preview_selected),
                    R.drawable.ic_video_camera_strike, R.color.text_secondary);
        }
    }

    private void setBackgroundAndLabelColor(View view, @DrawableRes int backgroundDrawRes,
            @ColorRes int backgroundColorRes, @ColorRes int labelColorRes) {
        if (view == null) return;
        Drawable bgDrawable = null;

        if (backgroundDrawRes != 0) {
            bgDrawable = ResourcesCompat.getDrawable(mContent.getResources(), backgroundDrawRes,
                    null);
        }

        @ColorInt int bgColor = ResourcesCompat.getColor(mContent.getResources(),
                backgroundColorRes, null);
        @ColorInt int labelColor = ResourcesCompat.getColor(mContent.getResources(), labelColorRes,
                null);

        if (bgDrawable != null) {
            view.setBackground(bgDrawable);
        } else {
            view.setBackgroundColor(bgColor);
        }

        ((TextView) view.findViewById(R.id.small_preview_label)).setTextColor(labelColor);
    }

    private void setImageViewIconAndColor(ImageView imageView, @DrawableRes int drawableRes,
            @ColorRes int color) {
        if (imageView == null) return;

        imageView.setVisibility(View.VISIBLE);
        imageView.setImageResource(drawableRes);
        imageView.setColorFilter(ResourcesCompat.getColor(mContent.getResources(), color, null));
    }

    public int getChildCount() {
        return mContentContainer.getChildCount();
    }

    public void setClickListener(SmallPreviewClickListener clickListener) {
        mClickListener = clickListener;
    }
}
