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

import static android.media.MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT;

import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.ERROR;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.FINISHED;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.PAUSED;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.PLAYING;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.READY;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.UN_INIT;

import android.content.Context;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;

import androidx.lifecycle.MutableLiveData;

import com.android.car.dashcam.recording.Recording;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Simple playlist player
 * <p>
 * Usage:
 *     <ul>
 *         <li>
 *             {@link RecordingPlayer#RecordingPlayer(Context, Surface)}
 *             Pass in a list of SegmentMetaData.
 *         </li>
 *         <li>
 *             {@link RecordingPlayer#init(List)}
 *             Pass in a list of recordings to play.
 *         </li>
 *         <li>
 *             {@link RecordingPlayer#observePlaybackState()} observe state
 *         </li>
 *         <li>
 *             play(), pause(), seekTo() standard operations.
 *         </li>
 *     </ul>
 * </p>
 */
public class RecordingPlayer {
    private static final String TAG = RecordingPlayer.class.getSimpleName();
    private static final long TIME_UPDATE_INTERVAL = 50L;
    private final Context mContext;
    private final Surface mSurface;
    private final MutableLiveData<PlaybackState> mPlaybackStateLiveData =
            new MutableLiveData<>(new PlaybackState());
    private final TreeMap<Long, String> mSegmentTimeMap = new TreeMap<>();
    List<String> mSegments = new ArrayList<>();
    Handler mHandler = new Handler(Looper.getMainLooper());
    private PlaybackState mPlaybackState;
    private MediaPlayer mMediaPlayer;
    private boolean mIsPlaying = false;
    // Absolute time stamp where it starts.
    private long mStartTimeStampMs;
    private long mTotalTimeMs = 0;
    // Relative time in the video
    private long mCurrentTimeMs = 0;
    private int mCurrentSegmentIndex = 0;
    private Runnable mRunnable;
    private String mCurrentSegmentPath;
    private long mOffset = 0;

    /** Pass in surface to be rendered. */
    public RecordingPlayer(Context context, Surface surface) {
        this.mContext = context;
        this.mSurface = surface;
        this.mPlaybackState = new PlaybackState(UN_INIT, 0L, 0L, 0L);
    }

    /**
     * Given list of recordings to play, it will queue the segments in order.
     *
     * <p>
     * Usage: Create list of recordings for a single camera over a period of time OR create a
     * list of recordings of a groupId for a single camera and pass it in. Init will sort the
     * segments and queue in order.
     * </p>
     */
    public void init(List<Recording> recordings) {
        calculateTimes(recordings);
        populatePlaylist(recordings);
        if (mSegments.isEmpty()) {
            mPlaybackState = new PlaybackState(ERROR, mCurrentTimeMs,
                    mTotalTimeMs, mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        } else {
            reset();
            mPlaybackState = new PlaybackState(READY, mCurrentTimeMs,
                    mTotalTimeMs, mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        }
    }

    private void calculateTimes(List<Recording> recordings) {
        if (recordings != null && !recordings.isEmpty()) {
            long earliestSegmentTime = Long.MAX_VALUE;
            long latestRecordingEndTime = Long.MIN_VALUE;

            for (Recording recording : recordings) {
                earliestSegmentTime = Math.min(recording.getStartTimestampMs(),
                        earliestSegmentTime);
                latestRecordingEndTime = Math.max(recording.getEndTimestampMs(),
                        latestRecordingEndTime);
            }
            mStartTimeStampMs = earliestSegmentTime;
            mTotalTimeMs = latestRecordingEndTime - earliestSegmentTime;
            mCurrentTimeMs = 0;
        } else {
            mStartTimeStampMs = 0;
            mTotalTimeMs = 0;
            mCurrentTimeMs = 0;
        }
    }

    private void populatePlaylist(List<Recording> recordings) {
        mSegmentTimeMap.clear();
        mSegments.clear();

        if (recordings != null && !recordings.isEmpty()) {
            for (Recording recording : recordings) {
                Map<String, Long> fileTimeMap = recording.getRecordedSegments();
                if (fileTimeMap != null) {
                    for (Map.Entry<String, Long> entry : fileTimeMap.entrySet()) {
                        // Make timestamps an offset and not an absolute timestamp.
                        mSegmentTimeMap.put(entry.getValue() - mStartTimeStampMs, entry.getKey());
                    }
                }
            }
        }

        LinkedHashSet<String> uniquePaths = new LinkedHashSet<>();
        for (Long timestamp : mSegmentTimeMap.keySet()) {
            uniquePaths.add(mSegmentTimeMap.get(timestamp));
        }
        mSegments.addAll(uniquePaths);
    }

    /** Plays from last position or start if no last position. */
    public void play() throws IllegalStateException {
        play(mCurrentTimeMs);
    }

    /**
     * Starts playback from the supplied offset in ms, this is an offset from the
     * start of the playlist.
     *
     * <p> Ex. If 5000ms is supplied, the playback will start 5 seconds from the beginning of the
     *  playlist.
     * </p>
     */
    public void play(long offsetMs) throws IllegalStateException {
        if (mPlaybackState.getPlaybackMode() == UN_INIT) {
            throw new IllegalStateException("Player not initialized, call initializeAsync");
        }

        if (mSegments.isEmpty()) {
            Log.e(TAG, "Invalid playlist");
            return;
        }

        if (mIsPlaying) return;

        mIsPlaying = true;

        mCurrentTimeMs = offsetMs;
        seekToSegment(mCurrentTimeMs);

        startCurrentTimeUpdater();
    }

    /** Seeks to offset in ms from start of playlist */
    public void seekTo(long offsetMs) throws IllegalStateException {
        if (mPlaybackState.getPlaybackMode() == UN_INIT) {
            throw new IllegalStateException("Player not initialized, call initializeAsync");
        }

        if (mSegments.isEmpty()) {
            Log.e(TAG, "Invalid playlist");
            return;
        }

        if (offsetMs > mTotalTimeMs) {
            offsetMs = mTotalTimeMs;
        }

        mCurrentTimeMs = offsetMs;
        seekToSegment(mCurrentTimeMs);
    }

    private void seekToSegment(long startTimeMs) {
        Map.Entry<Long, String> entry = mSegmentTimeMap.floorEntry(startTimeMs);
        if (entry != null) {
            mCurrentSegmentPath = entry.getValue();
            mCurrentSegmentIndex = mSegments.indexOf(mCurrentSegmentPath);
            long segmentStartTime = entry.getKey();
            mOffset = startTimeMs - segmentStartTime;
        } else {
            entry = mSegmentTimeMap.firstEntry();
            if (entry != null) {
                mCurrentSegmentPath = entry.getValue();
                mCurrentSegmentIndex = mSegments.indexOf(mCurrentSegmentPath);
            }
            mOffset = 0;
        }

        playHelper(mOffset);
    }

    /**
     * Plays the current segment and then increments and plays the next until out of segments or
     * stop playing signal. Offset is the offset into the current segment to play.
     */
    private void playHelper(long currSegmentOffset) {
        if (!mIsPlaying || mSurface == null || !mSurface.isValid()) {
            return;
        }

        //  No path probably means fresh play after stopping
        if (mCurrentSegmentPath == null) {
            mCurrentSegmentIndex = 0;
            mCurrentSegmentPath = mSegments.get(mCurrentSegmentIndex);
            mOffset = 0;
        }

        if (mMediaPlayer != null) {
            mMediaPlayer.reset();
            mMediaPlayer.release();
            mMediaPlayer = null;
        }

        mMediaPlayer = new MediaPlayer();
        mMediaPlayer.setSurface(mSurface);

        mMediaPlayer.setOnPreparedListener(mediaPlayer -> {
            if (currSegmentOffset != 0) {
                mediaPlayer.seekTo(Math.toIntExact(currSegmentOffset));
            }
            mediaPlayer.start();
        });

        mMediaPlayer.setOnCompletionListener(mediaPlayer -> {
            mCurrentSegmentIndex++;
            if (mCurrentSegmentIndex < mSegments.size()) {
                // Keep it rolling
                mCurrentSegmentPath = mSegments.get(mCurrentSegmentIndex);
                mOffset = 0;
                playHelper(0);
            } else {
                // We are done, this is where we can have a loop check to start over.
                reset();
                mPlaybackState = new PlaybackState(FINISHED, mTotalTimeMs, mTotalTimeMs,
                        mStartTimeStampMs);
                mPlaybackStateLiveData.postValue(mPlaybackState);
            }
        });

        mMediaPlayer.setOnErrorListener((mediaPlayer, what, extra) -> {
            Log.e(TAG, "MediaPlayer error: " + what + ", " + extra);
            mIsPlaying = false;
            mHandler.removeCallbacks(mRunnable);
            mPlaybackState = new PlaybackState(ERROR, mCurrentTimeMs, mTotalTimeMs,
                    mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
            return true;
        });

        Uri segmentUri = Uri.fromFile(new File(mCurrentSegmentPath));

        try {
            mMediaPlayer.setDataSource(mContext, segmentUri);
            mMediaPlayer.setVideoScalingMode(VIDEO_SCALING_MODE_SCALE_TO_FIT);
            mMediaPlayer.prepareAsync();
            mPlaybackState = new PlaybackState(PLAYING, mCurrentTimeMs, mTotalTimeMs,
                    mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        } catch (IOException | IllegalStateException e) {
            Log.e(TAG, "Error preparing MediaPlayer for segment: " + segmentUri, e);
            reset();
            mPlaybackState = new PlaybackState(ERROR, mCurrentTimeMs, mTotalTimeMs,
                    mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        }
    }

    private void reset() {
        mIsPlaying = false;
        mHandler.removeCallbacks(mRunnable);
        mCurrentSegmentIndex = 0;
        if (!mSegments.isEmpty()) {
            mCurrentSegmentPath = mSegments.get(mCurrentSegmentIndex);
        }
        mCurrentTimeMs = 0;
        mOffset = 0;
    }

    /** Pauses the playback */
    public void pause() throws IllegalStateException {
        if (mPlaybackState.getPlaybackMode() == UN_INIT) {
            throw new IllegalStateException("Player not initialized, call initializeAsync");
        }

        if (mSegments.isEmpty()) {
            Log.e(TAG, "Invalid playlist");
            return;
        }

        mIsPlaying = false;
        mHandler.removeCallbacks(mRunnable);

        if (mMediaPlayer != null && mMediaPlayer.isPlaying()) {
            mMediaPlayer.pause();
            mMediaPlayer.release();
            mMediaPlayer = null;
            mPlaybackState =
                    new PlaybackState(PAUSED, mCurrentTimeMs, mTotalTimeMs, mStartTimeStampMs);
            mPlaybackStateLiveData.postValue(mPlaybackState);
        }
    }

    /** Resumes the playback */
    public void resume() throws IllegalStateException {
        if (mPlaybackState.getPlaybackMode() == UN_INIT) {
            throw new IllegalStateException("Player not initialized, call initializeAsync");
        }

        if (mSegments.isEmpty()) {
            Log.e(TAG, "Invalid playlist");
            return;
        }

        play(mCurrentTimeMs);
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

        reset();
    }

    private void startCurrentTimeUpdater() {
        mHandler.removeCallbacks(mRunnable);
        mRunnable = new Runnable() {
            @Override
            public void run() {
                if (mIsPlaying && mMediaPlayer != null) {
                    if (mCurrentSegmentIndex < mSegments.size()) {
                        for (Map.Entry<Long, String> entry : mSegmentTimeMap.entrySet()) {
                            if (entry.getValue().equals(mCurrentSegmentPath)) {
                                long segmentStartTime = entry.getKey();
                                long mediaPlayerCurrentPosition = mMediaPlayer.getCurrentPosition();
                                mCurrentTimeMs = segmentStartTime + mediaPlayerCurrentPosition;
                                mPlaybackStateLiveData.postValue(
                                        new PlaybackState(PLAYING, mCurrentTimeMs, mTotalTimeMs,
                                                mStartTimeStampMs));
                                mHandler.postDelayed(this, TIME_UPDATE_INTERVAL);
                                return;
                            }
                        }
                    }
                }
            }
        };
        mHandler.postDelayed(mRunnable, TIME_UPDATE_INTERVAL);
    }

    public long getStartTimeStampMs() {
        return mStartTimeStampMs;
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
}
