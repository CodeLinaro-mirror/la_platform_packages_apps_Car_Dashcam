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

import static com.android.car.dashcam.CarDashcamManager.ONE_SHOT_SESSION_ID;

import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Spinner;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.ui.CameraPicker;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.source.Snapshot;
import com.android.car.dashcam.source.SnapshotCallback;
import com.android.car.dashcam.source.frame.CameraDescription;

import java.util.List;

public class SnapshotController extends Controller implements CameraPicker.CameraPickerCallback {

    public static final String TAG = SnapshotController.class.getSimpleName();

    private Button mStartStopButton;
    private ImageView mSnapshotImage;
    private Spinner mIntervalSpinner;
    // One-shot, 1s, 2s, 5s, 10s, 30s, 1min
    private static final long[] INTERVAL_VALUES = {-1, 1000, 2000, 5000, 10000, 30000, 60000};

    final SnapshotCallback mSnapshotCallback;

    public SnapshotController(View container, DashcamViewModel mDashcamViewModel) {
        super(container, container.findViewById(R.id.snapshot_view), mDashcamViewModel);

        mSnapshotCallback = new SnapshotCallback() {
            @Override
            public void onSnapshotReceived(Snapshot snapshot) {
                if (mSnapshotImage != null && mSnapshotImage.getVisibility() == View.VISIBLE) {
                    mSnapshotImage.post(() -> mSnapshotImage.setImageBitmap(snapshot.getImage()));
                }
            }
        };
    }

    @Override
    public void setVisibility(int visibility) {

        if (visibility != View.VISIBLE) {
            mDashcamViewModel.cancelSnapshotRequest();
        }

        mContent.setVisibility(visibility);
    }

    @Override
    public void setup() {
        mIntervalSpinner = mContent.findViewById(R.id.interval_picker);
        Spinner cameraPicker = mContent.findViewById(R.id.camera_picker);
        mStartStopButton = mContent.findViewById(R.id.start_stop_button);
        mSnapshotImage = mContent.findViewById(R.id.snapshot_image);

        List<CameraDescription> cameras = mDashcamViewModel.getCameras();
        CameraPicker.createCameraPicker(cameraPicker, cameras, this);

        ArrayAdapter<String> adapter = new ArrayAdapter<>(mContent.getContext(),
                R.layout.dropdown_item, getIntervalLabels());
        adapter.setDropDownViewResource(R.layout.dropdown_item);
        mIntervalSpinner.setAdapter(adapter);
        mIntervalSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                mDashcamViewModel.setSnapshotInterval(INTERVAL_VALUES[position]);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        mIntervalSpinner.setSelection(0);

        mDashcamViewModel.getSnapshotSessionIdLiveData().observeForever(snapshotSessionId -> {
            if (snapshotSessionId == ONE_SHOT_SESSION_ID) {
                mStartStopButton.setText(R.string.button_snapshot_start);
                mStartStopButton.setBackgroundColor(mContent.getContext().getResources().getColor(
                        R.color.snapshot_status_start));
            } else {
                mStartStopButton.setText(R.string.button_snapshot_stop);
                mStartStopButton.setBackgroundColor(mContent.getContext().getResources().getColor(
                        R.color.snapshot_status_stop));
            }
        });

        mStartStopButton.setOnClickListener(v -> {
            if (mDashcamViewModel.getSnapshotSessionId() <= ONE_SHOT_SESSION_ID) {
                startSnapshotCapture();
            } else {
                stopSnapshotCapture();
            }
        });
    }

    private void startSnapshotCapture() {
        long intervalMs = INTERVAL_VALUES[mIntervalSpinner.getSelectedItemPosition()];
        mDashcamViewModel.setSnapshotInterval(intervalMs);
        mDashcamViewModel.requestSnapshot(mSnapshotCallback);
    }

    private void stopSnapshotCapture() {
        mDashcamViewModel.cancelSnapshotRequest();
    }

    @Override
    public void onCameraSelected(CameraDescription cameraDescription) {
        mDashcamViewModel.setCurrentCamera(cameraDescription);
    }

    @Override
    public void cleanup() {
        mDashcamViewModel.cancelSnapshotRequest();
    }

    private String[] getIntervalLabels() {
        String[] labels = new String[INTERVAL_VALUES.length];
        for (int i = 0; i < INTERVAL_VALUES.length; i++) {
            if (INTERVAL_VALUES[i] == -1) {
                labels[i] = mContainer.getContext().getString(R.string.label_snapshot_one_shot);
            }
            if (INTERVAL_VALUES[i] == 1000) {
                labels[i] = mContainer.getContext().getString(
                        R.string.label_snapshot_seconds_single, 1);
            } else {
                labels[i] = mContainer.getContext().getString(
                        R.string.label_snapshot_seconds_plural, INTERVAL_VALUES[i] / 1000);
            }
        }
        return labels;
    }
}
