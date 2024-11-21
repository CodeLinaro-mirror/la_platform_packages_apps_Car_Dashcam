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

import static androidx.core.app.ActivityCompat.startActivityForResult;

import static com.android.car.dashcam.app.DashcamActivity.SHARE_REQUEST_CODE;
import static com.android.car.dashcam.utils.CameraUtils.SERVICE_TYPE_FRONTVIEW;
import static com.android.car.dashcam.utils.CameraUtils.SERVICE_TYPE_LEFTVIEW;
import static com.android.car.dashcam.utils.CameraUtils.SERVICE_TYPE_REARVIEW;
import static com.android.car.dashcam.utils.CameraUtils.SERVICE_TYPE_RIGHTVIEW;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.location.Location;
import android.net.Uri;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.car.dashcam.ICarDashcamManager;
import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.adapters.RecordingsAdapter;
import com.android.car.dashcam.app.player.RecordingPlayer;
import com.android.car.dashcam.app.utils.PlaylistUtils;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.playlist.SegmentMetaData;
import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.source.frame.CameraDescription;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

/** Controller for Recordings UI */
public class RecordingsController extends Controller {

    private static final String TAG = RecordingsController.class.getSimpleName();
    private final Activity mActivity;
    private RecordingPlayer mRecordingPlayer;
    private RecyclerView mRecordingsRecyclerView;

    public RecordingsController(Activity activity, View container,
            DashcamViewModel mDashcamViewModel) {
        super(container, container.findViewById(R.id.recordings_view), mDashcamViewModel);
        this.mActivity = activity;
        mRecordingsRecyclerView = container.findViewById(R.id.recordings_rv);
        mRecordingsRecyclerView.setLayoutManager(new GridLayoutManager(container.getContext(), 4));
    }

    @Override
    public void setVisibility(int visibility) {
        mContent.setVisibility(visibility);
    }

    @Override
    public void setup() {
        mDashcamViewModel.onRecorderConnected();
        mDashcamViewModel.fetchRecordings();

        RecordingsAdapter adapter = new RecordingsAdapter(
                mDashcamViewModel.getRecordings().getValue(),
                mDashcamViewModel.getRecordingsMetadata(),
                mDashcamViewModel.getTriggers(),
                this::showMultiCameraModal);
        mRecordingsRecyclerView.setAdapter(adapter);

        mDashcamViewModel.getRecordings()
                .observe(((AppCompatActivity) mContainer.getContext()), adapter::updateRecordings);
    }

    @Override
    public void cleanup() {
        //Nothing to clean up.
    }

    private void showMultiCameraModal(Recording recording) {
        mDashcamViewModel.fetchRecordings();

        List<Recording> groupRecordings = Objects.requireNonNull(
                        mDashcamViewModel.getRecordings().getValue()).stream()
                .filter(rec -> rec.getGroupId() == recording.getGroupId())
                .collect(Collectors.toList());

        AlertDialog.Builder builder = new AlertDialog.Builder(mContainer.getContext());
        // Create a custom title view
        View titleView = LayoutInflater.from(mContainer.getContext())
                .inflate(R.layout.multi_camera_modal_title, null);
        TextView titleTextView = titleView.findViewById(R.id.dialog_title);
        String title = buildTitle(groupRecordings, false);
        titleTextView.setText(title);

        // Set the custom title view and adjust font size
        builder.setCustomTitle(titleView);
        titleTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);

        View dialogView = LayoutInflater.from(mContainer.getContext()).inflate(
                R.layout.multi_camera_modal, null);

        ImageView frontThumbnail = dialogView.findViewById(R.id.front_thumbnail);
        ImageView leftThumbnail = dialogView.findViewById(R.id.left_thumbnail);
        ImageView rightThumbnail = dialogView.findViewById(R.id.right_thumbnail);
        ImageView rearThumbnail = dialogView.findViewById(R.id.rear_thumbnail);

        Button shareButton = dialogView.findViewById(R.id.button_share);
        shareButton.setOnClickListener(view -> {
            mDashcamViewModel.generateSharableRecordings(groupRecordings,
                    sharableRecordings -> {
                        if (sharableRecordings != null && !sharableRecordings.isEmpty()) {
                            shareRecording(sharableRecordings);
                        } else {
                            Log.w(TAG, "Attempting to share a null recording");
                        }
                    });
        });

        frontThumbnail.setOnClickListener(
                v -> handleCarThumbnailClick(SERVICE_TYPE_FRONTVIEW, groupRecordings));
        leftThumbnail.setOnClickListener(
                v -> handleCarThumbnailClick(SERVICE_TYPE_LEFTVIEW, groupRecordings));
        rightThumbnail.setOnClickListener(
                v -> handleCarThumbnailClick(SERVICE_TYPE_RIGHTVIEW, groupRecordings));
        rearThumbnail.setOnClickListener(
                v -> handleCarThumbnailClick(SERVICE_TYPE_REARVIEW, groupRecordings));

        for (Recording rmd : groupRecordings) {
            int cameraType = rmd.getSensorId();
            ImageView thumbnailView = getThumbnailViewForCamera(cameraType, dialogView);
            if (thumbnailView != null && rmd.getThumbnailUri() != null) {
                try (FileInputStream fis = new FileInputStream(rmd.getThumbnailUri())) {
                    Bitmap bitmap = BitmapFactory.decodeStream(fis);
                    thumbnailView.setImageBitmap(bitmap);
                } catch (IOException e) {
                    Log.e(TAG, "Error loading thumbnail", e);
                    thumbnailView.setImageResource(R.drawable.ic_camera);
                }
            }
        }

        builder.setView(dialogView);
        builder.show().getWindow().setLayout(900, 900);
    }

    /** Handle a click by playing all segments in a the grouped recordings for that cameraType */
    private void handleCarThumbnailClick(int cameraType, List<Recording> groupRecordings) {
        if (groupRecordings == null || groupRecordings.isEmpty()) {
            Toast.makeText(mContent.getContext(), R.string.toast_recording_playback_no_recording,
                    Toast.LENGTH_SHORT).show();
            return;
        }

        boolean hasCameraRecording = groupRecordings.stream().anyMatch(
                recording -> recording.getSensorId() == cameraType);

        if (hasCameraRecording) {
            onSelectVideoPlaylist(groupRecordings, cameraType, buildTitle(groupRecordings, true));
        } else {
            Toast.makeText(mContent.getContext(), R.string.toast_recording_playback_no_camera,
                    Toast.LENGTH_SHORT).show();
        }
    }

    /** Plays playlist, pass in all recordings with the same groupId */
    public void onSelectVideoPlaylist(List<Recording> groupedRecordings, int sensorId,
            String title) {
        Log.v(TAG, "Playing: " + groupedRecordings);

        // Filter recordings for the selected camera
        List<Recording> recordingsForGroupAndCamera = groupedRecordings.stream()
                .filter(r -> r.getSensorId() == sensorId)
                .collect(Collectors.toList());

        // Gather and sort segments (using the ViewModel's playlist data)
        List<SegmentMetaData> allSegments = recordingsForGroupAndCamera.stream()
                .flatMap(recording -> mDashcamViewModel.getRecordingsMetadata()
                        .get(recording)
                        .getSegments()
                        .stream())
                .distinct()
                .sorted(Comparator.comparing(SegmentMetaData::getSegmentTimestamp))
                .collect(Collectors.toList());

        mRecordingPlayer = new RecordingPlayer(mContainer.getContext(), title, allSegments);
        mRecordingPlayer.setOnDismissListener(dialog -> Log.d(TAG, "Video dismissed"));
        mRecordingPlayer.play();
    }

    private void shareRecording(List<ICarDashcamManager.SharableRecording> sharableRecordings) {
        List<String> videoFilePaths = new ArrayList<>();
        ArrayList<String> metaDataJson = new ArrayList<>();

        sharableRecordings.forEach(recordingData -> {
            videoFilePaths.add(recordingData.videoFilePath);
            metaDataJson.add(recordingData.metadataJsonFilePath);
        });

        Intent shareIntent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        shareIntent.setType("application/octet-stream");

        // Add the video file URIs
        ArrayList<Uri> videoUris = new ArrayList<>();
        for (String videoFilePath : videoFilePaths) {
            Uri videoUri = FileProvider.getUriForFile(mContainer.getContext(),
                    "com.android.car.dashcam.app.fileprovider",
                    new File(videoFilePath));
            videoUris.add(videoUri);
        }

        ArrayList<Uri> jsonUris = new ArrayList<>();
        for (String jsonFilePath : metaDataJson) {
            Uri jsonUri = FileProvider.getUriForFile(mContainer.getContext(),
                    "com.android.car.dashcam.app.fileprovider",
                    new File(jsonFilePath));
            jsonUris.add(jsonUri);
        }

        shareIntent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, videoUris);
        shareIntent.putParcelableArrayListExtra(Intent.EXTRA_TEXT, jsonUris);
        Intent chooserIntent = Intent.createChooser(shareIntent, "Share Dashcam Recording");
        startActivityForResult(mActivity, chooserIntent, SHARE_REQUEST_CODE, null);
    }


    private String buildTitle(List<Recording> groupedRecordings, boolean showCamera) {
        Context context = mContainer.getContext();

        if (groupedRecordings == null) {
            return context.getString(R.string.list_recording_playback_title_unknown);
        }

        List<TriggerDesc> triggers = mDashcamViewModel.getTriggers();

        StringBuilder sb = new StringBuilder();

        Recording earliestRecording = groupedRecordings.stream()
                .min(Comparator.comparing(Recording::getStartTimestampMs))
                .orElse(null);

        if (earliestRecording == null) {
            return context.getString(R.string.list_recording_playback_title_unknown);
        }

        CameraDescription camera = mDashcamViewModel.getCamera(earliestRecording.getSensorId());

        LocalDateTime localDateTime = PlaylistUtils.convertTimestampMSToDate(
                earliestRecording.getStartTimestampMs());
        String time = localDateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        Location location = earliestRecording.getLocation();
        String locationString = (location != null)
                ? String.format(Locale.getDefault(),
                "%f:%f", location.getLatitude(), location.getLongitude())
                : context.getString(R.string.list_recording_playback_title_no_loc);

        List<String> uniqueTriggerDescriptions = groupedRecordings.stream()
                .filter(Objects::nonNull)
                .flatMap(recording -> mDashcamViewModel.getRecordingsMetadata().get(recording)
                        .getPlaylistMetaDataElements().stream()
                        .map(element -> triggers.stream()
                                .filter(trigger -> trigger.getTriggerName().equals(
                                        element.getEventName()))
                                .map(TriggerDesc::getDescription)
                                .findFirst()
                                // Fallback to trigger name if no description is found
                                .orElse(element.getEventName())))
                .distinct()
                .collect(Collectors.toList());
        String formattedTriggers = String.join(", ", uniqueTriggerDescriptions);
        if (showCamera && camera != null) {
            sb.append(context.getString(R.string.list_recording_playback_title_w_camera,
                    camera.getName(), formattedTriggers, time, locationString));
        } else {
            sb.append(context.getString(R.string.list_recording_playback_title_wo_camera,
                    formattedTriggers, time, locationString));
        }

        return sb.toString();
    }

    private ImageView getThumbnailViewForCamera(int cameraType, View dialogView) {
        switch (cameraType) {
            case SERVICE_TYPE_FRONTVIEW:
                return dialogView.findViewById(R.id.front_thumbnail);
            case SERVICE_TYPE_LEFTVIEW:
                return dialogView.findViewById(R.id.left_thumbnail);
            case SERVICE_TYPE_RIGHTVIEW:
                return dialogView.findViewById(R.id.right_thumbnail);
            case SERVICE_TYPE_REARVIEW:
                return dialogView.findViewById(R.id.rear_thumbnail);
            default:
                return null;
        }
    }
}
