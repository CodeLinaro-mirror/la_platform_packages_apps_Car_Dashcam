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
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.READY;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;
import androidx.core.content.res.ResourcesCompat;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.RecyclerView;

import com.android.car.dashcam.IDashcamManager;
import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.adapters.RecordingsAdapter;
import com.android.car.dashcam.app.controllers.CameraPickerController.CameraState;
import com.android.car.dashcam.app.player.PlaybackState;
import com.android.car.dashcam.app.player.RecordingPlayer;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingDeleteResultListener;
import com.android.car.dashcam.recording.playlist.PlaylistMetaData;
import com.android.car.dashcam.recording.playlist.PlaylistMetaDataElement;
import com.android.car.dashcam.recording.playlist.SegmentMetaData;
import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.source.frame.CameraDescription;

import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/** Controller for Recordings UI */
public class RecordingsController extends Controller implements PlaybackControl {

    private static final String TAG = RecordingsController.class.getSimpleName();
    public static final int BROWSE = 0;
    public static final int SELECT = 1;
    public static final int PLAYBACK = 2;
    @IntDef(value = {BROWSE, SELECT, PLAYBACK})
    public @interface Mode {}
    private @Mode int  mMode = BROWSE;
    private final Activity mActivity;
    private RecordingsAdapter mAdapter;
    private final RecyclerView mRecordingsRecyclerView;
    private final HeaderController mHeaderController;
    private final NavController mNavController;
    RecordingPlayer mRecordingPlayer = null;
    private Recording mCurrentPlayingRecording;
    private final CameraPickerController mCameraPickerController;
    private final FooterController mFooterController;
    private final SmallPreviewController mSmallPreviewController;
    private final MaterialButton mSelectButton;
    private final MaterialButton mSelectAllButton;
    private final MaterialButton mDeleteButton;
    private final MaterialButton mExportButton;
    private TextView mPlaybackTitle;
    private final TextView mPlaybackCameraTitle;
    private final ViewGroup mMainSurfaceViewContainer;
    private TextureView mTextureView;
    private Surface mSurface;
    private final ViewGroup mBrowseButtonContainer;
    private final boolean mShouldShowCameraPicker;

    public RecordingsController(Activity activity, ViewGroup container,
            CameraPickerController cameraPickerController,
            HeaderController headerController,
            NavController navController,
            SmallPreviewController smallPreviewController,
            FooterController footerController,
            DashcamViewModel dashcamViewModel,
            LifecycleOwner lifecycleOwner) {
        super(container,
                LayoutInflater.from(container.getContext()).inflate(R.layout.content_recordings,
                        container, false), dashcamViewModel, lifecycleOwner);
        this.mActivity = activity;
        this.mHeaderController = headerController;
        this.mNavController = navController;
        this.mSmallPreviewController = smallPreviewController;
        this.mCameraPickerController = cameraPickerController;
        this.mFooterController = footerController;

        mShouldShowCameraPicker = mContainer.getContext().getResources()
                .getBoolean(R.bool.show_picker_recordings);

        mCameraPickerController.setCameraSelectionListener(this::handleCameraClicked);
        mRecordingsRecyclerView = container.findViewById(R.id.recordings_rv);
        mMainSurfaceViewContainer = container.findViewById(R.id.main_playback_container);
        mPlaybackCameraTitle = mContent.findViewById(R.id.playback_camera_title);
        mBrowseButtonContainer = mContent.findViewById(R.id.recording_browse_button_container);
        mCameraPickerController.setVisibility(View.GONE);
        mFooterController.setVisibility(View.GONE);
        mSmallPreviewController.setVisibility(View.GONE);

        mSelectButton = mContent.findViewById(R.id.button_select);
        mSelectAllButton = mContent.findViewById(R.id.button_select_all);
        mDeleteButton = mContent.findViewById(R.id.button_delete);

        mExportButton = mContent.findViewById(R.id.button_export);
        mExportButton.setOnClickListener(v -> handleExportClick());

        mSelectButton.setOnClickListener(v -> {
            if (mMode != SELECT) {
                updateMode(SELECT);
            } else {
                updateMode(BROWSE);
            }
        });

        mSelectAllButton.setOnClickListener(v -> {
            if (mMode == SELECT) {
                selectAll();
            }
        });

        mDeleteButton.setOnClickListener(v -> handleDeleteClicked());

        mDashcamViewModel.observePlaybackState().observe(mLifecycleOwner,
                this::handlePlaybackStateUpdate);
    }

    @Override
    public void setVisibility(int visibility) {
        mContainer.setVisibility(visibility);

        if (visibility == View.VISIBLE) {
            updateMode(mMode);
            mFooterController.setPlaybackController(this);
            mFooterController.updateMode(FooterController.FooterMode.RECORDING_VIEW);
        } else {
            mCameraPickerController.setVisibility(View.GONE);
            mFooterController.setVisibility(View.GONE);
            mSmallPreviewController.setVisibility(View.GONE);
            if (mRecordingPlayer != null) {
                pausePlayback();
                mFooterController.clearSnackbar();
            }
        }
    }

    @Override
    public void setup() {
        mDashcamViewModel.onRecorderConnected();
        mDashcamViewModel.fetchRecordings();

        mAdapter = new RecordingsAdapter(
                mDashcamViewModel.observeRecordingList().getValue(),
                mDashcamViewModel.getRecordingsMetadata(),
                mDashcamViewModel.getTriggers(), (recording) -> {
                    //Clear last playback state, since we want to start a new recording group.
                    mDashcamViewModel.updateLastPlaybackState(null);
                    onRecordingClicked(recording);
                });

        mRecordingsRecyclerView.setAdapter(mAdapter);

        mDashcamViewModel.observeRecordingList().observe(mLifecycleOwner,
                mAdapter::updateRecordings);
    }

    private void updateMode(@Mode int mode) {
        mMode = mode;

        switch (mode) {
            case BROWSE:
                hidePlayback();
                hideSelect();
                showBrowse();

                mSelectButton.setText(R.string.button_recording_select_button_label);
                mSelectButton.setTextColor(
                        ResourcesCompat.getColor(mContainer.getContext().getResources(),
                                R.color.on_primary, null));
                mSelectButton.setBackgroundColor(
                        ResourcesCompat.getColor(mContainer.getContext().getResources(),
                                R.color.primary_color, null));
                mSelectAllButton.setVisibility(View.INVISIBLE);
                mDeleteButton.setVisibility(View.INVISIBLE);
                mExportButton.setVisibility(View.INVISIBLE);
                mAdapter.clearSelections();
                break;
            case SELECT:
                hidePlayback();
                showBrowse();
                showSelect();

                mSelectButton.setText(R.string.button_recording_cancel_button_label);
                mSelectButton.setTextColor(
                        ResourcesCompat.getColor(mContainer.getContext().getResources(),
                                R.color.on_primary, null));
                mSelectButton.setBackgroundColor(
                        ResourcesCompat.getColor(mContainer.getContext().getResources(),
                                R.color.primary_color, null));
                mSelectAllButton.setVisibility(View.VISIBLE);
                mDeleteButton.setVisibility(View.VISIBLE);
                mExportButton.setVisibility(View.VISIBLE);
                break;
            case PLAYBACK:
                hideBrowse();
                hideSelect();
                showPlayback();
                break;
        }

        mAdapter.setSelectionMode(mode);
    }

    private void setUpBrowseHeader() {
        mHeaderController.setHeaderContent(R.layout.header_browse_mode);
        mHeaderController.setStartHeaderNavIconAndText(
                ResourcesCompat.getDrawable(mContainer.getResources(), R.drawable.ic_back_arrow,
                        null), null);
        mHeaderController.setStartHeaderNavButtonCallback(mNavController::setPreviousNavState);
        mHeaderController.setEndHeaderNavIconAndText(null, null);
    }

    private void setUpPlaybackHeader() {
        mHeaderController.setHeaderContent(R.layout.header_playback_mode);
        mHeaderController.setStartHeaderNavIconAndText(
                ResourcesCompat.getDrawable(mContainer.getResources(), R.drawable.ic_back_arrow,
                        null), null);
        mHeaderController.setStartHeaderNavButtonCallback(this::onBackPressed);
        mHeaderController.setEndHeaderNavIconAndText(null, null);

        View headerView = mHeaderController.getHeaderView();
        mPlaybackTitle = headerView.findViewById(R.id.playback_title);
    }

    private void onBackPressed() {
        if (mRecordingPlayer != null) {
            try {
                mRecordingPlayer.cleanup();
            } catch (IllegalStateException e) {
                Log.w(TAG, e);
            }
        }
        updateMode(BROWSE);
    }

    @Override
    public void cleanup() {
        mCameraPickerController.cleanup();

        release();
    }

    private void release() {
        if (mSurface != null) {
            mSurface.release();
        }

        mSmallPreviewController.cleanup();

        if (mRecordingPlayer != null) {
            mRecordingPlayer.observePlaybackState().removeObservers(mLifecycleOwner);
            mRecordingPlayer.cleanup();
            mRecordingPlayer = null;
        }

        mMainSurfaceViewContainer.removeAllViews();
    }

    private void handleExportClick() {
        List<Recording> selected = mAdapter.getSelectedRecordings();

        if (selected.isEmpty()) {
            Toast.makeText(mContainer.getContext(), R.string.toast_no_recordings_selected,
                    Toast.LENGTH_SHORT).show();
            return;
        }

        View dialogView =
                LayoutInflater.from(mContainer.getContext())
                        .inflate(R.layout.dialog_layout, null);

        TextView titleTextView = dialogView.findViewById(R.id.dialog_title);
        TextView messageTextView = dialogView.findViewById(R.id.dialog_message);
        MaterialButton positiveButton = dialogView.findViewById(R.id.button_positive);
        MaterialButton negativeButton = dialogView.findViewById(R.id.button_negative);

        titleTextView.setText(R.string.dialog_share_recordings_title);
        messageTextView.setText(mContainer.getContext().getString(
                R.string.dialog_share_recordings_confirmation));

        AlertDialog.Builder builder = new AlertDialog.Builder(mContainer.getContext(), 0);
        builder.setView(dialogView);

        AlertDialog dialog = builder.create();

        positiveButton.setOnClickListener(view -> {

            Set<Recording> groupRecordings = new HashSet<>();

            for (Recording recording : selected) {
                groupRecordings.addAll(getGroupRecordings(recording));
            }

            mDashcamViewModel.generateSharableRecordings(new ArrayList<>(groupRecordings),
                    sharableRecordings -> {
                        if (sharableRecordings != null && !sharableRecordings.isEmpty()) {
                            shareRecording(sharableRecordings);
                        } else {
                            Log.w(TAG, "Attempting to share a null recording");
                        }
                    });

            updateMode(BROWSE);

            dialog.dismiss();
        });

        negativeButton.setOnClickListener(view -> dialog.dismiss());

        dialog.show();
    }

    private void handleDeleteClicked() {
        List<Recording> selected = mAdapter.getSelectedRecordings();

        if (selected.isEmpty()) {
            Toast.makeText(mContainer.getContext(), R.string.toast_no_recordings_selected,
                    Toast.LENGTH_SHORT).show();
            return;
        }

        View dialogView =
                LayoutInflater.from(mContainer.getContext())
                        .inflate(R.layout.dialog_layout, null);

        TextView titleTextView = dialogView.findViewById(R.id.dialog_title);
        TextView messageTextView = dialogView.findViewById(R.id.dialog_message);
        MaterialButton positiveButton = dialogView.findViewById(R.id.button_positive);
        MaterialButton negativeButton = dialogView.findViewById(R.id.button_negative);

        titleTextView.setText(R.string.dialog_delete_recordings_title);
        messageTextView.setText(mContainer.getContext().getString(
                R.string.dialog_delete_recordings_confirmation, selected.size()));

        AlertDialog.Builder builder = new AlertDialog.Builder(mContainer.getContext(), 0);
        builder.setView(dialogView);

        AlertDialog dialog = builder.create();

        positiveButton.setOnClickListener(view -> {
            for (Recording recording : selected) {
                List<Recording> grouped = getGroupRecordings(recording);
                for (Recording grouper : grouped) {
                    mDashcamViewModel.deleteRecording(grouper,
                            new RecordingDeleteResultListener() {
                                @Override
                                public void onDeleteResult(boolean success) {
                                    mActivity.runOnUiThread(() ->
                                            Toast.makeText(mContainer.getContext(),
                                                    R.string.toast_recordings_deleted,
                                                    Toast.LENGTH_SHORT).show());
                                }
                            });
                }
            }
            mDashcamViewModel.fetchRecordings();
            updateMode(BROWSE);
            dialog.dismiss();
        });

        negativeButton.setOnClickListener(view -> dialog.dismiss());

        dialog.show();
    }

    private void selectAll() {
        mAdapter.selectAll();
    }

    private void hideBrowse() {
        mBrowseButtonContainer.setVisibility(View.GONE);
        mRecordingsRecyclerView.setVisibility(View.GONE);
        resetFooter();
    }

    private void showBrowse() {
        setUpBrowseHeader();
        mBrowseButtonContainer.setVisibility(View.VISIBLE);
        mRecordingsRecyclerView.setVisibility(View.VISIBLE);
    }

    private void hideSelect() {
        mSelectAllButton.setVisibility(View.VISIBLE);
    }

    private void showSelect() {
        mSelectAllButton.setVisibility(View.GONE);
    }

    private void hidePlayback() {
        mMainSurfaceViewContainer.setVisibility(View.GONE);
        if (mShouldShowCameraPicker) mCameraPickerController.setVisibility(View.GONE);
        mFooterController.setVisibility(View.GONE);
        mSmallPreviewController.setVisibility(View.GONE);
        mPlaybackCameraTitle.setVisibility(View.GONE);
        resetFooter();
    }

    private void showPlayback() {
        setUpPlaybackHeader();
        mMainSurfaceViewContainer.setVisibility(View.VISIBLE);
        if (mShouldShowCameraPicker) mCameraPickerController.setVisibility(View.VISIBLE);
        mFooterController.setVisibility(View.VISIBLE);
        mSmallPreviewController.setVisibility(View.VISIBLE);
        mPlaybackCameraTitle.setVisibility(View.VISIBLE);
    }

    private void onRecordingClicked(Recording recording) {
        //Clean up any previous states
        release();

        mCurrentPlayingRecording = recording;
        mDashcamViewModel.setPlayingRecording(mCurrentPlayingRecording);

        updateMode(PLAYBACK);
        setupSmallPlaybackViews(recording);
        setupCameraPicker(recording);
        resetFooter();
        List<Recording> groupRecordings = getGroupRecordings(recording);
        onSelectRecordingPlayback(groupRecordings, recording.getSensorId());
    }

    private void setupCameraPicker(Recording recording) {
        mDashcamViewModel.fetchRecordings();
        List<Recording> groupRecordings = getGroupRecordings(recording);

        mCameraPickerController.cleanup();

        for (Recording rmd : groupRecordings) {
            CameraDescription camera = mDashcamViewModel.getCamera(rmd.getSensorId());
            mCameraPickerController.addCamera(camera);
        }

        CameraDescription camera = mDashcamViewModel.getCamera(recording.getSensorId());
        mCameraPickerController.addCamera(camera);
        mCameraPickerController.updateCameraState(camera, CameraState.SELECTED);
    }

    private void setupSmallPlaybackViews(Recording playingRecording) {
        mSmallPreviewController.cleanup();
        mSmallPreviewController.setVisibility(View.VISIBLE);

        List<Recording> groupRecordings = getGroupRecordings(playingRecording)
                .stream()
                .sorted((rec1, rec2) -> mDashcamViewModel.getCamera(rec1.getSensorId()).getName()
                        .compareTo(mDashcamViewModel.getCamera(rec2.getSensorId()).getName()))
                .toList();
        Map<CameraDescription, Recording> addedCameras = new HashMap<>();

        mSmallPreviewController.setClickListener(
                cameraDescription -> onRecordingClicked(addedCameras.get(cameraDescription)));

        boolean shouldShowThumbnails = mContainer.getContext().getResources().getBoolean(
                R.bool.show_recording_thumbnails);

        for (Recording rec : groupRecordings) {
            CameraDescription camera = null;
            if (mDashcamViewModel.getCamera(rec.getSensorId()) != null) {
                camera = mDashcamViewModel.getCamera(rec.getSensorId());
            }
            if (addedCameras.containsKey(camera)) continue;
            addedCameras.put(camera, rec);
            if (shouldShowThumbnails) {
                mSmallPreviewController.addRecordingThumbnail(camera, rec, playingRecording);
            } else {
                mSmallPreviewController.addIcon(camera, rec, playingRecording, true);
            }
        }

        // Check to make sure we have populated all cameras, and add no video state thumbnails.
        mDashcamViewModel.getCameras().stream()
                .filter(cameraDescription -> !addedCameras.containsKey(cameraDescription))
                .forEach(camera -> {
                    if (shouldShowThumbnails) {
                        mSmallPreviewController.addRecordingThumbnail(camera, null,
                                playingRecording);
                    } else {
                        mSmallPreviewController.addIcon(camera, null, playingRecording, true);
                    }
                });

        // If we don't have any recordings somehow, so should a single icon.
        if (mSmallPreviewController.getChildCount() == 0) {
            mSmallPreviewController.addRecordingThumbnail(null, null, playingRecording);
        }
    }

    private void resetFooter() {
        mFooterController.reset();
    }

    /**
     * Generates the trigger tick marks using the playlist meta data, needs total time, since it
     *  does it before total is calculated in the footer or player.
     */
    private void generateTicks(long cameraId, List<Recording> recordings) {
        List<Long> timestamps = new ArrayList<>();
        List<String> triggerNames = new ArrayList<>();
        List<TriggerDesc> triggers = mDashcamViewModel.getTriggers();
        Set<PlaylistMetaDataElement> tickElements = new HashSet<>();
        AtomicLong startTime = new AtomicLong(Long.MAX_VALUE);

        recordings.stream()
                .filter(recording -> recording.getSensorId() == cameraId)
                .forEach((recording -> {
                    PlaylistMetaData metadata = mDashcamViewModel.getRecordingsMetadata(recording);
                    if (metadata != null && !metadata.getSegments().isEmpty()) {
                        startTime.set(Math.min(metadata.getSegments().stream()
                                .mapToLong(SegmentMetaData::getSegmentTimestamp)
                                .min()
                                .orElse(startTime.get()), startTime.get()));
                        tickElements.addAll(metadata.getPlaylistMetaDataElements());
                    }
                }));

        if (startTime.get() <= 0) {
            Log.w(TAG, "Could not generate ticks, invalid start time");
            return;
        }

        // With start time, we can get relative tick marks by subtracting start time from tick time
        for (PlaylistMetaDataElement element: tickElements) {
            timestamps.add(element.getEventTimestampMs() - startTime.get());

            // Meta data uses the trigger name/Id not the description so map to description
            String name = triggers.stream()
                    .filter(trigger -> trigger.getTriggerName().equals(
                            element.getEventName()))
                    .map(TriggerDesc::getDescription)
                    .findFirst()
                    .orElse(element.getEventName());

            triggerNames.add(name);
        }

        if (mFooterController != null) {
            mFooterController.setTriggerTicks(timestamps, triggerNames);
        }
    }

    /** Plays playlist, pass in all recordings with the same groupId */
    public void onSelectRecordingPlayback(List<Recording> groupedRecordings, long sensorId) {
        // Filter recordings for the selected camera
        List<Recording> recordingsForGroupAndCamera = groupedRecordings.stream()
                .filter(r -> r.getSensorId() == sensorId)
                .toList();

        // Gather and sort segments (using the ViewModel's playlist data)
        List<SegmentMetaData> allSegments = recordingsForGroupAndCamera.stream()
                .flatMap(recording -> mDashcamViewModel.getRecordingsMetadata()
                        .getOrDefault(recording, new PlaylistMetaData())
                        .getSegments()
                        .stream())
                .distinct()
                .sorted(Comparator.comparing(SegmentMetaData::getSegmentTimestamp))
                .collect(Collectors.toList());

        CameraDescription cameraDescription = mDashcamViewModel.getCamera(sensorId);

        mCameraPickerController.updateCameraState(cameraDescription, CameraState.SELECTED);

        String title = buildPlaybackTitle(mContainer.getContext(), groupedRecordings);
        mPlaybackTitle.setText(title);
        mPlaybackCameraTitle.setText(cameraDescription.getName());

        mTextureView = (TextureView) LayoutInflater.from(mContent.getContext())
                .inflate(R.layout.item_texture, mMainSurfaceViewContainer, false);
        mMainSurfaceViewContainer.addView(mTextureView);

        mTextureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(@NonNull SurfaceTexture surface, int width,
                    int height) {
                mSurface = new Surface(surface);
                mRecordingPlayer =
                        new RecordingPlayer(mContainer.getContext(), mSurface, allSegments);
                mRecordingPlayer.initializeAsync().observe(mLifecycleOwner,
                        mDashcamViewModel::updatePlaybackState);
                //We wait for the ready signal in handlePlaybackStateUpdate
            }

            @Override
            public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture surface, int width,
                    int height) {

            }

            @Override
            public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surface) {
                release();
                return false;
            }

            @Override
            public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surface) {

            }
        });
    }

    private void handleCameraClicked(CameraDescription cameraDescription, String positionName) {
        List<Recording> groupRecordings = getGroupRecordings(mCurrentPlayingRecording);

        if (groupRecordings == null || groupRecordings.isEmpty()) {
            Toast.makeText(mContent.getContext(), "No recordings for:" + positionName,
                    Toast.LENGTH_SHORT).show();
            return;
        }

        // Grab any recording with camera. onRecordingClicked will use it to grab all segments.
        Recording recording = groupRecordings.stream()
                .filter(it -> it.getSensorId() == cameraDescription.getSensorId())
                .findAny()
                .orElse(null);

        if (recording != null) {
            onRecordingClicked(recording);
        } else {
            Toast.makeText(mContent.getContext(), "No camera for " + positionName,
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void handlePlaybackStateUpdate(PlaybackState playbackState) {
        // It is ready to play, so let's play
        if (playbackState.getPlaybackMode() == READY && mRecordingPlayer != null) {
            play(playbackState);
        }
    }

    private void play(PlaybackState playbackState) {
        try {
            generateTicks(mCurrentPlayingRecording.getSensorId(),
                    getGroupRecordings(mCurrentPlayingRecording));

            // Grab last playback state so we can continue from last timestamp
            PlaybackState lastPlaybackState = mDashcamViewModel.getLastPlayingPlaybackState();

            if (lastPlaybackState == null) {
                // No last timestamp means we aren't continuing we are starting new.
                mRecordingPlayer.play();
            } else {
                long lastRelativeTimestampMs = lastPlaybackState.getCurrentTime();
                long startTimestampMs = lastPlaybackState.getStartTimeStamp();
                long lastAbsTimestamp = startTimestampMs + lastRelativeTimestampMs;

                long currStartTime = playbackState.getStartTimeStamp();
                // If the timestamp is before the start time, we start at 0
                if (lastAbsTimestamp < currStartTime) {
                    mRecordingPlayer.play();
                } else {
                    // The timestamp of last playback - the start time of this recording will
                    // be the relative timestamp of the recording.
                    long currRelativeTimeStamp = lastAbsTimestamp - currStartTime;
                    mRecordingPlayer.play(currRelativeTimeStamp);
                }
            }
        } catch (IllegalStateException e) {
            Log.w(TAG, e);
        }
    }

    /**
     * Builds the title string for the playback screen.
     *
     * @param context The context
     * @param groupedRecordings The list of recordings in the group
     * @return The formatted title string
     */
    private String buildPlaybackTitle(Context context, List<Recording> groupedRecordings) {
        if (groupedRecordings == null || groupedRecordings.isEmpty()) {
            return context.getString(R.string.playback_title_unknown); // Or some default title
        }

        // Find the earliest recording in the group
        Recording earliestRecording = groupedRecordings.stream()
                .min(Comparator.comparing(Recording::getStartTimestampMs))
                .orElse(null);

        LocalDateTime localDateTime = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(earliestRecording.getStartTimestampMs()),
                ZoneId.systemDefault());

        // e.g., 23 Oct 24
        String date = localDateTime.format(DateTimeFormatter.ofPattern("MMMM d yyyy"));

        String firstTrigger = groupedRecordings.stream()
                .filter((r) -> mDashcamViewModel.getRecordingsMetadata().containsKey(r))
                .flatMap(r -> mDashcamViewModel.getRecordingsMetadata().get(r)
                        .getPlaylistMetaDataElements().stream()
                        .map(element -> mDashcamViewModel.getTriggers()
                                .stream()
                                .filter(trigger -> trigger.getTriggerName()
                                        .equals(element.getEventName()))
                                .map(TriggerDesc::getDescription)
                                .findFirst()
                                .orElse(element.getEventName())))
                .distinct().findFirst()
                .orElse(context.getString(R.string.playback_unknown_trigger));

        String time = localDateTime.format(DateTimeFormatter.ofPattern("h:mm a"));

        return context.getString(R.string.playback_title, date, firstTrigger, time);
    }

    @Override
    public void pausePlayback() {
        if (mRecordingPlayer != null) {
            try {
                mRecordingPlayer.pause();
            } catch (IllegalStateException e) {
                Log.w(TAG, e);
            }
        }
    }

    @Override
    public void resumePlayback() {
        if (mRecordingPlayer != null) {
            try {
                mRecordingPlayer.resume();
            } catch (IllegalStateException e) {
                Log.w(TAG, e);
            }
        }
    }

    @Override
    public void seekTo(long seekPositionMs) {
        if (mRecordingPlayer != null) {
            try {
                mRecordingPlayer.seekTo(seekPositionMs);
            } catch (IllegalStateException e) {
                Log.w(TAG, e);
            }
        }
    }

    private void shareRecording(List<IDashcamManager.SharableRecording> sharableRecordings) {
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
        Intent chooserIntent = Intent.createChooser(shareIntent,
                mActivity.getString(R.string.share_dashcam_recording));
        startActivityForResult(mActivity, chooserIntent, SHARE_REQUEST_CODE, null);
    }

    private List<Recording> getGroupRecordings(Recording recording) {
        return mDashcamViewModel.getRecordingList().stream()
                .filter(rec -> rec.getGroupId() == recording.getGroupId())
                .collect(Collectors.toList());
    }
}
