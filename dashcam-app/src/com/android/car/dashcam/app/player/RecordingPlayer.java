/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.car.dashcam.app.player;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.recording.playlist.SegmentMetaData;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** m3u8 playlist player */
public class RecordingPlayer {
    private static final String TAG = RecordingPlayer.class.getSimpleName();

    private MediaPlayer mMediaPlayer;
    private Surface mSurface;
    private final List<SegmentMetaData> mSegmentMetaData;
    private int mCurrentSegmentIndex = 0;
    private boolean mIsPlaying = false;
    private final Context mContext;
    private final String mTitle;
    private TextView mTotalTimeTextView;
    private TextView mCurrentTimeTextView;
    private TextView mTotalSegmentsTextView;
    private TextView mCurrentSegmentTextView;
    private TextView mStartTimeTextView;
    private AlertDialog mDialog;
    private DialogInterface.OnDismissListener mOnDismissListener;


    /** Pass in all segments meant to be played in the order to be played. */
    public RecordingPlayer(Context context, String title, List<SegmentMetaData> segments) {
        this.mContext = context;
        this.mTitle = title;
        this.mSegmentMetaData = segments;
    }

    /** Plays the m3u8 playlist */
    public void play() {
        AlertDialog.Builder builder = new AlertDialog.Builder(mContext);
        LayoutInflater inflater = LayoutInflater.from(mContext);
        View dialogView = inflater.inflate(R.layout.dialog_video_playback, null);

        mCurrentSegmentIndex = 0;
        mIsPlaying = true;

        mTotalTimeTextView = dialogView.findViewById(R.id.total_time_text_view);
        long totalTimeMs = mSegmentMetaData.stream()
                .mapToLong(SegmentMetaData::getDurationMs)
                .sum();

        mTotalTimeTextView.setText(mContext.getString(R.string.dialog_label_playback_total_time,
                formatDuration(totalTimeMs)));

        mCurrentTimeTextView = dialogView.findViewById(R.id.current_time_text_view);
        mCurrentTimeTextView.setText(
                mContext.getString(R.string.dialog_label_playback_current_time,
                        formatDuration(0)));

        mTotalSegmentsTextView = dialogView.findViewById(R.id.total_segments_text_view);
        mTotalSegmentsTextView.setText(
                mContext.getString(R.string.dialog_label_playback_total_segments,
                        mSegmentMetaData.size()));

        mCurrentSegmentTextView = dialogView.findViewById(R.id.current_segment_text_view);
        mCurrentSegmentTextView.setText(
                mContext.getString(R.string.dialog_label_playback_current_segment, 1));

        mStartTimeTextView = dialogView.findViewById(R.id.start_time_text_view);
        mStartTimeTextView.setText(mContext.getString(R.string.dialog_label_playback_start_time,
                formatTimestamp(mSegmentMetaData.get(0).getSegmentTimestamp())));

        startCurrentTimeUpdater(mCurrentTimeTextView);

        // Create a custom title view
        View titleView = LayoutInflater.from(mContext)
                .inflate(R.layout.multi_camera_modal_title, null);
        TextView titleTextView = titleView.findViewById(R.id.dialog_title);
        titleTextView.setText(mTitle);
        titleTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);

        mDialog = builder
                .setView(dialogView)
                .setCustomTitle(titleView)
                .setOnDismissListener(dialog -> stop())
                .show();

        mDialog.getWindow().setLayout(1080, 900);

        mDialog.setOnDismissListener(mOnDismissListener);

        if (mSegmentMetaData.isEmpty()) {
            Log.e(TAG, "No segments found in playlist.");
            return;
        }

        SurfaceView surfaceView = dialogView.findViewById(R.id.video_surface_view);
        SurfaceHolder surfaceHolder = surfaceView.getHolder();
        surfaceHolder.addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(@NonNull SurfaceHolder holder) {
                mSurface = holder.getSurface();
                if (mDialog != null && mDialog.isShowing()) {
                    playNextSegment();
                }
            }

            @Override
            public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width,
                    int height) {
                holder.setFixedSize(width, height);
            }

            @Override
            public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
                stop();
                mIsPlaying = false;
                mSurface = null;
                mDialog = null;
            }
        });
    }

    private void playNextSegment() {
        if (!mIsPlaying || mCurrentSegmentIndex >= mSegmentMetaData.size()) {
            mIsPlaying = false;
            return;
        }

        SegmentMetaData segment = mSegmentMetaData.get(mCurrentSegmentIndex);
        Uri segmentUri = Uri.fromFile(new File(segment.getSegmentFile()));

        if (mMediaPlayer != null) {
            mMediaPlayer.reset();
            mMediaPlayer.release();
            mMediaPlayer = null;
        }

        mMediaPlayer = new MediaPlayer();
        mMediaPlayer.setSurface(mSurface);

        mMediaPlayer.setOnPreparedListener(MediaPlayer::start);

        mMediaPlayer.setOnCompletionListener(mediaPlayer -> {
            mCurrentSegmentIndex++;
            playNextSegment();
        });

        mMediaPlayer.setOnErrorListener((mediaPlayer, what, extra) -> {
            Log.e(TAG, "MediaPlayer error: " + what + ", " + extra);
            mCurrentSegmentIndex++;
            playNextSegment();
            return true;
        });

        try {
            mMediaPlayer.setDataSource(mContext, segmentUri);
            mMediaPlayer.prepareAsync();
        } catch (IOException | IllegalStateException e) {
            Log.e(TAG, "Error preparing MediaPlayer for segment: " + segmentUri, e);
            mCurrentSegmentIndex++;
            playNextSegment();
        }

        mCurrentSegmentTextView.setText(
                mContext.getString(R.string.dialog_label_playback_current_segment,
                        mCurrentSegmentIndex + 1));
    }

    /** Stops the playing */
    public void stop() {
        mIsPlaying = false;
        if (mMediaPlayer != null) {
            mMediaPlayer.reset();
            mMediaPlayer.release();
            mMediaPlayer = null;
        }
    }

    public void setOnDismissListener(DialogInterface.OnDismissListener onDismissListener) {
        this.mOnDismissListener = onDismissListener;
    }

    private void startCurrentTimeUpdater(TextView currentTimeTextView) {
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable runnable = new Runnable() {
            @Override
            public void run() {
                if (mIsPlaying && mMediaPlayer != null && mDialog != null && mDialog.isShowing()) {

                    long segmentStartTimeMs = 0;
                    for (int i = 0; i < mCurrentSegmentIndex; i++) {
                        segmentStartTimeMs += mSegmentMetaData.get(i).getDurationMs();
                    }

                    long currentTimeMs = mMediaPlayer.getCurrentPosition() + segmentStartTimeMs;
                    currentTimeTextView.setText(
                            mContext.getString(R.string.dialog_label_playback_current_time,
                                    formatDuration(currentTimeMs)));
                    handler.postDelayed(this, 1000);
                }
            }
        };

        handler.postDelayed(runnable, 1000);
    }

    private String formatDuration(long timeMs) {
        long totalSeconds = timeMs / 1000;
        long seconds = totalSeconds % 60;
        long minutes = (totalSeconds / 60) % 60;
        long hours = totalSeconds / 3600;

        return String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds);
    }

    private String formatTimestamp(long timestamp) {
        LocalDateTime dateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp),
                ZoneId.systemDefault());
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        return dateTime.format(formatter);
    }
}
