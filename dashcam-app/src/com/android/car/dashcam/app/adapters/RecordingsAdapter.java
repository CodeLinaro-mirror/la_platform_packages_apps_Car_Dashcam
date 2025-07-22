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
import android.net.Uri;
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
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.sink.data.TriggerDesc;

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
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class RecordingsAdapter extends RecyclerView.Adapter<RecordingsAdapter.RecordingViewHolder> {

    private static final String TAG = RecordingsAdapter.class.getSimpleName();
    private final List<TriggerDesc> mTriggers;
    private final DashcamViewModel mDashcamViewModel;
    /** All the recordings */
    private List<Recording> mRecordingsUnfiltered;
    /** One recording per groupId, filtered in updateRecordings */
    private List<Recording> mRecordingsFiltered;
    private final Set<Recording> mSelectedRecordings = new HashSet<>();
    private final Consumer<Recording> mOnRecordingSelected;
    private @RecordingsController.Mode int mMode = RecordingsController.BROWSE;
    private RecyclerView mRecyclerView;


    public RecordingsAdapter(DashcamViewModel dashcamViewModel,
                             List<Recording> recordings,
                             List<TriggerDesc> triggers,
                             Consumer<Recording> onRecordingSelected) {
        mRecordingsUnfiltered = new ArrayList<>();
        mRecordingsFiltered = new ArrayList<>();
        updateRecordings(recordings);
        mDashcamViewModel = dashcamViewModel;
        mTriggers = triggers != null ? new ArrayList<>(triggers) : new ArrayList<>();
        mOnRecordingSelected = onRecordingSelected;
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
            // Check for error states, and show empty item.
            Recording recording = mRecordingsFiltered.get(position);
            if (recording == null
                    || mRecordingsFiltered.isEmpty()
                    || position < 0
                    || position >= mRecordingsFiltered.size()) {
                holder.mTitleTextView.setText("");
                holder.mDateTimeTextView.setText("");
                holder.mDurationTextView.setText("");
                holder.mThumbnailImageView.setImageDrawable(null);
                holder.mCheckbox.setVisibility(View.GONE);
                holder.itemView.setOnClickListener(null);
                return;
            }

            List<String> formattedTriggers = getUniqueTriggerDescriptions(recording);
            List<String> sortedTriggers = formattedTriggers
                    .stream()
                    .sorted()
                    .collect(Collectors.toList());
            String triggersString = String.join(", ", sortedTriggers);
            Context context = (mRecyclerView != null)
                    ? mRecyclerView.getContext()
                    : holder.itemView.getContext();
            holder.mTitleTextView.setText(
                    buildTitleWithoutCount(context, triggersString));

            setDateTimeAndDuration(holder, recording);

            // Set the thumbnail
            if (recording.getThumbnailUri() != null) {
                Bitmap bitmap = mDashcamViewModel.getThumbnailFromUri(
                        Uri.parse(recording.getThumbnailUri()));
                if (bitmap != null) {
                    holder.mThumbnailImageView.setImageBitmap(bitmap);
                } else {
                    holder.mThumbnailImageView.setImageResource(R.drawable.ic_video_camera_strike);
                }
            } else {
                holder.mThumbnailImageView.setImageResource(R.drawable.ic_video_camera_strike);
            }

            // Set checkbox visibility based on selection mode
            holder.mCheckbox.setVisibility(mMode == SELECT ? View.VISIBLE : View.GONE);
            holder.mCheckbox.setOnCheckedChangeListener(
                    (buttonView, isChecked) -> toggleSelection(recording, isChecked));
            holder.mCheckbox.setChecked(mSelectedRecordings.contains(recording));

            // Handle item click
            holder.itemView.setOnClickListener(view -> {
                int currentPosition = holder.getBindingAdapterPosition();
                if (currentPosition == RecyclerView.NO_POSITION) return;

                Recording clickedRecording = mRecordingsFiltered.get(currentPosition);
                if (mMode == SELECT) {
                    toggleSelection(clickedRecording,
                            !mSelectedRecordings.contains(clickedRecording));
                    holder.mCheckbox.setChecked(mSelectedRecordings.contains(clickedRecording));
                } else {
                    if (mOnRecordingSelected != null) {
                        mOnRecordingSelected.accept(clickedRecording);
                    }
                }
            });
        }
    }

    private List<String> getUniqueTriggerDescriptions(Recording recording) {
        if (recording == null) {
            return new ArrayList<>();
        }

        if (mRecordingsUnfiltered == null) {
            return new ArrayList<>();
        }

        List<Recording> groupRecordings = mRecordingsUnfiltered.stream()
                .filter(r -> r != null && r.getGroupId() == recording.getGroupId())
                .collect(Collectors.toList());

        if (groupRecordings.isEmpty()) {
            if (recording.getEventMap() == null || recording.getEventMap().isEmpty()) {
                return new ArrayList<>();
            }
            return recording.getEventMap().values().stream()
                    .filter(Objects::nonNull)
                    .map(element -> mapTriggerNameToDescription(element))
                    .distinct()
                    .collect(Collectors.toList());
        }

        if (mTriggers == null || mTriggers.isEmpty()) {
            // Fallback to using raw trigger names from the event map
            return groupRecordings.stream()
                    .filter(r -> r != null && r.getEventMap() != null)
                    .flatMap(r -> r.getEventMap().values().stream())
                    .filter(Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
        }

        return groupRecordings.stream()
                .filter(r -> r != null && r.getEventMap() != null)
                .flatMap(r -> r.getEventMap().values().stream())
                .filter(Objects::nonNull)
                .map(triggerName -> mapTriggerNameToDescription(triggerName))
                .distinct() // Get unique descriptions
                .collect(Collectors.toList());
    }

    private String mapTriggerNameToDescription(String triggerName) {
        if (mTriggers == null) return triggerName; // Fallback if triggers is null
        return mTriggers.stream()
                .filter(trigger -> trigger != null
                        && Objects.equals(triggerName, trigger.getTriggerName()))
                .map(TriggerDesc::getDescription)
                .filter(Objects::nonNull)
                .findFirst()
                .orElseGet(() -> {
                    return triggerName; // Fallback to the name itself if no description found
                });
    }
    private String buildTitleWithoutCount(Context context, String triggers) {
        return context.getString(R.string.recording_item_title_format, triggers);
    }

    private void setDateTimeAndDuration(@NonNull RecordingViewHolder holder,
            @NonNull Recording representativeRecording) {
        Context context = holder.itemView.getContext();
        List<Recording> groupRecordings = getGroupedRecordings(representativeRecording);

        if (groupRecordings.isEmpty()) {
            holder.mDateTimeTextView.setText("");
            holder.mDurationTextView.setText("");
            return;
        }

        // Determine the overall start time for the group
        Recording earliestRecording = groupRecordings.stream().min(
                Comparator.comparingLong(Recording::getStartTimestampMs)).orElse(
                representativeRecording);

        long startTimestamp = earliestRecording.getStartTimestampMs();
        LocalDateTime startDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(startTimestamp),
                ZoneId.systemDefault());

        String date = startDateTime.format(DateTimeFormatter.ofPattern("MMMM d"));
        String startTime = startDateTime.format(DateTimeFormatter.ofPattern("h:mm a"));
        holder.mDateTimeTextView.setText(
                context.getString(R.string.recording_item_date_time_format, date, startTime));

        // Check if any recording in the group is still active
        boolean isGroupActive = groupRecordings.stream().anyMatch(Recording::isActive);

        if (isGroupActive) {
            holder.mDurationTextView.setText(
                    context.getString(R.string.recording_item_duration_recording));
        } else {
            // If not active, calculate duration based on the latest end time in the group
            Recording latestRecording = groupRecordings.stream().max(
                    Comparator.comparingLong(Recording::getEndTimestampMs)).orElse(
                    representativeRecording); // Fallback

            long endTimestamp = latestRecording.getEndTimestampMs();
            if (endTimestamp <= startTimestamp && endTimestamp != 0) {
                holder.mDurationTextView.setText(formatDuration(0));
            } else if (endTimestamp == 0 && !isGroupActive) { // Ended but endTimestamp not set
                holder.mDurationTextView.setText(
                        context.getString(R.string.recording_item_duration_unknown));
            } else {
                long totalDurationMs = endTimestamp - startTimestamp;
                String duration = formatDuration(totalDurationMs);
                holder.mDurationTextView.setText(
                        context.getString(R.string.recording_item_duration_format, duration));
            }
        }
    }

    private String formatDuration(long timeMs) {
        if (timeMs < 0) timeMs = 0; // Ensure duration is not negative
        long totalSeconds = timeMs / 1000;
        long seconds = totalSeconds % 60;
        long minutes = (totalSeconds / 60) % 60;
        long hours = totalSeconds / 3600;

        if (hours > 0) {
            return String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds);
        } else {
            return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds);
        }
    }

    public int getItemCount() {
        synchronized (this) {
            return mRecordingsFiltered == null ? 0 : mRecordingsFiltered.size();
        }
    }

    /** Update recordings in the adapter, shows unique groupIds */
    public void updateRecordings(List<Recording> newRecordings) {
        synchronized (this) {
            if (newRecordings == null) {
                this.mRecordingsUnfiltered = new ArrayList<>();
                this.mRecordingsFiltered = new ArrayList<>();
            } else {
                this.mRecordingsUnfiltered = new ArrayList<>(newRecordings);
                this.mRecordingsFiltered = new ArrayList<>();

                // Group recordings by groupId
                Map<Long, List<Recording>> groupedRecordings = mRecordingsUnfiltered.stream()
                        .filter(Objects::nonNull) // Ensure no null recordings in the stream
                        .collect(Collectors.groupingBy(Recording::getGroupId));

                for (List<Recording> recordingsInGroup : groupedRecordings.values()) {
                    if (recordingsInGroup.isEmpty()) continue;

                    // Prefer a recording with a thumbnail,
                    // then by lowest sensorId,
                    // then first as fallback
                    Recording representativeRecording = recordingsInGroup.stream()
                            .filter(rec -> rec.getThumbnailUri() != null)
                            .min(Comparator.comparing(Recording::getSensorId))
                            .orElse(recordingsInGroup.stream()
                                    .min(Comparator.comparing(Recording::getSensorId))
                                    .orElse(null));

                    if (representativeRecording != null) {
                        mRecordingsFiltered.add(representativeRecording);
                    }
                }

                mRecordingsFiltered.sort(
                        Comparator.comparing(Recording::getStartTimestampMs).reversed());
            }
            mSelectedRecordings.retainAll(new HashSet<>(mRecordingsFiltered));
        }


        if (mRecyclerView != null) {
            mRecyclerView.post(this::notifyDataSetChanged);
        } else {
            notifyDataSetChanged();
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
        boolean changed = false;
        if (isChecked) {
            changed = mSelectedRecordings.add(recording);
        } else {
            changed = mSelectedRecordings.remove(recording);
        }

        if (mRecyclerView != null && changed) {
            mRecyclerView.post(this::notifyDataSetChanged);
        }
    }

    /** Returns the currently selected recordings */
    public List<Recording> getSelectedRecordings() {
        synchronized (this) {
            return new ArrayList<>(mSelectedRecordings);
        }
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
                .collect(Collectors.toList());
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
