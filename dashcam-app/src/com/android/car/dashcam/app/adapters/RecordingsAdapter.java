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

package com.android.car.dashcam.app.adapters;

import static com.android.car.dashcam.app.controllers.RecordingsController.SELECT;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.controllers.RecordingsController;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.playlist.PlaylistMetaData;
import com.android.car.dashcam.recording.playlist.SegmentMetaData;
import com.android.car.dashcam.sink.data.TriggerDesc;

import java.io.FileInputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class RecordingsAdapter extends RecyclerView.Adapter<RecordingsAdapter.RecordingViewHolder> {

    private static final String TAG = RecordingsAdapter.class.getSimpleName();
    private final List<TriggerDesc> mTriggers;
    /** All the recordings  */
    private List<Recording> mRecordingsUnfiltered;
    /** One recording per groupId, filtered in updateRecordings */
    private List<Recording> mRecordingsFiltered;
    private final Set<Recording> mSelectedRecordings = new HashSet<>();
    private final Map<Recording, PlaylistMetaData> mRecordingMetadataMap;
    private final Consumer<Recording> mOnRecordingSelected;
    private @RecordingsController.Mode int mMode = RecordingsController.BROWSE;
    private RecyclerView mRecyclerView;


    // Constructor
    public RecordingsAdapter(List<Recording> recordings,
            @NonNull Map<Recording, PlaylistMetaData> recordingMetadataMap,
            List<TriggerDesc> triggers,
            Consumer<Recording> onRecordingSelected) {
        updateRecordings(recordings);
        this.mRecordingMetadataMap = recordingMetadataMap;
        this.mTriggers = triggers;
        this.mOnRecordingSelected = onRecordingSelected;
    }


    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        mRecyclerView = recyclerView;
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        mRecyclerView = null;
    }

    @NonNull
    @Override
    public RecordingViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View itemView = LayoutInflater.from(parent.getContext()).inflate(
                R.layout.item_recording_list, parent, false);
        return new RecordingViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull RecordingViewHolder holder, int position) {
        synchronized (this) {
            Recording recording = mRecordingsFiltered.get(position);

            if (recording == null) {
                return;
            }

            List<String> formattedTriggers = getUniqueTriggerDescriptions(recording);
            List<String> sortedTriggers = formattedTriggers
                    .stream()
                    .sorted()
                    .collect(Collectors.toList());
            String triggers = String.join(", ", sortedTriggers);

            holder.mTitleTextView.setText(
                    buildTitleWithoutCount(mRecyclerView.getContext(), triggers));

            setDateTimeAndDuration(holder, recording);

            // Set the thumbnail
            if (recording.getThumbnailUri() != null) {
                try (FileInputStream fis = new FileInputStream(recording.getThumbnailUri())) {
                    Bitmap bitmap = BitmapFactory.decodeStream(fis);
                    holder.mThumbnailImageView.setImageBitmap(bitmap);
                } catch (IOException e) {
                    Log.i(TAG, "Error loading thumbnail");
                    holder.mThumbnailImageView.setImageResource(R.drawable.ic_video_camera_strike);
                }
            } else {
                holder.mThumbnailImageView.setImageResource(R.drawable.ic_video_camera_strike);
            }

            // Set checkbox visibility based on selection mode
            holder.mCheckbox.setVisibility(mMode == SELECT ? View.VISIBLE : View.GONE);
            holder.mCheckbox.setOnCheckedChangeListener((buttonView, isChecked) ->
                    toggleSelection(recording, isChecked));
            holder.mCheckbox.setChecked(mSelectedRecordings.contains(recording));

            // Handle item click
            holder.itemView.setOnClickListener(view -> {
                if (mMode == SELECT) {
                    toggleSelection(recording, !mSelectedRecordings.contains(recording));
                    holder.mCheckbox.setChecked(mSelectedRecordings.contains(recording));
                } else {
                    if (mOnRecordingSelected != null) {
                        mOnRecordingSelected.accept(recording);
                    }
                }
            });
        }
    }

    private List<String> getUniqueTriggerDescriptions(Recording recording) {
        if (recording == null) {
            Log.w(TAG, "Recording is null, no triggers to display");
            return new ArrayList<>();
        }

        List<Recording> groupRecordings = mRecordingsUnfiltered.stream()
                .filter(r -> r.getGroupId() == recording.getGroupId())
                .toList();

        if (groupRecordings.isEmpty()) {
            Log.w(TAG, "No recordings found for group ID: " + recording.getGroupId());
            return new ArrayList<>();
        }

        if (mTriggers == null) {
            Log.w(TAG, "No triggers for recording: " + recording);
            return new ArrayList<>();
        }

        return groupRecordings.stream()
                .filter(Objects::nonNull)
                .filter(mRecordingMetadataMap::containsKey) // Check if recording exists in the map
                .map(mRecordingMetadataMap::get)
                .filter(Objects::nonNull)
                .map(PlaylistMetaData::getPlaylistMetaDataElements)
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .filter(Objects::nonNull)
                .map(element -> {
                    String eventName = element.getEventName();
                    if (eventName == null) {
                        return "";
                    }
                    return mTriggers.stream()
                            .filter(trigger -> trigger != null
                                    && eventName.equals(trigger.getTriggerName()))
                            .map(TriggerDesc::getDescription)
                            .filter(Objects::nonNull)
                            .findFirst()
                            .orElse(eventName);
                })
                .distinct()
                .collect(Collectors.toList());
    }

    private String buildTitleWithoutCount(Context context, String triggers) {
        return context.getString(R.string.recording_item_title_format, triggers);
    }

    private void setDateTimeAndDuration(RecordingViewHolder holder, Recording recording) {

        // Find the earliest recording in the group using stream and orElse for fallback
        Recording earliestRecording = getGroupedRecordings(recording).stream()
                .min(Comparator.comparing(Recording::getStartTimestampMs))
                .orElse(recording);

        // Find the latest recording in the group using stream and orElse for fallback
        Recording latestRecording = getGroupedRecordings(recording).stream()
                .max(Comparator.comparing(Recording::getEndTimestampMs))
                .orElse(recording);

        // Get start timestamp from the first segment of the earliest recording
        long startTimestamp = Optional.ofNullable(mRecordingMetadataMap.get(earliestRecording))
                .map(PlaylistMetaData::getSegments)
                .filter(segments -> !segments.isEmpty())
                .map(segments -> segments.get(0).getSegmentTimestamp())
                // Fallback to earliest recording's start time
                .orElse(earliestRecording.getStartTimestampMs());

        // Get end timestamp from the last segment of the latest recording, adding its duration
        long endTimestamp = Optional.ofNullable(mRecordingMetadataMap.get(latestRecording))
                .map(PlaylistMetaData::getSegments)
                .filter(segments -> !segments.isEmpty())
                .map(segments -> {
                    SegmentMetaData lastSegment = segments.get(segments.size() - 1);
                    return lastSegment.getSegmentTimestamp() + lastSegment.getDurationMs();
                })
                // Fallback to latest recording's end time
                .orElse(latestRecording.getEndTimestampMs());

        // Date and Time Formatting
        LocalDateTime startDateTime = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(startTimestamp),
                ZoneId.systemDefault());

        // e.g., October 23
        String date = startDateTime.format(DateTimeFormatter.ofPattern("MMMM d"));
        // e.g., 9:46 AM
        String startTime = startDateTime.format(DateTimeFormatter.ofPattern("h:mm a"));

        // Duration Calculation
        long totalDurationMs = endTimestamp - startTimestamp;
        String duration = formatDuration(totalDurationMs); // e.g., "04:13"

        // Set values to TextViews
        holder.mDateTimeTextView.setText(
                holder.itemView.getContext().getString(R.string.recording_item_date_time_format,
                        date, startTime));
        holder.mDurationTextView.setText(
                holder.itemView.getContext().getString(R.string.recording_item_duration_format,
                        duration));
    }
    private String formatDuration(long timeMs) {
        long totalSeconds = timeMs / 1000;
        long seconds = totalSeconds % 60;
        long minutes = (totalSeconds / 60) % 60;

        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds);
    }

    @Override
    public int getItemCount() {
        return mRecordingsFiltered == null ? 0 : mRecordingsFiltered.size();
    }

    /** Update recordings in the adapter, shows unique groupIds */
    public void updateRecordings(List<Recording> newRecordings) {
        synchronized (this) {
            if (newRecordings == null || mRecyclerView == null) return;

            Set<Long> seenGroupIds = new HashSet<>();

            this.mRecordingsUnfiltered = newRecordings;
            this.mRecordingsFiltered = newRecordings.stream()
                    .filter(recording -> seenGroupIds.add(recording.getGroupId()))
                    .sorted(Comparator.comparing(Recording::getStartTimestampMs).reversed())
                    .collect(Collectors.toList());
        }

        if (mRecyclerView != null) {
            mRecyclerView.post(this::notifyDataSetChanged);
        }
    }

    /** Sets mode */
    public void setSelectionMode(@RecordingsController.Mode int mode) {
        mMode = mode;
        if (mRecyclerView != null) {
            mRecyclerView.post(this::notifyDataSetChanged);
        }
    }

    private void toggleSelection(Recording recording, boolean isChecked) {
        if (isChecked) {
            mSelectedRecordings.add(recording);
        } else {
            mSelectedRecordings.remove(recording);
        }
        if (mRecyclerView != null) {
            mRecyclerView.post(this::notifyDataSetChanged);
        }
    }

    /** Returns the currently selected recordings */
    public List<Recording> getSelectedRecordings() {
        return new ArrayList<>(mSelectedRecordings);
    }

    /** Clears the adapter */
    public void clearSelections() {
        mSelectedRecordings.clear();
        if (mRecyclerView != null) {
            mRecyclerView.post(this::notifyDataSetChanged);
        }
    }

    /** Selects all list items */
    public void selectAll() {
        mSelectedRecordings.addAll(mRecordingsFiltered);
        if (mRecyclerView != null) {
            mRecyclerView.post(this::notifyDataSetChanged);
        }
    }

    private List<Recording> getGroupedRecordings(Recording recording) {
        return mRecordingsUnfiltered.stream()
                .filter(r -> r.getGroupId() == recording.getGroupId())
                .toList();
    }

    public static class RecordingViewHolder extends RecyclerView.ViewHolder {
        ImageView mThumbnailImageView;
        TextView mTitleTextView;
        TextView mDateTimeTextView;
        TextView mDurationTextView;
        CheckBox mCheckbox;

        RecordingViewHolder(View itemView) {
            super(itemView);
            mThumbnailImageView = itemView.findViewById(R.id.recording_thumbnail);
            mTitleTextView = itemView.findViewById(R.id.recording_title);
            mDateTimeTextView = itemView.findViewById(R.id.recording_date_time);
            mDurationTextView = itemView.findViewById(R.id.recording_duration);
            mCheckbox = itemView.findViewById(R.id.recording_checkbox);
        }
    }
}
