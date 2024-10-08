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
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.location.Location;
import android.net.Uri;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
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
import com.android.car.dashcam.recording.playlist.PlaylistMetaData;
import com.android.car.dashcam.recording.playlist.SegmentMetaData;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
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
        mRecordingsRecyclerView.setLayoutManager(new GridLayoutManager(container.getContext(), 3));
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
                mDashcamViewModel.getRecordingPlayList(),
                recording -> showMultiCameraModal(recording));
        mRecordingsRecyclerView.setAdapter(adapter);

        mDashcamViewModel.getRecordings().observe(((AppCompatActivity) mContainer.getContext()),
                recordings -> {
                    adapter.updateRecordings(recordings);
                    Log.i(TAG, "Recordings updated in RecordingsController");
                });
    }

    @Override
    public void cleanup() {
        //Nothing to clean up.
    }

    private void showMultiCameraModal(Recording recording) {
        AlertDialog.Builder builder = new AlertDialog.Builder(mContainer.getContext());
        String title = buildTitle(recording, false);
        builder.setTitle(title); //We can set custom view so we can use geocoder for address.

        View dialogView = LayoutInflater.from(mContainer.getContext()).inflate(
                R.layout.multi_camera_modal, null);

        ImageView frontThumbnail = dialogView.findViewById(R.id.front_thumbnail);
        ImageView leftThumbnail = dialogView.findViewById(R.id.left_thumbnail);
        ImageView rightThumbnail = dialogView.findViewById(R.id.right_thumbnail);
        ImageView rearThumbnail = dialogView.findViewById(R.id.rear_thumbnail);

        mDashcamViewModel.fetchRecordings();

        List<Recording> recordings = Objects.requireNonNull(
                        mDashcamViewModel.getRecordings().getValue()).stream()
                .filter(rec -> rec.getGroupId() == recording.getGroupId())
                .collect(Collectors.toList());

        Button shareButton = dialogView.findViewById(R.id.button_share);
        shareButton.setOnClickListener(view -> {
            Log.w(TAG, "Share recording pressed");
            mDashcamViewModel.generateSharableRecordings(recordings,
                    recordingsData -> {
                        if (recordingsData != null && !recordingsData.isEmpty()) {
                            shareRecording(recordingsData);
                        } else {
                            Log.w(TAG, "Attempting to share a null recording");
                        }
                    });
        });

        frontThumbnail.setOnClickListener(
                v -> handleThumbnailClick(SERVICE_TYPE_FRONTVIEW, recordings));
        leftThumbnail.setOnClickListener(
                v -> handleThumbnailClick(SERVICE_TYPE_LEFTVIEW, recordings));
        rightThumbnail.setOnClickListener(
                v -> handleThumbnailClick(SERVICE_TYPE_RIGHTVIEW, recordings));
        rearThumbnail.setOnClickListener(
                v -> handleThumbnailClick(SERVICE_TYPE_REARVIEW, recordings));

        for (Recording rmd : recordings) {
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

    private String buildTitle(Recording recording, boolean showCamera) {
        LocalDateTime localDateTime = PlaylistUtils.extractTimestamp(
                recording.getRecordingTriggerTimeStamp());
        String time = localDateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        PlaylistMetaData playlistMetadata = mDashcamViewModel.getRecordingPlayList().get(
                recording);
        String formattedTriggers = playlistMetadata.getSegments().stream().map(
                SegmentMetaData::getTriggerName).distinct().collect(Collectors.joining(", "));
        Location location = recording.getLocation();
        String locationString;
        if (location != null) {
            locationString = String.format(Locale.getDefault(), "%f:%f", location.getLatitude(),
                    location.getLongitude());
        } else {
            locationString = "Unknown Location";
        }
        if (showCamera) {
            String camera = mDashcamViewModel.getCamera(recording.getSensorId()).getName();
            return String.format("%s %s %s %s", camera, formattedTriggers, time, locationString);
        } else {
            return String.format("%s %s %s", formattedTriggers, time, locationString);
        }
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

    private void handleThumbnailClick(int cameraType, List<Recording> recordings) {
        for (Recording recording : recordings) {
            if (recording.getSensorId() == cameraType) {
                onSelectVideoPlaylist(recording, buildTitle(recording, true));
                return;
            }
        }
        Toast.makeText(mContent.getContext(), "Recording not available", Toast.LENGTH_SHORT).show();
    }

    /** Plays playlist */
    public void onSelectVideoPlaylist(Recording playlist, String title) {
        Log.v(TAG, "Playing: " + playlist);
        mRecordingPlayer = new RecordingPlayer(mContainer.getContext(), title,
                playlist.getM3u8File());
        mRecordingPlayer.setOnDismissListener(dialog -> Log.d(TAG, "Video dismissed"));
        mRecordingPlayer.play();
    }

    private void shareRecording(List<ICarDashcamManager.SharableRecording> sharableRecordings) {
        List<String> videoFilePaths = new ArrayList<>();
        ArrayList<String> metaDataJson = new ArrayList<>();

        sharableRecordings.forEach(recordingData -> {
            videoFilePaths.add(recordingData.videoFilePath);
            metaDataJson.add(recordingData.metadataJson);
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

        shareIntent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, videoUris);
        shareIntent.putStringArrayListExtra(Intent.EXTRA_TEXT, metaDataJson);
        Intent chooserIntent = Intent.createChooser(shareIntent, "Share Dashcam Recording");
        startActivityForResult(mActivity, chooserIntent, SHARE_REQUEST_CODE, null);
    }
}
