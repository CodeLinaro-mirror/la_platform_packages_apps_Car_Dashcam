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
import static com.android.car.dashcam.recording.RecordingState.STATE_DELETE;
import static com.android.car.dashcam.recording.RecordingState.STATE_ERROR;
import static com.android.car.dashcam.recording.RecordingState.STATE_FINISHED;
import static com.android.car.dashcam.recording.RecordingState.STATE_READY;
import static com.android.car.dashcam.recording.RecordingState.STATE_RECORDING;
import static com.android.car.dashcam.recording.RecordingState.STATE_UNAVAILABLE;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.SpinnerAdapter;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.StringRes;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.adapters.CameraSpinnerAdapter;
import com.android.car.dashcam.app.adapters.TriggerAdapter;
import com.android.car.dashcam.app.utils.PlaylistUtils;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingState;
import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.source.frame.CameraDescription;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Controller for settings UI */
public class SettingsController extends Controller {

    private static final String TAG = SettingsController.class.getSimpleName();
    Map<CameraDescription, Button> mCameraToButtonMap = new HashMap<>();
    private Spinner mCameraPicker;
    private SpinnerAdapter mCameraSpinnerAdapter;

    public SettingsController(View view, DashcamViewModel mDashcamViewModel) {
        super(view, view.findViewById(R.id.settings_view), mDashcamViewModel);
        Context context = view.getContext();

        view.findViewById(R.id.delete_recordings_button).setOnClickListener(
                v -> showRecordingsListDialog(recording -> {
                    mDashcamViewModel.deleteRecording(recording, null);
                    mDashcamViewModel.fetchRecordings();
                }));

        view.findViewById(R.id.delete_all_button).setOnClickListener(v -> {
            mDashcamViewModel.fetchRecordings();
            List<Recording> recordings = mDashcamViewModel.getRecordings().getValue();
            if (recordings == null || recordings.isEmpty()) {
                Toast.makeText(context, R.string.toast_delete_all_no_found,
                        Toast.LENGTH_SHORT).show();
                Log.w(TAG, "No recordings found.");
                return;
            }

            AlertDialog.Builder builder = new AlertDialog.Builder(context);
            builder.setTitle(R.string.dialog_delete_all_title);
            builder.setMessage(R.string.dialog_delete_all_desc);
            builder.setPositiveButton(R.string.dialog_delete_all_confirm_button,
                    (dialog, which) -> {
                        for (Recording recordingMetaData :
                                mDashcamViewModel.getRecordings().getValue()) {
                            mDashcamViewModel.deleteRecording(recordingMetaData, null);
                        }
                    });
            builder.setNegativeButton(R.string.dialog_delete_all_cancel_button, (dialog, which) -> {
            });
            AlertDialog dialog = builder.create();
            dialog.show();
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
        List<String> cameraNames = cameras.stream().map(CameraDescription::getName).collect(
                Collectors.toCollection(ArrayList::new));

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
        if (state == null) return;

        CameraDescription camera = mDashcamViewModel.getCamera(state.getCameraId());

        Button mRecordingStatusButton = mCameraToButtonMap.get(camera);

        if (mRecordingStatusButton != null) {
            String message = mContainer.getContext().getString(getRecordingButtonMessage(state));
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

    private @StringRes int getRecordingButtonMessage(RecordingState state) {
        if (state == null) {
            return R.string.button_state_recording_init;
        }

        return switch (state.getState()) {
            case STATE_UNAVAILABLE -> R.string.button_state_recording_unavailable;
            case STATE_ACCESSED -> R.string.button_state_recording_accessed;
            case STATE_READY -> R.string.button_state_recording_ready;
            case STATE_RECORDING -> R.string.button_state_recording_recording;
            case STATE_FINISHED -> R.string.button_state_recording_finished;
            case STATE_ERROR -> R.string.button_state_recording_error;
            case STATE_DELETE -> R.string.button_state_recording_deleted;
            default -> R.string.button_state_recording_init;
        };
    }

    private String getRecordingStatusMessage(RecordingState state, CameraDescription camera) {
        Context context = mContainer.getContext();

        if (state == null) return context.getString(R.string.state_recording_init);

        return switch (state.getState()) {
            case STATE_UNAVAILABLE -> context.getString(R.string.state_recording_unavailable);
            case STATE_ACCESSED -> context.getString(R.string.state_recording_accessed);
            case STATE_READY -> context.getString(R.string.state_recording_ready);
            case STATE_RECORDING -> {
                String trigger =
                        state.getTrigger() == null ? "Manual" : state.getTrigger().getDescription();
                yield context.getString(R.string.state_recording_recording,
                        trigger, camera.getName(), state.getSessionId(), state.getGroupId());
            }
            case STATE_FINISHED -> context.getString(R.string.state_recording_finished,
                    camera.getName(),
                    state.getSessionId(), state.getGroupId());
            case STATE_DELETE -> context.getString(R.string.state_recording_deleted);
            case STATE_ERROR -> context.getString(R.string.state_recording_error);
            default -> "";
        };
    }

    private void showRecordingStatusDialog(CameraDescription camera) {
        AlertDialog.Builder builder = new AlertDialog.Builder(mContainer.getContext());
        builder.setTitle(R.string.dialog_state_recording_title);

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
            Toast.makeText(mContainer.getContext(), R.string.dialog_recordings_list_no_found,
                    Toast.LENGTH_SHORT).show();
            Log.w(TAG, "No recordings found.");
            return;
        }

        // Group recordings by session ID
        Map<Long, List<Recording>> groupedRecordings = recordings.stream().collect(
                Collectors.groupingBy(Recording::getSessionId));

        // Create a list of unique recordings (one per session)
        List<Recording> uniqueRecordings = new ArrayList<>(groupedRecordings.values().stream()
                .map(group -> group.get(0)) // Take the first recording from each group
                .collect(Collectors.toList()));

        uniqueRecordings.sort(Comparator.comparing(
                recording -> PlaylistUtils.extractTimestamp(recording.getM3u8File())));

        // Create a custom ArrayAdapter for the list items
        ArrayAdapter<Recording> adapter = new ArrayAdapter<>(mContainer.getContext(), 0,
                uniqueRecordings) {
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

                String camera = PlaylistUtils.extractCamera(recording.getM3u8File());
                String time = PlaylistUtils.extractTimestamp(recording.getM3u8File()).toString();
                fileNameTextView.setText(this.getContext().getString(
                        R.string.dialog_recordings_list_file_name, camera, time));

                if (mDashcamViewModel.getRecordingsMetadata(recording) == null) {
                    Log.e(TAG, "Failed to read and parse segments in m3u8: "
                            + recording.getM3u8File());
                    return convertView;
                }

                List<TriggerDesc> triggers = mDashcamViewModel.getTriggers();

                // Use groupedRecordings to get all segments for the session
                Set<String> uniqueTriggerDescriptions =
                        groupedRecordings.get(recording.getSessionId()).stream()
                                .flatMap(r -> mDashcamViewModel.getRecordingsMetadata()
                                        .get(r).getSegments().stream()
                                        .map(segment -> triggers.stream()
                                                .filter(trigger -> trigger.getTriggerName()
                                                        .equals(segment.getTriggerName())).map(
                                TriggerDesc::getDescription)
                                                .findFirst()
                                                .orElse(segment.getTriggerName())))
                                .collect(Collectors.toSet());

                String formattedTriggers = String.join(", ", uniqueTriggerDescriptions);
                triggerTextView.setText(formattedTriggers);

                // Set the thumbnail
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
        builder.setTitle(R.string.dialog_recordings_list_title);
        builder.setAdapter(adapter,
                (dialog, which) -> recordingSelecteCallback.accept(uniqueRecordings.get(which)));
        Dialog dialog = builder.show();

        WindowManager.LayoutParams layoutParams = new WindowManager.LayoutParams();
        Window window = dialog.getWindow();
        layoutParams.copyFrom(window.getAttributes());

        layoutParams.width = 800;
        layoutParams.height = 600;

        window.setAttributes(layoutParams);
    }
}
