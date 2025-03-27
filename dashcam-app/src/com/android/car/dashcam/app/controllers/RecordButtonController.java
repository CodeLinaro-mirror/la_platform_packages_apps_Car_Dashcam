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

import android.annotation.SuppressLint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.ColorRes;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.recording.RecordingLength;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.source.frame.CameraDescription;

import com.google.android.material.button.MaterialButton;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class RecordButtonController extends Controller {

    private final Set<Long> mSessionIds;
    MaterialButton mRecordingButton = null;
    private boolean mIsRecording = false;

    public RecordButtonController(ViewGroup container,
            DashcamViewModel dashcamViewModel,
            LifecycleOwner lifecycleOwner) {
        super(container,
                LayoutInflater.from(container.getContext()).inflate(R.layout.card_record_button,
                        container, false), dashcamViewModel, lifecycleOwner);
        mSessionIds = new HashSet<>();
    }

    @Override
    public void setVisibility(int visibility) {
        mContent.setVisibility(visibility);
    }

    @Override
    public void setup() {
        setupRecordButton();
    }

    @Override
    public void cleanup() {
    }

    private void setupRecordButton() {
        mRecordingButton = mContainer.findViewById(R.id.button_record);
        mRecordingButton.setOnClickListener(v -> {
            if (mIsRecording) {
                stopRecording();
            } else {
                startRecording();
            }
        });

        mDashcamViewModel.observeRecordingState()
                .observe(mLifecycleOwner, (rs) -> handleNewRecordingState());
    }

    private void handleNewRecordingState() {
        updateRecordingState();
        mRecordingButton.setIcon(getCurrentDrawableResForRecordingState());
        mRecordingButton.setBackgroundColor(getBackgroundColorForRecordingState());
        setTintForRecordingState(mRecordingButton, getTextColorResForRecordingState());
        mRecordingButton.setText(getStringResForRecordingState());
        mRecordingButton.setTextColor(ContextCompat.getColor(mContent.getContext(),
                getTextColorResForRecordingState()));
    }

    private void updateRecordingState() {
        List<RecordingState> states = mDashcamViewModel.getRecordingStates();
        boolean currentlyRecording = mIsRecording;

        Set<Long> activeSessions = states.stream()
                .filter(state -> state.getState() == RecordingState.STATE_RECORDING)
                .mapToLong(RecordingState::getSessionId)
                .boxed()
                .collect(Collectors.toSet());

        Set<Long> closedSessions = states.stream()
                .filter(state -> state.getState() == RecordingState.STATE_FINISHED
                        || state.getState() == RecordingState.STATE_ERROR)
                .mapToLong(RecordingState::getSessionId)
                .boxed()
                .collect(Collectors.toSet());

        mSessionIds.removeAll(closedSessions);
        mSessionIds.addAll(activeSessions);

        mIsRecording = !mSessionIds.isEmpty();
        if (currentlyRecording && !mIsRecording) {
            showToast(R.id.footer_view, R.string.toast_recording_complete);
        }
    }

    private void startRecording() {
        if (mDashcamViewModel.getEnabledCameras().isEmpty()) {
            return;
        }

        mSessionIds.addAll(mDashcamViewModel.startRecording(
                        mDashcamViewModel.getEnabledCameras()
                                .stream()
                                .mapToLong(CameraDescription::getSensorId)
                                .boxed()
                                .collect(Collectors.toList()),
                        new RecordingLength(RecordingLength.INDEFINITE, -1L))
                .stream()
                .filter(sessionId -> sessionId > 0) // negative values are error states
                .collect(Collectors.toSet()));
    }

    private void stopRecording() {
        if (mSessionIds == null || mSessionIds.isEmpty()) return;
        mSessionIds.forEach(mDashcamViewModel::stopRecording);
        mSessionIds.clear();
    }

    private int getBackgroundColorForRecordingState() {
        List<RecordingState> states = mDashcamViewModel.getRecordingStates();
        int colorRes = R.color.recording_status_ready;

        if (states.stream().anyMatch(s -> s.getState() == RecordingState.STATE_ERROR)) {
            colorRes = R.color.recording_status_error;
        } else if (states.stream().anyMatch(
                s -> s.getState() == RecordingState.STATE_UNAVAILABLE)) {
            colorRes = R.color.recording_status_unavailable;
        } else if (states.stream().anyMatch(s -> s.getState() == RecordingState.STATE_RECORDING)) {
            colorRes = R.color.dashcam_black;
        }

        return mContainer.getResources().getColor(colorRes, null);
    }

    @SuppressLint("UseCompatLoadingForDrawables")
    private Drawable getCurrentDrawableResForRecordingState() {
        List<RecordingState> states = mDashcamViewModel.getRecordingStates();

        int drawableRes = R.drawable.ic_recording_status_ready;

        if (states.stream().anyMatch(s -> s.getState() == RecordingState.STATE_ERROR)) {
            drawableRes = R.drawable.ic_recording_status_error;
        } else if (states.stream().anyMatch(
                s -> s.getState() == RecordingState.STATE_UNAVAILABLE)) {
            drawableRes = R.drawable.ic_recording_status_unavailable;
        } else if (states.stream().anyMatch(s -> s.getState() == RecordingState.STATE_RECORDING)) {
            drawableRes = R.drawable.ic_recording_status_stop;
        }

        return mContainer.getResources().getDrawable(drawableRes, null);
    }

    private void setTintForRecordingState(MaterialButton recordButton, @ColorRes int color) {
        Drawable drawable = recordButton.getIcon();
        drawable.setColorFilter(new PorterDuffColorFilter(
                ContextCompat.getColor(mContainer.getContext(), color),
                PorterDuff.Mode.SRC_IN
        ));
    }

    private int getStringResForRecordingState() {
        // If text size is 0sp, we show blank string, this is only real workaround without having
        // to use a config boolean for showing text. Using a config boolean adds an extra step to
        // RRO development when just setting text size to 0sp could work.
        MaterialButton recordingButton = mContainer.findViewById(R.id.button_record);
        if (recordingButton.getTextSize() < 1f) return R.string.button_state_recording_blank;

        List<RecordingState> states = mDashcamViewModel.getRecordingStates();

        int stringRes = R.string.button_state_recording_ready;

        if (states.stream().anyMatch(s -> s.getState() == RecordingState.STATE_ERROR)) {
            stringRes = R.string.button_state_recording_error;
        } else if (states.stream().anyMatch(
                s -> s.getState() == RecordingState.STATE_UNAVAILABLE)) {
            stringRes = R.string.button_state_recording_unavailable;
        } else if (states.stream().anyMatch(s -> s.getState() == RecordingState.STATE_RECORDING)) {
            stringRes = R.string.button_state_recording_recording;
        }

        return stringRes;
    }

    private @ColorRes int getTextColorResForRecordingState() {
        List<RecordingState> states = mDashcamViewModel.getRecordingStates();

        int colorRes = R.color.dashcam_red;

        if (states.stream().anyMatch(s -> s.getState() == RecordingState.STATE_ERROR)) {
            colorRes = R.color.text_secondary;
        } else if (states.stream().anyMatch(
                s -> s.getState() == RecordingState.STATE_UNAVAILABLE)) {
            colorRes = R.color.on_primary;
        } else if (states.stream().anyMatch(s -> s.getState() == RecordingState.STATE_RECORDING)) {
            colorRes = R.color.dashcam_red;
        }

        return colorRes;
    }
}
