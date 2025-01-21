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

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.LayoutInflater;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LifecycleOwner;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.recording.Recording;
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
        public boolean isEnabled = false;
        public boolean isFocused = false;
        public View viewGroup = null;
        public int type = ICON;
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
        mContainer.setVisibility(visibility);
    }

    @Override
    public void setup() {
        // Update based on camera settings, e.g. show disabled when disabled.
        mDashcamViewModel.observeCameraSettings().observe(mLifecycleOwner,
                settings -> settings.forEach((setting) -> {
                    CameraPreviewState state = mCameraToStateMap.computeIfAbsent(setting.first,
                            (key) -> new CameraPreviewState());

                    state.isEnabled = setting.second;

                    if (Objects.equals(mDashcamViewModel.getSelectedCamera(), setting.first)) {
                        state.isFocused = setting.second;
                    }

                    setRowState(state.viewGroup, state);
                }));

        mDashcamViewModel.observePlayingRecording().observe(mLifecycleOwner,
                recording -> {
                    CameraDescription camera = mDashcamViewModel.getCamera(recording.getSensorId());
                    CameraPreviewState state = mCameraToStateMap.computeIfAbsent(camera,
                            (key) -> new CameraPreviewState());

                    state.isFocused = true;
                    setRowState(state.viewGroup, state);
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
    public void setCameraEnableState(CameraDescription camera, boolean isEnabled) {
        CameraPreviewState state = mCameraToStateMap.computeIfAbsent(camera,
                (key) -> new CameraPreviewState());
        state.isEnabled = isEnabled;

        if (state.viewGroup == null) return;

        Objects.requireNonNull(mCameraToStateMap.get(camera)).isEnabled = isEnabled;

        if (state.isEnabled) {
            state.viewGroup.setOnClickListener(v -> mClickListener.onSmallPreviewClicked(camera));
        } else {
            state.viewGroup.setOnClickListener(null);
            state.viewGroup.setEnabled(false);
        }

        setRowState(state.viewGroup, state);
    }

    /** Adds icon and label */
    public void addIcon(@Nullable CameraDescription camera, @Nullable Recording displayRecording,
            @Nullable Recording playingRecording, boolean isRecording) {
        View smallPreviewItem = LayoutInflater.from(mContainer.getContext()).inflate(
                R.layout.item_small_preview_icon, mContentContainer, false);
        CameraPreviewState state = mCameraToStateMap.computeIfAbsent(camera,
                (key) -> new CameraPreviewState());
        state.viewGroup = smallPreviewItem;
        state.type = ICON;
        if (isRecording) {
            state.isFocused = Objects.equals(displayRecording, playingRecording);
        } else {
            state.isFocused = Objects.equals(camera, mDashcamViewModel.getSelectedCamera());
        }

        smallPreviewItem.setOnClickListener((v) -> {
            if (state.isEnabled) mClickListener.onSmallPreviewClicked(camera);
        });

        mContentContainer.addView(smallPreviewItem);

        if (camera != null) {
            ((TextView) smallPreviewItem.findViewById(R.id.small_preview_label)).setText(
                    camera.getName());
        }

        ImageView imageView = smallPreviewItem.findViewById(R.id.small_preview_icon);
        if ((displayRecording == null && isRecording) || camera == null) {
            state.isEnabled = false;
        } else {
            state.isEnabled = true;
        }

        setRowState(smallPreviewItem, state);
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
        state.isFocused = camera.equals(mDashcamViewModel.getSelectedCamera());
        state.type = LIVE;
        smallPreviewItem.setOnClickListener((v) -> {
            if (state.isEnabled) mClickListener.onSmallPreviewClicked(camera);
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

        setRowState(smallPreviewItem, state);
    }

    private void addBlankPreview() {
        View smallPreviewItem = LayoutInflater.from(mContainer.getContext()).inflate(
                R.layout.item_small_preview_surface, mContentContainer, false);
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
        state.isEnabled = true;
        state.isFocused = Objects.equals(displayRec, focusedRec);
        state.type = THUMBNAIL;

        smallPreviewItem.setOnClickListener((v) -> {
            if (state.isEnabled) mClickListener.onSmallPreviewClicked(camera);
        });

        populateRecordingThumbnail((ViewGroup) smallPreviewItem, camera, displayRec);
        mContentContainer.addView(smallPreviewItem);

        setRowState(smallPreviewItem, state);
    }

    private void addBlankThumbnail() {
        View smallPreviewItem = LayoutInflater.from(mContainer.getContext()).inflate(
                R.layout.item_small_preview_thumbnail, mContentContainer, false);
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

    private void setRowState(@Nullable View viewGroup, CameraPreviewState state) {
        if (viewGroup == null) return;

        ViewGroup container = viewGroup.findViewById(R.id.small_preview_container);

        if (state.type == ICON) {
            updateIconRowState(container, state);
        } else if (state.type == THUMBNAIL) {
            updateThumbnailRowState(container, state);
        } else {
            updateSurfaceRowState(container, state);
        }
    }

    private void updateIconRowState(View viewGroup, CameraPreviewState state) {
        if (state.isFocused) {
            viewGroup.setBackgroundColor(
                    mContainer.getResources().getColor(R.color.primary_color, null));
            ((TextView) viewGroup.findViewById(R.id.small_preview_label)).setTextColor(
                    mContainer.getResources().getColor(R.color.primary_color, null));
            ImageView imageView = viewGroup.findViewById(R.id.small_preview_icon);
            imageView.setImageResource(R.drawable.ic_video_camera);
            imageView.setColorFilter(mContainer.getResources().getColor(R.color.on_primary, null));
        } else if (state.isEnabled) {
            viewGroup.setBackgroundColor(
                    mContainer.getResources().getColor(R.color.lowlight_color, null));
            ((TextView) viewGroup.findViewById(R.id.small_preview_label)).setTextColor(
                    mContainer.getResources().getColor(R.color.text_primary, null));
            ImageView imageView = viewGroup.findViewById(R.id.small_preview_icon);
            imageView.setImageResource(R.drawable.ic_video_camera);
            imageView.setColorFilter(
                    mContainer.getResources().getColor(R.color.text_primary, null));
        } else {
            viewGroup.setBackgroundColor(
                    mContainer.getResources().getColor(R.color.lowlight_color, null));
            ((TextView) viewGroup.findViewById(R.id.small_preview_label)).setTextColor(
                    mContainer.getResources().getColor(R.color.text_secondary, null));

            ImageView imageView = viewGroup.findViewById(R.id.small_preview_icon);
            imageView.setImageResource(R.drawable.ic_video_camera_strike);
            imageView.setColorFilter(
                    mContainer.getResources().getColor(R.color.text_secondary, null));
        }
    }

    private void updateThumbnailRowState(View viewGroup, CameraPreviewState state) {
        if (state.isFocused) {
            viewGroup.setBackgroundColor(
                    mContainer.getResources().getColor(R.color.primary_color, null));
            ((TextView) viewGroup.findViewById(R.id.small_preview_label)).setTextColor(
                    mContainer.getResources().getColor(R.color.primary_color, null));

            viewGroup.findViewById(R.id.small_preview_thumbnail).setVisibility(View.GONE);

            ImageView imageView = viewGroup.findViewById(R.id.small_preview_selected);
            imageView.setVisibility(View.VISIBLE);
            imageView.setImageResource(R.drawable.ic_camera_inverse);
            imageView.setColorFilter(mContainer.getResources().getColor(R.color.on_primary, null));
        } else if (state.isEnabled) {
            viewGroup.setBackgroundColor(
                    mContainer.getResources().getColor(R.color.text_primary, null));
            ((TextView) viewGroup.findViewById(R.id.small_preview_label)).setTextColor(
                    mContainer.getResources().getColor(R.color.text_primary, null));

            viewGroup.findViewById(R.id.small_preview_selected).setVisibility(View.GONE);
            viewGroup.findViewById(R.id.small_preview_thumbnail).setVisibility(View.VISIBLE);
        } else {
            viewGroup.setBackgroundColor(
                    mContainer.getResources().getColor(R.color.lowlight_color, null));
            ((TextView) viewGroup.findViewById(R.id.small_preview_label)).setTextColor(
                    mContainer.getResources().getColor(R.color.text_secondary, null));

            viewGroup.findViewById(R.id.small_preview_thumbnail).setVisibility(View.GONE);

            ImageView imageView = viewGroup.findViewById(R.id.small_preview_selected);
            imageView.setVisibility(View.VISIBLE);
            imageView.setImageResource(R.drawable.ic_video_camera_strike);
            imageView.setColorFilter(
                    mContainer.getResources().getColor(R.color.text_secondary, null));
        }
    }

    private void updateSurfaceRowState(View viewGroup, CameraPreviewState state) {
        if (state.isFocused) {
            viewGroup.setBackgroundColor(
                    mContainer.getResources().getColor(R.color.primary_color, null));
            ((TextView) viewGroup.findViewById(R.id.small_preview_label)).setTextColor(
                    mContainer.getResources().getColor(R.color.on_primary, null));
            viewGroup.findViewById(R.id.small_preview_surface).setVisibility(View.INVISIBLE);

            ImageView imageView = viewGroup.findViewById(R.id.small_preview_selected);
            imageView.setVisibility(View.VISIBLE);
            imageView.setImageResource(R.drawable.ic_camera_inverse);
            imageView.setColorFilter(mContainer.getResources().getColor(R.color.on_primary, null));
        } else if (state.isEnabled) {
            viewGroup.setBackgroundColor(
                    mContainer.getResources().getColor(R.color.text_primary, null));
            ((TextView) viewGroup.findViewById(R.id.small_preview_label)).setTextColor(
                    mContainer.getResources().getColor(R.color.text_primary, null));
            viewGroup.findViewById(R.id.small_preview_surface).setVisibility(View.VISIBLE);

            ImageView imageView = viewGroup.findViewById(R.id.small_preview_selected);
            imageView.setVisibility(View.GONE);
            imageView.setImageResource(R.drawable.ic_camera);
            imageView.setColorFilter(
                    mContainer.getResources().getColor(R.color.text_primary, null));
        } else {
            viewGroup.setBackgroundColor(
                    mContainer.getResources().getColor(R.color.lowlight_color, null));
            ((TextView) viewGroup.findViewById(R.id.small_preview_label)).setTextColor(
                    mContainer.getResources().getColor(R.color.text_secondary, null));
            viewGroup.findViewById(R.id.small_preview_surface).setVisibility(View.INVISIBLE);

            ImageView imageView = viewGroup.findViewById(R.id.small_preview_selected);
            imageView.setVisibility(View.VISIBLE);
            imageView.setImageResource(R.drawable.ic_video_camera_strike);
            imageView.setColorFilter(
                    mContainer.getResources().getColor(R.color.text_secondary, null));
        }
    }

    public int getChildCount() {
        return mContentContainer.getChildCount();
    }

    public void setClickListener(SmallPreviewClickListener clickListener) {
        mClickListener = clickListener;
    }
}
