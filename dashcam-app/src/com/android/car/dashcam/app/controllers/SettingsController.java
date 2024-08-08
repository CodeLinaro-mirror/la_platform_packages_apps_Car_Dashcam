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

import static com.android.car.dashcam.recording.RecordingState.STATE_ACCESSED;
import static com.android.car.dashcam.recording.RecordingState.STATE_ERROR;
import static com.android.car.dashcam.recording.RecordingState.STATE_FINISHED;
import static com.android.car.dashcam.recording.RecordingState.STATE_READY;
import static com.android.car.dashcam.recording.RecordingState.STATE_RECORDING;
import static com.android.car.dashcam.recording.RecordingState.STATE_UNAVAILABLE;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.SpinnerAdapter;
import android.widget.TextView;
import android.widget.Toast;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.adapters.CameraSpinnerAdapter;
import com.android.car.dashcam.app.adapters.TriggerAdapter;
import com.android.car.dashcam.app.utils.PlaylistUtils;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.recording.playlist.SegmentMetaData;
import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.source.frame.CameraDescription;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Controller for settings UI */
public class SettingsController extends Controller {

    private static final String TAG = SettingsController.class.getSimpleName();
    Map<CameraDescription, Button> mCameraToButtonMap = new HashMap<>();
    private Spinner mCameraPicker;
    private Spinner mCameraCount;
    private SpinnerAdapter mCameraSpinnerAdapter;
    private SpinnerAdapter mCameraCountSpinnerAdapter;

    public SettingsController(View view, DashcamViewModel mDashcamViewModel) {
        super(view, view.findViewById(R.id.settings_view), mDashcamViewModel);

        view.findViewById(R.id.delete_recordings_button).setOnClickListener(
                v -> showRecordingsListDialog(recording -> {
                    mDashcamViewModel.deleteRecording(recording);
                    mDashcamViewModel.fetchRecordings();
                }));

        view.findViewById(R.id.restart_EVS_button).setOnClickListener(v -> {
            ActivityManager am = (ActivityManager) view.getContext().getSystemService(
                    Context.ACTIVITY_SERVICE);
            for (ActivityManager.RunningAppProcessInfo processInfo : am.getRunningAppProcesses()) {
                if (processInfo.processName.startsWith("ais_server")) {
                    android.os.Process.killProcess(processInfo.pid);
                }
            }
        });

        view.findViewById(R.id.delete_all_button).setOnClickListener(v -> {
            mDashcamViewModel.fetchRecordings();
            for (Recording recordingMetaData :
                    mDashcamViewModel.getRecordings().getValue()) {
                mDashcamViewModel.deleteRecording(recordingMetaData);
            }
        });
    }

    @Override
    public void setVisibility(int visibility) {
        mContent.setVisibility(visibility);
    }

    @Override
    public void setup() {
        ViewGroup container = mContent.findViewById(R.id.recording_status_buttons_container);
        List<CameraDescription> cameras = mDashcamViewModel.getCameras();

        // Camera status buttons
        for (CameraDescription camera : cameras) {
            container.removeAllViews();
            View statusButton = LayoutInflater.from(container.getContext()).inflate(
                    R.layout.camera_button, container, false);
            String cameraName = camera.getName();
            ((TextView) statusButton.findViewById(R.id.camera_status_label)).setText(cameraName);
            ((Button) statusButton.findViewById(R.id.camera_status_button)).setText(cameraName);
            statusButton.findViewById(R.id.camera_status_button).setOnClickListener(
                    v -> showRecordingStatusDialog(camera));
            container.addView(statusButton);
            mCameraToButtonMap.put(camera, statusButton.findViewById(R.id.camera_status_button));
        }
        mDashcamViewModel.getRecordingState().observeForever(this::updateRecordingStatusButton);

        // Camera picker
        List<String> cameraNames =
                cameras.stream()
                        .map(CameraDescription::getName)
                        .collect(Collectors.toCollection(ArrayList::new));

        mCameraPicker = mContent.findViewById(R.id.camera_picker);
        mCameraSpinnerAdapter = new CameraSpinnerAdapter(mContent.getContext(), cameraNames);
        mCameraPicker.setAdapter(mCameraSpinnerAdapter);
        mCameraPicker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                mDashcamViewModel.setCurrentCamera(cameras.get(position));
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        // Cameras to show
        List<String> cameraNumbers = IntStream.rangeClosed(1, cameras.size()).mapToObj(
                String::valueOf).collect(Collectors.toList());
        mCameraCount = mContent.findViewById(R.id.cameras_to_show_picker);
        mCameraCountSpinnerAdapter = new CameraSpinnerAdapter(mContent.getContext(), cameraNumbers);
        mCameraCount.setAdapter(mCameraCountSpinnerAdapter);
        mCameraCount.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                mDashcamViewModel.setCameraToShowCount(
                        Integer.parseInt(cameraNumbers.get(position)));
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        // Triggers
        List<TriggerDesc> triggers = mDashcamViewModel.getTriggers();
        if (triggers != null) {
            ListView triggerListView = mContent.findViewById(R.id.trigger_list);
            TriggerAdapter triggerAdapter = new TriggerAdapter(mContent.getContext(), triggers);
            triggerListView.setAdapter(triggerAdapter);
        }
    }

    @Override
    public void cleanup() {
        // Nothing to clean up;
    }

    private void updateRecordingStatusButton(RecordingState state) {

        CameraDescription camera = mDashcamViewModel.getCamera(state.getCameraId());

        Button mRecordingStatusButton = mCameraToButtonMap.get(camera);

        if (mRecordingStatusButton != null) {
            String message = getRecordingButtonMessage(state);
            mRecordingStatusButton.setText(message);

            switch (state.getState()) {
                case STATE_READY:
                    mRecordingStatusButton.setBackgroundColor(Color.GREEN);
                    break;
                case STATE_RECORDING:
                    mRecordingStatusButton.setBackgroundColor(Color.BLUE);
                    break;
                case STATE_UNAVAILABLE:
                    mRecordingStatusButton.setBackgroundColor(Color.RED);
                    break;
                default:
                    mRecordingStatusButton.setBackgroundColor(Color.GRAY);
            }
        }
    }

    private String getRecordingButtonMessage(RecordingState state) {
        if (state == null) return "Initializing";

        String message = "";
        switch (state.getState()) {
            case STATE_UNAVAILABLE:
                message = "Unavailable";
                break;
            case STATE_ACCESSED:
                message = "Accessed";
                break;
            case STATE_READY:
                message = "Ready";
                break;
            case STATE_RECORDING:
                message = "Recording";
                break;
            case STATE_FINISHED:
                message = "Finished";
                break;
            case STATE_ERROR:
                message = "Error";
                break;
        }
        return message;
    }

    private String getRecordingStatusMessage(RecordingState state, CameraDescription camera) {
        if (state == null) return "Initializing";

        String message = "";
        switch (state.getState()) {
            case STATE_UNAVAILABLE:
                message = "Unavailable - No external storage";
                break;
            case STATE_ACCESSED:
                message = "Stream is being accessed";
                break;
            case STATE_READY:
                message = "Ready to record";
                break;
            case STATE_RECORDING:
                message = String.format(Locale.getDefault(),
                        "Recording %s on camera %s in progress. SessionId: %d GroupId %d",
                        state.getTrigger().getDescription(),
                        camera.getName(),
                        state.getSessionId(),
                        state.getGroupId());
                break;
            case STATE_FINISHED:
                message = String.format(Locale.getDefault(),
                        "Recording %s on camera %s is finished. SessionId: %d GroupId %d",
                        state.getTrigger().getDescription(),
                        camera.getName(),
                        state.getSessionId(),
                        state.getGroupId());
                break;
            case STATE_ERROR:
                message = "Recording Error";
                break;
        }
        return message;
    }

    private void showRecordingStatusDialog(CameraDescription camera) {
        AlertDialog.Builder builder = new AlertDialog.Builder(mContainer.getContext());
        builder.setTitle("Recording status:");

        // Get the current recording state from your ViewModel
        RecordingState state = mDashcamViewModel.getRecordingStateForCamera(camera.getSensorId());

        // Set the message based on the state
        String message = getRecordingStatusMessage(state, camera);
        builder.setMessage(message);

        builder.setPositiveButton(android.R.string.ok, null); // Add an OK button
        AlertDialog dialog = builder.create();

        // Observe changes in the recording state to update the dialog
        mDashcamViewModel.getRecordingState().observeForever(newState -> {
            if (dialog.isShowing() && newState.getCameraId() == camera.getSensorId()) {
                String newMessage = getRecordingStatusMessage(newState, camera);
                dialog.setMessage(newMessage);
            }
        });

        dialog.show();
    }

    private void showRecordingsListDialog(Consumer<Recording> recordingSelecteCallback) {
        List<Recording> recordings = mDashcamViewModel.getRecordings().getValue();

        if (recordings == null || recordings.isEmpty()) {
            Toast.makeText(mContainer.getContext(), "No recordings found.",
                    Toast.LENGTH_SHORT).show();
            Log.w(TAG, "No recordings found.");
            return;
        }

        recordings.sort(Comparator.comparing(
                recording -> PlaylistUtils.extractTimestamp(recording.getM3u8File())));

        // Create a custom ArrayAdapter for the list items
        ArrayAdapter<Recording> adapter = new ArrayAdapter<>(mContainer.getContext(), 0,
                recordings) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                Recording recording = getItem(position);

                // Inflate a custom layout for each list item
                if (convertView == null) {
                    convertView = LayoutInflater.from(mContent.getContext()).inflate(
                            R.layout.recording_list_item, parent, false);
                }

                // Set the recording information and thumbnail
                TextView fileNameTextView = convertView.findViewById(R.id.file_name_text_view);
                TextView triggerTextView = convertView.findViewById(R.id.trigger_text_view);
                ImageView thumbnailImageView = convertView.findViewById(R.id.thumbnail_image_view);

                if (mDashcamViewModel.getRecordingPlayList(recording) == null) {
                    Log.e(TAG, "Failed to read and parse segments in m3u8: "
                            + recording.getM3u8File());
                    return convertView;
                }

                List<SegmentMetaData> segments = mDashcamViewModel.getRecordingPlayList(
                        recording).getSegments();
                String title = PlaylistUtils.extractCamera(recording.getM3u8File());
                title += " : " + PlaylistUtils.extractTimestamp(recording.getM3u8File());
                fileNameTextView.setText(title);
                Set<String> triggers = segments.stream().map(
                        SegmentMetaData::getTriggerName).collect(Collectors.toSet());
                String formattedTriggers = String.join(", ", triggers);

                triggerTextView.setText(formattedTriggers);

                // Set the thumbnail (using Glide or other image loading library)
                if (recording.getThumbnailUri() != null && !TextUtils.isEmpty(
                        recording.getThumbnailUri())) {
                    try (FileInputStream fis = new FileInputStream(recording.getThumbnailUri())) {
                        Bitmap bitmap = BitmapFactory.decodeStream(fis);
                        if (bitmap != null) {
                            int thumbnailSize = 64;
                            bitmap = Bitmap.createScaledBitmap(bitmap, thumbnailSize, thumbnailSize,
                                    false);
                            thumbnailImageView.setImageBitmap(bitmap);
                        } else {
                            thumbnailImageView.setImageResource(R.drawable.ic_camera);
                        }

                    } catch (IOException e) {
                        Log.e(TAG, "Error loading thumbnail", e);
                        thumbnailImageView.setImageResource(R.drawable.ic_camera); // Fallback
                    }
                } else {
                    // If no thumbnail is available, set a default image or placeholder
                    thumbnailImageView.setImageResource(R.drawable.ic_camera);
                }

                return convertView;
            }
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(mContainer.getContext());
        builder.setTitle("Recordings");
        builder.setAdapter(adapter,
                (dialog, which) -> recordingSelecteCallback.accept(recordings.get(which)));
        builder.show();
    }
}
