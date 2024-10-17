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

package com.android.car.dashcam.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.lifecycle.ViewModelProvider;

import com.android.car.dashcam.CarDashcamManager;
import com.android.car.dashcam.ICarDashcamManager;
import com.android.car.dashcam.app.controllers.PreviewController;
import com.android.car.dashcam.app.controllers.RecordingsController;
import com.android.car.dashcam.app.controllers.SettingsController;
import com.android.car.dashcam.app.controllers.SnapshotController;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.app.viewmodels.DashcamViewModelFactory;
import com.android.car.dashcam.recording.RecordingLength;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.ui.core.CarUi;
import com.android.car.ui.toolbar.Tab;
import com.android.car.ui.toolbar.ToolbarController;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Activity for dashcam app */
public class DashcamActivity extends AppCompatActivity {
    private static final String TAG = DashcamActivity.class.getSimpleName();

    private static final int STORAGE_PERMISSIONS_CODE = 1;
    public static final int SHARE_REQUEST_CODE = 1;
    private CarDashcamManager mDashcamManager;
    private DashcamViewModel mDashcamViewModel;
    private PreviewController mPreviewController;
    private SnapshotController mSnapshotController;

    private SettingsController mSettingsController;
    private RecordingsController mRecordingsController;
    private ToolbarController mToolbarController;
    private List<Tab> mTabs;
    private int mPrevStateResId = -1;
    private long mSessionId;
    private boolean mIsRecording = false;
    private FloatingActionButton mFab;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dashcam);

        //Check if we have enabled reading external storage
        int permissionStatusRead = ContextCompat.checkSelfPermission(this,
                Manifest.permission.READ_EXTERNAL_STORAGE);
        int permissionStatusManage = ContextCompat.checkSelfPermission(this,
                Manifest.permission.MANAGE_EXTERNAL_STORAGE);
        int permissionFineLocation = ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION);
        int permissionCoarseLocation = ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_COARSE_LOCATION);

        if (permissionStatusRead != PackageManager.PERMISSION_GRANTED
                && permissionStatusManage != PackageManager.PERMISSION_GRANTED
                && permissionFineLocation != PackageManager.PERMISSION_GRANTED
                && permissionCoarseLocation != PackageManager.PERMISSION_GRANTED) {
            // Permission is not granted, request it
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.MANAGE_EXTERNAL_STORAGE,
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION, },
                    STORAGE_PERMISSIONS_CODE);
            //TODO: Disable recordings tab
        }

        mDashcamManager = new CarDashcamManager(this, this::handleConnectionState);

        mFab = findViewById(R.id.fab_record);
        mFab.setOnClickListener(v -> {
            if (mIsRecording) {
                stopRecording();
            } else {
                startRecording();
            }
        });
        mFab.show();

        mToolbarController = CarUi.requireToolbar(this);
        mToolbarController.setTitle(R.string.toolbar_title);
        mToolbarController.setLogo(getDrawable(R.drawable.ic_camera));
        mToolbarController.setShowTabsInSubpage(true);

        mTabs = new ArrayList<>();
        mTabs.add(Tab.builder().setText(getString(R.string.tab_label_live))
                .setIcon(getDrawable(R.drawable.live_view))
                .setSelectedListener(tab -> onLiveClicked())
                .build());
        mTabs.add(Tab.builder().setText(getString(R.string.tab_label_snapshot))
                .setIcon(getDrawable(R.drawable.ic_snapshot))
                .setSelectedListener(tab -> onSnapshotClicked())
                .build());
        mTabs.add(Tab.builder().setText(getString(R.string.tab_label_recordings))
                .setIcon(getDrawable(R.drawable.recents))
                //TODO check for permissions first.
                .setSelectedListener(tab -> onRecordingsClicked())
                .build());
        mTabs.add(Tab.builder().setText(getString(R.string.tab_label_settings))
                .setIcon(getDrawable(R.drawable.settings))
                .setSelectedListener(tab -> onSettingsClicked())
                .build());

        mDashcamViewModel = new ViewModelProvider(this,
                new DashcamViewModelFactory(getApplication(), mDashcamManager)).get(
                DashcamViewModel.class);
        View container = findViewById(R.id.content_container);
        mSettingsController = new SettingsController(container, mDashcamViewModel);
        mRecordingsController = new RecordingsController(this, container, mDashcamViewModel);
        mPreviewController = new PreviewController(container, mDashcamViewModel);
        mSnapshotController = new SnapshotController(container, mDashcamViewModel);

        mToolbarController.setTabs(mTabs, 0);

        mDashcamViewModel.getRecordingState().observe(this, rs -> {
            int resId = getCurrentDrawableResForRecordingState();
            if (mPrevStateResId == resId) return;
            mPrevStateResId = resId;
            mFab.setImageResource(getCurrentDrawableResForRecordingState());
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
            @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == STORAGE_PERMISSIONS_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                //Enable recordings tab.
            }
        }
    }


    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == SHARE_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            if (data != null && data.getComponent() != null) {
                String receivingPackageName = data.getComponent().getPackageName();
                for (ICarDashcamManager.SharableRecording recording :
                        mDashcamViewModel.getSharableRecordings()) {
                    Uri videoUri = FileProvider.getUriForFile(this,
                            "com.android.car.dashcam.app.fileprovider",
                            new File(recording.videoFilePath));

                    // Grant URI permission for the video file
                    grantUriPermission(receivingPackageName, videoUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
            }
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        mPreviewController.cleanup();
        mSnapshotController.cleanup();
        mRecordingsController.cleanup();
        mSettingsController.cleanup();
    }

    private int getCurrentDrawableResForRecordingState() {
        List<RecordingState> states = mDashcamViewModel.getRecordingStates();

        if (states.stream().anyMatch(s -> s.getState() == RecordingState.STATE_ERROR)) {
            return R.drawable.ic_recording_status_error;
        } else if (states.stream().anyMatch(
                s -> s.getState() == RecordingState.STATE_UNAVAILABLE)) {
            return R.drawable.ic_recording_status_unavailable;
        } else if (states.stream().anyMatch(s -> s.getState() == RecordingState.STATE_RECORDING)) {
            return R.drawable.ic_recording_status_recording;
        }

        return R.drawable.ic_recording_status_ready;
    }

    private void handleConnectionState(CarDashcamManager.ConnectionState connectionState) {
        Log.v(TAG, "handleConnectionState: " + connectionState);

        if (connectionState.isReady()) {
            mSettingsController.setup();
            mRecordingsController.setup();
            mPreviewController.setup();
            mSnapshotController.setup();
        }
    }

    private void onLiveClicked() {
        mPreviewController.setVisibility(View.VISIBLE);
        mSettingsController.setVisibility(View.GONE);
        mRecordingsController.setVisibility(View.GONE);
        mSnapshotController.setVisibility(View.GONE);
    }

    private void onSnapshotClicked() {
        mSnapshotController.setVisibility(View.VISIBLE);
        mPreviewController.setVisibility(View.GONE);
        mSettingsController.setVisibility(View.GONE);
        mRecordingsController.setVisibility(View.GONE);
    }

    private void onRecordingsClicked() {
        mDashcamViewModel.fetchRecordings();

        mRecordingsController.setVisibility(View.VISIBLE);
        mPreviewController.setVisibility(View.GONE);
        mSettingsController.setVisibility(View.GONE);
        mSnapshotController.setVisibility(View.GONE);
    }

    private void onSettingsClicked() {
        mSettingsController.setVisibility(View.VISIBLE);
        mPreviewController.setVisibility(View.GONE);
        mRecordingsController.setVisibility(View.GONE);
        mSnapshotController.setVisibility(View.GONE);
    }

    private void startRecording() {
        if (mDashcamViewModel.getCurrentCameraPreview() == null) {
            return;
        }

        List<Long> sessions = mDashcamViewModel.startRecording(
                List.of(mDashcamViewModel.getCurrentCameraPreview().getName()),
                new RecordingLength(RecordingLength.INDEFINITE, -1L));

        mSessionId = (sessions == null || sessions.isEmpty()) ? -1L : sessions.get(0);

        if (mSessionId >= 0) mIsRecording = true;
    }

    private void stopRecording() {
        if (mSessionId >= 0) {
            mDashcamViewModel.stopRecording(mSessionId);
            mIsRecording = false;
            mSessionId = -1;
        } else {
            //Stop all recordings
            List<RecordingState> states = mDashcamViewModel.getRecordingStates();
            states.forEach(it -> {
                if (it.getState() == RecordingState.STATE_RECORDING) {
                    mDashcamViewModel.stopRecording(it.getSessionId());
                }
            });
        }
    }
}
