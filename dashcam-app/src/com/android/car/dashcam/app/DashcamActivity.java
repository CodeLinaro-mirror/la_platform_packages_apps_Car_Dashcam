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

import static com.android.car.dashcam.app.controllers.NavController.RECORDINGS_VIEW;
import static com.android.car.dashcam.app.controllers.NavController.LIVE_VIEW;
import static com.android.car.dashcam.app.controllers.NavController.MESSAGE_VIEW;
import static com.android.car.dashcam.app.controllers.NavController.SETTINGS_VIEW;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.android.car.dashcam.IDashcamManager;
import com.android.car.dashcam.app.controllers.CameraPickerController;
import com.android.car.dashcam.app.controllers.FooterController;
import com.android.car.dashcam.app.controllers.HeaderController;
import com.android.car.dashcam.app.controllers.NavController;
import com.android.car.dashcam.app.controllers.PreviewController;
import com.android.car.dashcam.app.controllers.RecordButtonController;
import com.android.car.dashcam.app.controllers.RecordingsController;
import com.android.car.dashcam.app.controllers.SettingsController;
import com.android.car.dashcam.app.controllers.SmallPreviewController;
import com.android.car.dashcam.app.utils.OobeUtils;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;

import com.google.android.material.button.MaterialButton;

import dagger.hilt.android.AndroidEntryPoint;

import java.io.File;
import java.util.List;

/** Activity for dashcam app */
@AndroidEntryPoint(AppCompatActivity.class)
public class DashcamActivity extends Hilt_DashcamActivity {

    private static final int STORAGE_PERMISSIONS_CODE = 1;
    public static final int SHARE_REQUEST_CODE = 1;
    private RecordButtonController mRecordButtonController;
    private NavController mNavController;
    private DashcamViewModel mDashcamViewModel;
    private PreviewController mPreviewController;
    private SettingsController mSettingsController;
    private RecordingsController mRecordingsController;
    private HeaderController mHeaderController;
    private View mMessageView;
    private AlertDialog mDialog;
    private boolean mIsSetup = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dashcam);

        mDashcamViewModel = new ViewModelProvider(this).get(DashcamViewModel.class);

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
        }

        mMessageView = findViewById(R.id.message_view);
        showConnecting();

        mDashcamViewModel = new ViewModelProvider(this).get(DashcamViewModel.class);
        mDashcamViewModel.initDashcamManager(this::handleConnectionState);
    }

    private void setup() {
        mIsSetup = true;
        mRecordButtonController = new RecordButtonController(findViewById(R.id.record_button_view),
                mDashcamViewModel, this);
        mNavController = new NavController(findViewById(R.id.nav_bar_view), mDashcamViewModel,
                this);
        mHeaderController = new HeaderController(findViewById(R.id.header_view),
                mDashcamViewModel, this);
        SmallPreviewController smallPreviewController = new SmallPreviewController(
                findViewById(R.id.camera_previews_view), mDashcamViewModel, this);
        CameraPickerController cameraPickerController = new CameraPickerController(
                findViewById(R.id.camera_picker_view),
                mDashcamViewModel, this);
        mSettingsController = new SettingsController(findViewById(R.id.settings_view),
                mHeaderController, mNavController, mDashcamViewModel, this);
        FooterController footerController = new FooterController(findViewById(R.id.footer_view),
                mDashcamViewModel, this);
        mRecordingsController = new RecordingsController(this, findViewById(R.id.recordings_view),
                cameraPickerController, mHeaderController, mNavController,
                smallPreviewController, footerController, mDashcamViewModel, this);
        mPreviewController = new PreviewController(findViewById(R.id.preview_view),
                cameraPickerController, mHeaderController, mNavController, smallPreviewController,
                mDashcamViewModel, this);

        mRecordButtonController.setup();
        mNavController.setup();
        mHeaderController.setup();
        footerController.setup();
        smallPreviewController.setup();
        cameraPickerController.setup();
        mSettingsController.setup();
        mRecordingsController.setup();
        mPreviewController.setup();

        mNavController.setNavStateListener(navState -> {
            switch (navState) {
                case LIVE_VIEW -> onLiveClicked();
                case RECORDINGS_VIEW -> onRecordingsClicked();
                case SETTINGS_VIEW -> onSettingsClicked();
                default -> onNoneClicked();
            }
        });

        handleInsets();
        checkStorage();
    }

    private void handleInsets() {
        View root = findViewById(R.id.root);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars());

            v.setPadding(systemInsets.left, systemInsets.top, systemInsets.right,
                    systemInsets.bottom);

            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void checkStorage() {
        boolean isFirstRun = OobeUtils.isFirstRun(this);

        if (!mDashcamViewModel.hasStorageAvailable()) {
            showNoStorage();
        } else if (isFirstRun) {
            showWelcome();
        } else {
            // Check if restoring state, or showing live preview
            if (getIntent().getExtras() != null && getIntent().getExtras() != null) {
                mNavController.restoreInstanceState(getIntent().getExtras());
            } else {
                mNavController.setNavState(LIVE_VIEW);
            }
        }


        mDashcamViewModel.observeStorageDevices().observe(this, storages -> {
            // Check if dash cam service has storage
            if (!mDashcamViewModel.hasStorageAvailable() && !isFirstRun) {
                showNoStorageDialog();
            } else {
                if (mDialog != null) {
                    mDialog.dismiss();
                    mDialog = null;
                }
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (mNavController != null) {
            if (!mNavController.setPreviousNavState()) {
                super.onBackPressed();
            }
        }
    }

    private void onNoneClicked() {
        mHeaderController.setVisibility(View.GONE);
        mRecordButtonController.setVisibility(View.GONE);
        mPreviewController.setVisibility(View.GONE);
        mSettingsController.setVisibility(View.GONE);
        mRecordingsController.setVisibility(View.GONE);
    }

    private void onLiveClicked() {
        hideMessage();
        mSettingsController.setVisibility(View.GONE);
        mRecordingsController.setVisibility(View.GONE);
        mHeaderController.setVisibility(View.VISIBLE);
        mRecordButtonController.setVisibility(View.VISIBLE);
        mPreviewController.setVisibility(View.VISIBLE);
    }

    private void onRecordingsClicked() {
        hideMessage();
        mRecordButtonController.setVisibility(View.GONE);
        mDashcamViewModel.fetchRecordings();
        mPreviewController.setVisibility(View.GONE);
        mSettingsController.setVisibility(View.GONE);
        mHeaderController.setVisibility(View.VISIBLE);
        mRecordingsController.setVisibility(View.VISIBLE);
    }

    private void onSettingsClicked() {
        hideMessage();
        mRecordButtonController.setVisibility(View.GONE);
        mPreviewController.setVisibility(View.GONE);
        mRecordingsController.setVisibility(View.GONE);
        mHeaderController.setVisibility(View.VISIBLE);
        mSettingsController.setVisibility(View.VISIBLE);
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
                for (IDashcamManager.SharableRecording recording :
                        mDashcamViewModel.getSharableRecordings()) {
                    Uri videoUri = FileProvider.getUriForFile(this,
                            "com.android.car.dashcam.app.fileprovider",
                            new File(recording.videoFilePath));

                    // Grant URI permission for the video file
                    grantUriPermission(receivingPackageName, videoUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
            }
        } else {
            // returning from something else, probably storage
            checkStorage();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mNavController != null) {
            mNavController.saveInstanceState(outState);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        mNavController.cleanup();
        mPreviewController.cleanup();
        mRecordingsController.cleanup();
        mSettingsController.cleanup();
    }

    private void handleConnectionState(
            IDashcamManager.ServiceConnectionState serviceConnectionState) {
        if (serviceConnectionState.hasError()) {
            if (serviceConnectionState.getErrorCode() == IDashcamManager.ERROR_DISCONNECTED) {
                showError(serviceConnectionState.getErrorCode(),
                        serviceConnectionState.getErrorMessage());
                mDashcamViewModel.initDashcamManager(this::handleConnectionState);
            } else {
                showUnrecoverableError(serviceConnectionState.getErrorCode(),
                        serviceConnectionState.getErrorMessage());
            }
        } else if (serviceConnectionState.isReady()) {
            // Check if we have setup previously.
            if (!mIsSetup) {
                setup();
            } else {
                // Clear error and resume.
                checkStorage();
            }
        }
    }

    private void displayMessage(@StringRes int headerText,
            @StringRes int bodyText,
            @StringRes int buttonText) {
        displayMessage(headerText, null, bodyText, null, buttonText);
    }

    private void displayMessage(@StringRes int headerText, Object[] headerArgs,
            @StringRes int bodyText, Object[] bodyArgs,
            @StringRes int buttonText) {
        showMessage();

        String headerString = getString(headerText, headerArgs);
        TextView header = mMessageView.findViewById(R.id.message_text_header);
        header.setText(headerString);

        String bodyString = getString(bodyText, bodyArgs);
        TextView body = mMessageView.findViewById(R.id.message_text_body);
        body.setText(bodyString);

        Button button = mMessageView.findViewById(R.id.message_button);
        button.setText(buttonText);
    }

    private void showMessage() {
        if (mMessageView == null) return;

        mMessageView.setVisibility(View.VISIBLE);
    }

    private void hideMessage() {
        if (mMessageView == null) return;

        mMessageView.setVisibility(View.GONE);
    }

    private void showConnecting() {
        if (mNavController != null) {
            mNavController.setNavState(MESSAGE_VIEW);
        }
        Button button = mMessageView.findViewById(R.id.message_button);
        button.setVisibility(View.GONE);
        displayMessage(R.string.welcome_header, R.string.welcome_body_connecting,
                R.string.welcome_button);
    }

    private void showWelcome() {
        if (mNavController != null) {
            mNavController.setNavState(MESSAGE_VIEW);
        }
        Button button = mMessageView.findViewById(R.id.message_button);
        button.setVisibility(View.VISIBLE);
        button.setOnClickListener(v -> mNavController.setNavState(LIVE_VIEW));
        displayMessage(R.string.welcome_header, R.string.welcome_body_storage_found,
                R.string.welcome_button);
    }

    private void showNoStorage() {
        if (mNavController != null) {
            mNavController.setNavState(MESSAGE_VIEW);
        }
        Button button = mMessageView.findViewById(R.id.message_button);
        button.setVisibility(View.VISIBLE);
        button.setOnClickListener(v -> sendToStorageSettings());
        displayMessage(R.string.error_header_storage, R.string.error_body_storage,
                R.string.error_button_storage);
    }

    private void showError(int errorCode, String errorMessage) {
        if (mNavController != null){
            mNavController.setNavState(MESSAGE_VIEW);
        }
        Button button = mMessageView.findViewById(R.id.message_button);
        button.setVisibility(View.GONE);
        displayMessage(R.string.error_header_generic, new Integer[]{errorCode},
                R.string.error_body_generic, new String[]{errorMessage}, -1);
    }

    private void showUnrecoverableError(int errorCode, String errorMessage) {
        if (mNavController != null){
            mNavController.setNavState(MESSAGE_VIEW);
        }
        Button button = mMessageView.findViewById(R.id.message_button);
        button.setVisibility(View.VISIBLE);
        button.setOnClickListener(v -> restartApp(this));
        displayMessage(R.string.error_header_unrecoverable, new Integer[]{errorCode},
                R.string.error_body_unrecoverable, new String[]{errorMessage},
                R.string.error_button_unrecoverable);
    }

    private void showNoStorageDialog() {
        View dialogView =
                LayoutInflater.from(this)
                        .inflate(R.layout.dialog_layout, null);

        TextView titleTextView = dialogView.findViewById(R.id.dialog_title);
        TextView messageTextView = dialogView.findViewById(R.id.dialog_message);
        MaterialButton positiveButton = dialogView.findViewById(R.id.button_positive);
        MaterialButton negativeButton = dialogView.findViewById(R.id.button_negative);
        negativeButton.setVisibility(View.GONE);

        titleTextView.setText(R.string.dialog_error_header_storage);
        messageTextView.setText(R.string.dialog_error_body_storage);
        positiveButton.setText(R.string.dialog_error_button_storage);

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.AlertDialogTheme);
        builder.setView(dialogView);

        mDialog = builder.create();

        positiveButton.setOnClickListener(v -> sendToStorageSettings());

        mDialog.show();
    }

    private void sendToStorageSettings() {
        Intent intent = new Intent(Settings.ACTION_MEMORY_CARD_SETTINGS);

        PackageManager packageManager = getPackageManager();
        List<ResolveInfo> activities = packageManager.queryIntentActivities(intent,
                PackageManager.MATCH_DEFAULT_ONLY);
        boolean isIntentSafe = !activities.isEmpty();

        if (isIntentSafe && intent.resolveActivity(getPackageManager()) != null) {
            startActivity(intent);
        } else {
            intent = new Intent(Settings.ACTION_SETTINGS);
            startActivity(intent);
        }
    }

    private void restartApp(Context context) {
        Intent intent = context.getPackageManager().getLaunchIntentForPackage(
                context.getPackageName());
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE);

        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        alarmManager.set(AlarmManager.RTC, System.currentTimeMillis() + 100, pendingIntent);

        System.exit(0); // Or Process.killProcess(Process.myPid());
    }
}
