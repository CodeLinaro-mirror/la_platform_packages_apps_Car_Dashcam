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

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.utils.PlaylistUtils;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.playlist.PlaylistMetaData;
import com.android.car.dashcam.sink.data.TriggerDesc;

import java.io.FileInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Adapter for recordings */
public class RecordingsAdapter extends RecyclerView.Adapter<RecordingsAdapter.ViewHolder> {

    private static final String TAG = RecordingsAdapter.class.getSimpleName();
    private final List<TriggerDesc> mTriggers;
    private List<Recording> mRecordingsUnfiltered;
    private List<Recording> mRecordingsFiltered;
    private final Map<Recording, PlaylistMetaData> mRecordingMetadataMap;
    private final Consumer<Recording> mOnRecordingSelected;

    // Constructor
    public RecordingsAdapter(List<Recording> recordings,
            Map<Recording, PlaylistMetaData> recordingMetadataMap,
            List<TriggerDesc> triggers,
            Consumer<Recording> onRecordingSelected) {
        updateRecordings(recordings);
        this.mRecordingMetadataMap = recordingMetadataMap;
        this.mTriggers = triggers;
        this.mOnRecordingSelected = onRecordingSelected;
    }

//    /** Update recordings in the adapter, shows unique sessionIds */
//    public void updateRecordings(List<Recording> newRecordings) {
//        Set<Long> seenSessionIds = new HashSet<>(); // Track seen session IDs
//
//        if (newRecordings == null) return;
//
//        this.mRecordings = newRecordings.stream().filter(
//                recording -> seenSessionIds.add(recording.getSessionId())).sorted(
//                Comparator.comparing(recording -> PlaylistUtils.extractTimestamp(
//                        recording.getM3u8File()))).collect(Collectors.toList());
//        notifyDataSetChanged();
//    }

    /** Update recordings in the adapter, shows unique groupIds */
    public void updateRecordings(List<Recording> newRecordings) {
        Set<Long> seenGroupIds = new HashSet<>();

        if (newRecordings == null) return;

        this.mRecordingsUnfiltered = newRecordings;
        this.mRecordingsFiltered = newRecordings.stream()
                .filter(recording -> seenGroupIds.add(recording.getGroupId()))
                .sorted(Comparator.comparing(recording -> PlaylistUtils.extractTimestamp(
                        recording.getM3u8File())))
                .collect(Collectors.toList());

        notifyDataSetChanged();
    }

    // ViewHolder class
    static class ViewHolder extends RecyclerView.ViewHolder {
        public ImageView thumbnailImageView;
        public TextView fileNameTextView;
        public TextView triggerTextView;

        ViewHolder(View itemView) {
            super(itemView);
            thumbnailImageView = itemView.findViewById(R.id.thumbnail_image_view);
            fileNameTextView = itemView.findViewById(R.id.file_name_text_view);
            triggerTextView = itemView.findViewById(R.id.trigger_text_view);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View itemView = LayoutInflater.from(parent.getContext()).inflate(
                R.layout.recording_grid_item, parent, false);
        return new ViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Recording recording = mRecordingsFiltered.get(position);

        if (recording == null) {
            return;
        }

        // Find all recordings with the same group ID
        List<Recording> groupRecordings = mRecordingsUnfiltered.stream()
                .filter(r -> r.getGroupId() == recording.getGroupId())
                .collect(Collectors.toList());

        // Find the earliest recording in the group
        Recording earliestRecording = groupRecordings.stream()
                .min(Comparator.comparing(Recording::getStartTime))
                .orElse(recording);

        //Find the latest recording in the group
        Recording latestRecording = groupRecordings.stream()
                .max(Comparator.comparing(Recording::getStartTime))
                .orElse(recording);

        // Use earliest recording in the recording group as the time and location, maybe use latest?
        PlaylistMetaData earliestPlaylistMetadata = mRecordingMetadataMap.get(earliestRecording);

        if (earliestPlaylistMetadata == null) {
            return;
        }

        // Extract date, time, and location from the earliest recording
        LocalDateTime localDateTime = PlaylistUtils.extractTimestamp(
                earliestRecording.getRecordingTriggerTimeStamp());
        if (localDateTime != null) {
            String timestamp = localDateTime.format(
                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            holder.fileNameTextView.setText(timestamp);
        } else {
            holder.fileNameTextView.setText("Unknown time");
        }

        // Compile unique triggers across all recordings in the group
        List<String> uniqueTriggerDescriptions = groupRecordings.stream()
                .flatMap(r -> mRecordingMetadataMap.get(r).getSegments().stream()
                        .map(segment -> mTriggers.stream()
                                .filter(trigger -> trigger.getTriggerName().equals(
                                        segment.getTriggerName()))
                                .map(TriggerDesc::getDescription)
                                .findFirst()
                                .orElse(segment.getTriggerName())))
                .distinct()
                .collect(Collectors.toList());
        String formattedTriggers = String.join(", ", uniqueTriggerDescriptions);
        holder.triggerTextView.setText(formattedTriggers);

        // Set thumbnail from latest recording
        if (latestRecording.getThumbnailUri() != null && !TextUtils.isEmpty(
                latestRecording.getThumbnailUri())) {
            try (FileInputStream fis = new FileInputStream(latestRecording.getThumbnailUri())) {
                Bitmap bitmap = BitmapFactory.decodeStream(fis);
                holder.thumbnailImageView.setImageBitmap(bitmap);
            } catch (IOException e) {
                Log.e(TAG, "Error loading thumbnail", e);
                holder.thumbnailImageView.setImageResource(R.drawable.ic_camera);
            }
        } else {
            Log.e(TAG, "Thumbnail null or empty");
            holder.thumbnailImageView.setImageResource(R.drawable.ic_camera);
        }

        // Set click listener to trigger playback
        holder.itemView.setOnClickListener(v -> mOnRecordingSelected.accept(recording));
    }

    @Override
    public int getItemCount() {
        return mRecordingsFiltered == null ? 0 : mRecordingsFiltered.size();
    }
}
