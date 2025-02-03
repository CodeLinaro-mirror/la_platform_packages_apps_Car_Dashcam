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
import static com.android.car.dashcam.app.controllers.NavController.NO_VIEW;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.android.car.dashcam.DashcamManager;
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

import dagger.hilt.android.AndroidEntryPoint;

import java.io.File;

/** Activity for dashcam app */
@AndroidEntryPoint(AppCompatActivity.class)
public class DashcamActivity extends Hilt_DashcamActivity {
    private static final String TAG = DashcamActivity.class.getSimpleName();

    private static final int STORAGE_PERMISSIONS_CODE = 1;
    public static final int SHARE_REQUEST_CODE = 1;
    private RecordButtonController mRecordButtonController;
    private NavController mNavController;
    private DashcamViewModel mDashcamViewModel;
    private PreviewController mPreviewController;
    private SettingsController mSettingsController;
    private RecordingsController mRecordingsController;
    private View mMessageView;
    private boolean mShouldShowNavBar = true;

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

        mDashcamViewModel = new ViewModelProvider(this).get(DashcamViewModel.class);
        mDashcamViewModel.initDashcamManager(this::handleConnectionState);

        mMessageView = findViewById(R.id.message_view);
    }

    private void setup() {
        mRecordButtonController = new RecordButtonController(findViewById(R.id.record_button_view),
                mDashcamViewModel, this);
        mNavController = new NavController(findViewById(R.id.nav_bar_view), mDashcamViewModel,
                this);
        HeaderController headerController = new HeaderController(findViewById(R.id.header_view),
                mDashcamViewModel, this);
        SmallPreviewController smallPreviewController = new SmallPreviewController(
                findViewById(R.id.camera_previews_view), mDashcamViewModel, this);
        CameraPickerController cameraPickerController = new CameraPickerController(
                findViewById(R.id.camera_picker_view),
                mDashcamViewModel, this);
        mSettingsController = new SettingsController(findViewById(R.id.settings_view),
                headerController, mNavController, mDashcamViewModel, this);
        FooterController footerController = new FooterController(findViewById(R.id.footer_view),
                mDashcamViewModel, this);
        mRecordingsController = new RecordingsController(this, findViewById(R.id.recordings_view),
                cameraPickerController, headerController, mNavController,
                smallPreviewController, footerController, mDashcamViewModel, this);
        mPreviewController = new PreviewController(findViewById(R.id.preview_view),
                cameraPickerController, headerController, mNavController,
                smallPreviewController, footerController, mDashcamViewModel, this);

        mRecordButtonController.setup();
        mNavController.setup();
        headerController.setup();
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
                case NavController.SETTINGS_VIEW -> onSettingsClicked();
                default -> onNoneClicked();
            }
        });

        handleInsets();

        // Check if dash cam service has storage
        if (!mDashcamViewModel.hasStorageAvailable()) {
            showNoStorage();
        // Check if OOBE
        } else if (OobeUtils.isFirstRun(this)) {
            showWelcome();
        // We have storage, no check if restoring state, or showing live preview
        } else {
            if (getIntent().getExtras() != null && getIntent().getExtras() != null) {
                mNavController.restoreInstanceState(getIntent().getExtras());
            } else {
                mNavController.setNavState(LIVE_VIEW);
            }
        }

        // Show or hide nav bar. Show or hide spacer
        mShouldShowNavBar = getResources().getBoolean(R.bool.show_navigation_toolbar);
        mNavController.setVisibility(mShouldShowNavBar ? View.VISIBLE : View.GONE);

        // If content can go under header we remove the spacer that is the same size as the header.
        // we could do this by changing the constraint here, but this seems more flexible to
        // account for any layout changes done with an RRO since we aren't looking at the parent
        // type and changing the layout params differently for each type.
        boolean contentUnderHeader = getResources().getBoolean(R.bool.allow_content_under_header);
        findViewById(R.id.header_view_space)
                .setVisibility(contentUnderHeader ? View.GONE : View.VISIBLE);

        boolean contentUnderFooter = getResources().getBoolean(R.bool.allow_content_under_footer);
        findViewById(R.id.footer_view_space)
                .setVisibility(contentUnderFooter ? View.GONE : View.VISIBLE);
    }

    private void onNoneClicked() {
        mRecordButtonController.setVisibility(View.GONE);
        mPreviewController.setVisibility(View.GONE);
        mSettingsController.setVisibility(View.GONE);
        mRecordingsController.setVisibility(View.GONE);
        mMessageView.setVisibility(View.VISIBLE);
    }

    private void onLiveClicked() {
        mMessageView.setVisibility(View.GONE);
        mSettingsController.setVisibility(View.GONE);
        mRecordingsController.setVisibility(View.GONE);
        mRecordButtonController.setVisibility(View.VISIBLE);
        mPreviewController.setVisibility(View.VISIBLE);
    }

    private void onRecordingsClicked() {
        if (!mShouldShowNavBar) mRecordButtonController.setVisibility(View.GONE);
        mMessageView.setVisibility(View.GONE);
        mDashcamViewModel.fetchRecordings();
        mPreviewController.setVisibility(View.GONE);
        mSettingsController.setVisibility(View.GONE);
        mRecordingsController.setVisibility(View.VISIBLE);
    }

    private void onSettingsClicked() {
        if (!mShouldShowNavBar) mRecordButtonController.setVisibility(View.GONE);
        mMessageView.setVisibility(View.GONE);
        mPreviewController.setVisibility(View.GONE);
        mRecordingsController.setVisibility(View.GONE);
        mSettingsController.setVisibility(View.VISIBLE);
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
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        mNavController.saveInstanceState(outState);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        mNavController.cleanup();
        mPreviewController.cleanup();
        mRecordingsController.cleanup();
        mSettingsController.cleanup();
    }

    private void handleConnectionState(DashcamManager.ConnectionState connectionState) {
        if (connectionState.isReady()) {
            setup();
        }

        if (connectionState.hasError()) {
            showError();
        }
    }

    private void displayMessage(@StringRes int headerText, @StringRes int bodyText,
            @StringRes int buttonText) {
        TextView header = mMessageView.findViewById(R.id.message_text_header);
        header.setText(headerText);
        TextView body = mMessageView.findViewById(R.id.message_text_body);
        body.setText(bodyText);
        Button button = mMessageView.findViewById(R.id.message_button);
        button.setText(buttonText);
    }

    private void showWelcome() {
        mNavController.setNavState(NO_VIEW);
        displayMessage(R.string.welcome_header, R.string.welcome_body,
                R.string.welcome_button);
        Button button = mMessageView.findViewById(R.id.message_button);
        button.setOnClickListener(v -> mNavController.setNavState(LIVE_VIEW));
    }

    private void showNoStorage() {
        mNavController.setNavState(NO_VIEW);
        displayMessage(R.string.error_header_storage, R.string.error_body_storage,
                R.string.error_button_storage);
        Button button = mMessageView.findViewById(R.id.message_button);
        button.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_MEMORY_CARD_SETTINGS);
            if (intent.resolveActivity(getPackageManager()) != null) {
                startActivity(intent);
            } else {
                intent = new Intent(Settings.ACTION_SETTINGS);
                startActivity(intent);
            }
        });
    }

    private void showError() {
        mNavController.setNavState(NO_VIEW);
        displayMessage(R.string.error_header_generic, R.string.error_body_generic,
                R.string.error_button_generic);
        Button button = mMessageView.findViewById(R.id.message_button);
        button.setOnClickListener(v -> restartApp(this));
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
