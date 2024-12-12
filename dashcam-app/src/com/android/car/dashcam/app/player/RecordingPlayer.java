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

import static android.media.MediaPlayer.SEEK_CLOSEST;
import static android.media.MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT;

import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.ERROR;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.FINISHED;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.READY;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.PAUSED;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.PLAYING;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.UN_INIT;

import android.content.Context;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;

import androidx.lifecycle.MutableLiveData;

import com.android.car.dashcam.recording.playlist.SegmentMetaData;
import com.android.car.dashcam.utils.VideoUtils;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/** Simple playlist player
 *  <p>
 *      Usage:
 *      <ul>
 *          <li>
 *              {@link RecordingPlayer#RecordingPlayer(Context, Surface, List)}
 *              Pass in a list of SegmentMetaData.
 *          </li>
 *          <li>
 *              {@link RecordingPlayer#initializeAsync()} init.
 *
 *          </li>
 *          <li>
 *              {@link RecordingPlayer#observePlaybackState()} observe state, listen for READY.
 *
 *          </li>
 *          <li>
 *              {@link PlaybackState.PlaybackMode#READY} when ready to play
 *          </li>
 *          <li>
 *              play(), pause(), seekTo() standard operations.
 *          </li>
 *      </ul>
 *  </p>
 */
public class RecordingPlayer {
    private static final String TAG = RecordingPlayer.class.getSimpleName();
    private static final long TIME_UPDATE_INTERVAL = 100L;
    private final Context mContext;
    private PlaybackState mPlaybackState = new PlaybackState();
    private MediaPlayer mMediaPlayer;
    private final Surface mSurface;
    private final List<SegmentMetaData> mSegmentMetaData;
    private final MutableLiveData<PlaybackState> mPlaybackStateLiveData =
            new MutableLiveData<>(mPlaybackState);
    private boolean mIsPlaying = false;
    private final long mStartTimeStampMs;
    private long mTotalTimeMs = 0;
    private long mCurrentTimeMs = 0;
    private File mCombinedFile = null;
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    Handler mHandler = new Handler(Looper.getMainLooper());
    private Runnable mRunnable;

    /** Pass in all segments in the order to be played. */
    public RecordingPlayer(Context context, Surface surface, List<SegmentMetaData> segments) {
        this.mContext = context;
        this.mSurface = surface;
        this.mSegmentMetaData = segments;

        mStartTimeStampMs = mSegmentMetaData
                .stream()
                .mapToLong(SegmentMetaData::getSegmentTimestamp)
                .min()
                .orElse(-1L);
    }

    /** Async initializes player */
    public MutableLiveData<PlaybackState> initializeAsync() {
        concatenateSegments();
        return mPlaybackStateLiveData;
    }

    /** Plays from start */
    public void play() throws IllegalStateException  {
        if (mPlaybackState.getPlaybackMode() == UN_INIT) {
            throw new IllegalStateException("Player not initialized, call initializeAsync");
        }

        if (mSegmentMetaData.isEmpty() || mCombinedFile == null) {
            Log.e(TAG, "No segments found in playlist.");
            return;
        }

        mIsPlaying = true;

        mCurrentTimeMs = 0;

        startCurrentTimeUpdater();
        playHelper();
    }

    /** Starts playback from the supplied start time */
    public void play(long startTimeMs) throws IllegalStateException  {
        if (mPlaybackState.getPlaybackMode() == UN_INIT) {
            throw new IllegalStateException("Player not initialized, call initializeAsync");
        }

        if (mSegmentMetaData.isEmpty() || mCombinedFile == null) {
            Log.e(TAG, "No segments found in playlist.");
            return;
        }

        mIsPlaying = true;

        mCurrentTimeMs = startTimeMs;

        if (mMediaPlayer != null) {
            mMediaPlayer.seekTo(Math.max(0, mCurrentTimeMs), SEEK_CLOSEST);
        }

        startCurrentTimeUpdater();
        playHelper();
    }

    /** Seeks to time */
    public void seekTo(long startTimeMs) throws IllegalStateException  {
        if (mPlaybackState.getPlaybackMode() == UN_INIT) {
            throw new IllegalStateException("Player not initialized, call initializeAsync");
        }

        if (mSegmentMetaData.isEmpty() || mCombinedFile == null) {
            Log.e(TAG, "No segments found in playlist.");
            return;
        }

        mCurrentTimeMs = startTimeMs;

        if (mMediaPlayer != null) {
            mMediaPlayer.seekTo(startTimeMs, SEEK_CLOSEST);
        }
    }

    private void playHelper() {
        if (!mIsPlaying || mSurface == null || !mSurface.isValid()) {
            return;
        }

        Uri segmentUri = Uri.fromFile(mCombinedFile);

        if (mMediaPlayer != null) {
            mMediaPlayer.reset();
            mMediaPlayer.release();
            mMediaPlayer = null;
        }

        mMediaPlayer = new MediaPlayer();
        mMediaPlayer.setSurface(mSurface);

        mMediaPlayer.setOnPreparedListener(MediaPlayer::start);

        mMediaPlayer.setOnCompletionListener(mediaPlayer -> {
            mIsPlaying = false;
            mHandler.removeCallbacks(mRunnable);

            mPlaybackState =
                    new PlaybackState(FINISHED, mTotalTimeMs, mTotalTimeMs, mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        });

        mMediaPlayer.setOnErrorListener((mediaPlayer, what, extra) -> {
            Log.e(TAG, "MediaPlayer error: " + what + ", " + extra);
            mIsPlaying = false;
            mHandler.removeCallbacks(mRunnable);

            mPlaybackState =
                    new PlaybackState(ERROR, mCurrentTimeMs, mTotalTimeMs, mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
            return true;
        });

        try {
            mMediaPlayer.setDataSource(mContext, segmentUri);
            mMediaPlayer.setVideoScalingMode(VIDEO_SCALING_MODE_SCALE_TO_FIT);
            mMediaPlayer.prepareAsync();
            mPlaybackState =
                    new PlaybackState(PLAYING, mCurrentTimeMs, mTotalTimeMs, mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        } catch (IOException | IllegalStateException e) {
            Log.e(TAG, "Error preparing MediaPlayer for segment: " + segmentUri, e);
            mIsPlaying = false;
            mHandler.removeCallbacks(mRunnable);
            mPlaybackState =
                    new PlaybackState(ERROR, mCurrentTimeMs, mTotalTimeMs, mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        }
    }

    /** Pauses the playback */
    public void pause() throws IllegalStateException  {
        if (mPlaybackState.getPlaybackMode() == UN_INIT) {
            throw new IllegalStateException("Player not initialized, call initializeAsync");
        }

        mIsPlaying = false;
        if (mMediaPlayer != null && mMediaPlayer.isPlaying()) {
            mMediaPlayer.pause();
            mPlaybackState =
                    new PlaybackState(PAUSED, mCurrentTimeMs, mTotalTimeMs, mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        } else {
            mPlaybackState =
                    new PlaybackState(ERROR, mCurrentTimeMs, mTotalTimeMs, mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        }
    }

    /** Resumes the playback */
    public void resume() throws IllegalStateException {
        if (mPlaybackState.getPlaybackMode() == UN_INIT) {
            throw new IllegalStateException("Player not initialized, call initializeAsync");
        }

        mIsPlaying = true;
        if (mMediaPlayer != null) {
            mMediaPlayer.start();
            startCurrentTimeUpdater();
            mPlaybackState =
                    new PlaybackState(PLAYING, mCurrentTimeMs, mTotalTimeMs, mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        } else {
            mPlaybackState =
                    new PlaybackState(ERROR, mCurrentTimeMs, mTotalTimeMs, mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        }
    }

    /** Cleans up player and surface */
    public void cleanup() {
        mIsPlaying = false;
        if (mMediaPlayer != null) {
            mMediaPlayer.reset();
            mMediaPlayer.release();
            mMediaPlayer = null;
        }

        if (mSurface != null) {
            mSurface.release();
        }

        mPlaybackState = new PlaybackState();
        mPlaybackStateLiveData.postValue(mPlaybackState);
    }

    private void startCurrentTimeUpdater() {
        mHandler.removeCallbacks(mRunnable);

        mRunnable = new Runnable() {
            @Override
            public void run() {
                if (mIsPlaying && mMediaPlayer != null) {
                    mCurrentTimeMs = mMediaPlayer.getCurrentPosition();

                    mPlaybackStateLiveData.postValue(new PlaybackState(PLAYING, mCurrentTimeMs,
                            mTotalTimeMs, mStartTimeStampMs));

                    mHandler.postDelayed(this, TIME_UPDATE_INTERVAL);
                }
            }
        };

        mHandler.postDelayed(mRunnable, TIME_UPDATE_INTERVAL);
    }

    private void concatenateSegments() {
        mExecutor.submit(() -> {
            List<String> segmentPaths = mSegmentMetaData.stream()
                    .map(SegmentMetaData::getSegmentFile)
                    .collect(Collectors.toList());

            mTotalTimeMs = mSegmentMetaData.stream()
                    .mapToLong(SegmentMetaData::getDurationMs)
                    .sum();

            mCurrentTimeMs = 0;

            mCombinedFile = new File(mContext.getFilesDir(), "combined.mp4");

            String outputFilePath = mCombinedFile.getAbsolutePath();
            String result = VideoUtils.combineMp4Segments(mContext, segmentPaths, outputFilePath);
            if (result != null) {
                mPlaybackState =
                        new PlaybackState(READY, mCurrentTimeMs, mTotalTimeMs, mStartTimeStampMs);
                mPlaybackStateLiveData.postValue(mPlaybackState);
            } else {
                Log.e(TAG, "Failed to combine video segments.");
                mPlaybackState =
                        new PlaybackState(ERROR, mCurrentTimeMs, mTotalTimeMs, mStartTimeStampMs);
                mPlaybackStateLiveData.postValue(mPlaybackState);
            }
        });
    }

    public long getCurrentTimeMs() {
        return mCurrentTimeMs;
    }

    public long getTotalDurationMs() {
        return mTotalTimeMs;
    }

    public PlaybackState getPlaybackState() {
        return mPlaybackState;
    }

    /** returns playback state observer */
    public MutableLiveData<PlaybackState> observePlaybackState() {
        return mPlaybackStateLiveData;
    }

    private boolean isCombinedFileReady() {
        return mCombinedFile != null && mCombinedFile.exists();
    }
}
