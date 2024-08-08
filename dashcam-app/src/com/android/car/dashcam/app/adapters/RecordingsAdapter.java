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
import com.android.car.dashcam.recording.playlist.SegmentMetaData;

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
    private List<Recording> mRecordings;
    private final Map<Recording, PlaylistMetaData> mRecordingMetadataMap;
    private final Consumer<Recording> mOnRecordingSelected;

    // Constructor
    public RecordingsAdapter(List<Recording> recordings,
            Map<Recording, PlaylistMetaData> recordingMetadataMap,
            Consumer<Recording> onRecordingSelected) {
        updateRecordings(recordings);
        this.mRecordingMetadataMap = recordingMetadataMap;
        this.mOnRecordingSelected = onRecordingSelected;
    }

    /** Update recordings in the adapter */
    public void updateRecordings(List<Recording> newRecordings) {
        Set<Long> seenSessionIds = new HashSet<>(); // Track seen session IDs

        if (newRecordings == null) return;

        this.mRecordings = newRecordings.stream().filter(
                recording -> seenSessionIds.add(recording.getSessionId())).sorted(
                Comparator.comparing(recording -> PlaylistUtils.extractTimestamp(
                        recording.getM3u8File()))).collect(Collectors.toList());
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
                R.layout.recording_list_item, parent, false);
        return new ViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Recording recording = mRecordings.get(position);
        PlaylistMetaData playlistMetadata = mRecordingMetadataMap.get(recording);

        if (recording == null || playlistMetadata == null) return;

        LocalDateTime localDateTime = PlaylistUtils.extractTimestamp(
                playlistMetadata.getStartTimeStamp());
        if (localDateTime != null) {
            String timestamp = localDateTime.format(
                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            holder.fileNameTextView.setText(timestamp);
        } else {
            holder.fileNameTextView.setText("Unknown time");
        }

        List<SegmentMetaData> segments = playlistMetadata.getSegments();

        String formattedTriggers = segments.stream().map(
                SegmentMetaData::getTriggerName).distinct().collect(Collectors.joining(", "));
        holder.triggerTextView.setText(formattedTriggers);

        // Set thumbnail (use your preferred image loading library)
        if (playlistMetadata.getThumbnailUri() != null && !TextUtils.isEmpty(
                playlistMetadata.getThumbnailUri())) {
            try (FileInputStream fis = new FileInputStream(playlistMetadata.getThumbnailUri())) {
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
        return mRecordings.size();
    }
}
