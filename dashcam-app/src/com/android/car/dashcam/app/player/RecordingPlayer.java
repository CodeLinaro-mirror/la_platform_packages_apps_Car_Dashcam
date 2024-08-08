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
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;

import androidx.annotation.NonNull;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.recording.playlist.M3u8PlaylistReader;
import com.android.car.dashcam.recording.playlist.PlaylistMetaData;
import com.android.car.dashcam.recording.playlist.SegmentMetaData;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

/** m3u8 playlist player */
public class RecordingPlayer {
    private static final String TAG = RecordingPlayer.class.getSimpleName();

    private MediaPlayer mMediaPlayer;
    private Surface mSurface;
    private List<SegmentMetaData> mSegmentMetaData;
    private int mCurrentSegmentIndex = 0;
    private boolean mIsPlaying = false;
    private final Context mContext;
    private final String mM3U8File;
    private final String mTitle;
    private AlertDialog mDialog;
    private DialogInterface.OnDismissListener mOnDismissListener;

    public RecordingPlayer(Context context, String title, String m3u8File) {
        this.mContext = context;
        this.mTitle = title;
        this.mM3U8File = m3u8File;
    }

    /** Plays the m3u8 playlist */
    public void play() {

        AlertDialog.Builder builder = new AlertDialog.Builder(mContext);
        LayoutInflater inflater = LayoutInflater.from(mContext);
        View dialogView = inflater.inflate(R.layout.dialog_video_playback, null);

        mDialog = builder.setView(dialogView).setTitle(mTitle).setOnDismissListener(
                dialog -> stop()).show();

        mDialog.getWindow().setLayout(900, 900);

        mDialog.setOnDismissListener(mOnDismissListener);

        PlaylistMetaData playlistMetaData = M3u8PlaylistReader.extractSegmentMetadata(mM3U8File);
        if (playlistMetaData == null) {
            Log.e(TAG, "Error reading playlist metadata.");
            return;
        }

        mSegmentMetaData = playlistMetaData.getSegments();
        if (mSegmentMetaData.isEmpty()) {
            Log.e(TAG, "No segments found in playlist.");
            return;
        }

        Log.i(TAG, String.format("Segments found: %d files: %s", mSegmentMetaData.size(),
                mSegmentMetaData.stream().map(SegmentMetaData::getSegmentFile).collect(
                        Collectors.joining())));

        mCurrentSegmentIndex = 0;
        mIsPlaying = true;

        SurfaceView surfaceView = dialogView.findViewById(R.id.video_surface_view);
        SurfaceHolder surfaceHolder = surfaceView.getHolder();
        surfaceHolder.addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(@NonNull SurfaceHolder holder) {
                mSurface = holder.getSurface();
                playNextSegment();
            }

            @Override
            public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width,
                    int height) {
                holder.setFixedSize(width, height);
            }

            @Override
            public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
                stop();
                mDialog.dismiss();
            }
        });
    }

    private void playNextSegment() {
        if (!mIsPlaying || mCurrentSegmentIndex >= mSegmentMetaData.size()) {
            return; // Stop if not playing or all segments are done
        }

        SegmentMetaData segment = mSegmentMetaData.get(mCurrentSegmentIndex);
        Uri segmentUri = Uri.fromFile(new File(segment.getSegmentFile()));

        if (mMediaPlayer != null) {
            mMediaPlayer.stop();
            mMediaPlayer.reset();
            mMediaPlayer.release();
            mMediaPlayer = null;
        }

        mMediaPlayer = new MediaPlayer();
        mMediaPlayer.setSurface(mSurface);

        mMediaPlayer.setOnPreparedListener(mediaPlayer -> {
            Log.d(TAG, "Starting playback of segment: " + segmentUri);
            mediaPlayer.start();
        });

        mMediaPlayer.setOnCompletionListener(mediaPlayer -> {
            Log.d(TAG, "Finished playback of segment: " + segmentUri);
            mCurrentSegmentIndex++;
            playNextSegment();
        });

        mMediaPlayer.setOnErrorListener((mediaPlayer, what, extra) -> {
            Log.e(TAG, "MediaPlayer error: " + what + ", " + extra);
            playNextSegment();
            return true;
        });

        try {
            Log.d(TAG, "Setting data source: " + segmentUri);
            mMediaPlayer.setDataSource(mContext, segmentUri);
            mMediaPlayer.prepareAsync();
        } catch (IOException | IllegalStateException e) {
            Log.e(TAG, "Error preparing MediaPlayer for segment: " + segmentUri, e);
            mCurrentSegmentIndex++;
            playNextSegment();
        }
    }

    /** Stops the playing */
    public void stop() {
        mIsPlaying = false;
        if (mMediaPlayer != null) {
            mMediaPlayer.stop();
            mMediaPlayer.reset();
            mMediaPlayer.release();
            mMediaPlayer = null;
        }
    }

    public void setOnDismissListener(DialogInterface.OnDismissListener onDismissListener) {
        this.mOnDismissListener = onDismissListener;
    }
}
