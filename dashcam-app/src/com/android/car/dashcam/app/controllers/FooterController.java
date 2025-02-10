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

package com.android.car.dashcam.app.controllers;

import static com.android.car.dashcam.app.controllers.FooterController.FooterMode.LIVE_MODE;
import static com.android.car.dashcam.app.controllers.FooterController.FooterMode.NO_MODE;
import static com.android.car.dashcam.app.controllers.FooterController.FooterMode.RECORDING_VIEW;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.PLAYING;

import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.IntDef;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.player.PlaybackState;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.app.widgets.RecordingPlayerSeekbar;
import com.android.car.dashcam.recording.RecordingState;

import com.google.android.material.snackbar.Snackbar;

import java.util.List;
import java.util.Locale;

public class FooterController extends Controller {

    public static final long COUNT_TICK_TIME_MS = 500L;

    @IntDef(value = {LIVE_MODE, RECORDING_VIEW, NO_MODE})
    public @interface FooterMode {
        int NO_MODE = 0;
        int LIVE_MODE = 1;
        int RECORDING_VIEW = 2;
    }

    private @FooterMode int mMode = LIVE_MODE;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private Runnable mCounterRunnable;
    private final TextView mFooterStateText;
    private final TextView mFooterCurrentTimeTextView;
    private final TextView mFooterTotalTimeTextView;
    private final ImageButton mPlayPauseButton;
    private PlaybackControl mPlaybackController;

    private final SeekBar mSeekbar;
    private boolean mIsCounting = false;
    private long mCurrentTimeMs = 0;
    private long mTotalTimeMs = 0;
    private boolean mIsSeeking = false;
    private Snackbar mSnackBar = null;
    private boolean mIsSnackbarShowing = false;

    public FooterController(ViewGroup container,
            DashcamViewModel dashcamViewModel,
            LifecycleOwner lifecycleOwner) {
        super(container,
                LayoutInflater.from(container.getContext()).inflate(R.layout.card_footer,
                        container, false), dashcamViewModel, lifecycleOwner);
        mFooterStateText = mContent.findViewById(R.id.footer_state_text);
        mPlayPauseButton = mContent.findViewById(R.id.footer_play_pause);
        mFooterCurrentTimeTextView = mContent.findViewById(R.id.footer_current_time_text);
        mFooterTotalTimeTextView = mContent.findViewById(R.id.footer_total_time_text);
        mSeekbar = mContent.findViewById(R.id.footer_seek_bar);

        mPlayPauseButton.setOnClickListener(v -> {
            if (mPlaybackController != null) {
                if (mDashcamViewModel.getPlaybackState().getPlaybackMode() == PLAYING) {
                    mPlaybackController.pausePlayback();
                } else {
                    mPlaybackController.resumePlayback();
                }
            }
        });

        mSeekbar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    mCurrentTimeMs = progress;
                    updateCounter();
                    mPlaybackController.seekTo(mCurrentTimeMs);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                mIsSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                if (mPlaybackController != null) {
                    mCurrentTimeMs = seekBar.getProgress();
                    mPlaybackController.seekTo(mCurrentTimeMs);
                    mIsSeeking = false;
                    updateCounter();
                }
            }
        });
    }

    @Override
    public void setVisibility(int visibility) {
        mContent.setVisibility(visibility);
    }

    @Override
    public void setup() {
        mDashcamViewModel.observeRecordingState().observe(mLifecycleOwner, this::onStateChanged);
        mDashcamViewModel.observePlaybackState().observe(mLifecycleOwner,
                this::onPlaybackStateChanged);
    }

    /** resets state */
    public void reset() {
        mIsSeeking = false;
        onPlaybackStateChanged(new PlaybackState());
        clearSnackbar();
        if (mSeekbar instanceof RecordingPlayerSeekbar slider) {
            slider.clearState();
        }
    }

    @Override
    public void cleanup() {
        mDashcamViewModel.observeRecordingState().removeObserver(this::onStateChanged);
    }

    /** Clears snackbar */
    public void clearSnackbar() {
        if (mSnackBar != null) mSnackBar.dismiss();
    }

    /** Sets playback controller */
    public void setPlaybackController(PlaybackControl playbackController) {
        this.mPlaybackController = playbackController;
    }

    /** Update mode */
    public void updateMode(@FooterMode int footerMode) {
        this.mMode = footerMode;

        if (footerMode == RECORDING_VIEW) {
            mCurrentTimeMs = mDashcamViewModel.getPlaybackState().getCurrentTime();
            mTotalTimeMs = mDashcamViewModel.getPlaybackState().getTotalTime();
            updateCounter();
            mFooterCurrentTimeTextView.setVisibility(View.VISIBLE);
            mFooterStateText.setVisibility(View.GONE);
            mFooterTotalTimeTextView.setVisibility(View.VISIBLE);
            mPlayPauseButton.setVisibility(View.VISIBLE);
            mSeekbar.setVisibility(View.VISIBLE);
        } else if (footerMode == LIVE_MODE) {
            mCurrentTimeMs = 0L;
            updateCounter();
            mFooterCurrentTimeTextView.setVisibility(View.VISIBLE);
            mFooterStateText.setVisibility(View.VISIBLE);
            mFooterTotalTimeTextView.setVisibility(View.GONE);
            mPlayPauseButton.setVisibility(View.GONE);
            mSeekbar.setVisibility(View.GONE);
        } else if (footerMode == NO_MODE) {
            mCurrentTimeMs = 0L;
            mTotalTimeMs = 0L;
            updateCounter();
            mFooterCurrentTimeTextView.setVisibility(View.VISIBLE);
            mFooterStateText.setVisibility(View.GONE);
            mFooterTotalTimeTextView.setVisibility(View.VISIBLE);
            mPlayPauseButton.setVisibility(View.INVISIBLE);
            mSeekbar.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Ticks are relative to video. e.g. 1000L tick is the first second of the video. NOT epoch
     * timestamps.
     */
    public void setTriggerTicks(List<Long> timestampMsList, List<String> triggerNames) {
        if (mSeekbar != null && mSeekbar instanceof RecordingPlayerSeekbar slider) {
            slider.setTickPositions(timestampMsList);
        }

        Long startTimeStamp =
                mDashcamViewModel.getPlaybackState().getStartTimeStamp();

        if (mSeekbar instanceof RecordingPlayerSeekbar slider) {
            slider.setOnTickProximityListener(new RecordingPlayerSeekbar.OnTickProximityListener() {
                @Override
                public void onNearTick(int tickIndex, float tickPosition, float distance) {
                    showSnackbar(triggerNames.get(tickIndex),
                            startTimeStamp + timestampMsList.get(tickIndex));
                }

                @Override
                public void onLeaveTick(int tickIndex, float tickPosition, float distance,
                        int totalNearBy) {
                    if (totalNearBy == 0) {
                        hideSnackbar();
                    }
                }
            });
        }
    }

    private void showSnackbar(String triggerName, long timeStampMs) {
        String message = mContent.getContext()
                .getString(R.string.snackbar_trigger_string, triggerName);

        if (mSnackBar != null && mIsSnackbarShowing) {
            mSnackBar.setText(message);
            return;
        }

        mSnackBar = Snackbar.make(mContent, message, Snackbar.LENGTH_INDEFINITE)
                .setText(message)
                .setTextColor(mContent.getResources().getColor(R.color.inverse_surface, null))
                .setAnchorView(R.id.footer_seek_bar)
                .setBackgroundTint(ContextCompat.getColor(mContent.getContext(),
                        R.color.surface_container));

        TextView textView = mSnackBar.getView().findViewById(
                com.google.android.material.R.id.snackbar_text);
        textView.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        textView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) textView.getLayoutParams();
        params.width = LinearLayout.LayoutParams.MATCH_PARENT;
        textView.setLayoutParams(params);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                mContent.getResources().getDimensionPixelSize(R.dimen.text_header_small));

        mSnackBar.addCallback(new Snackbar.Callback() {
            @Override
            public void onShown(Snackbar sb) {
                super.onShown(sb);
                mIsSnackbarShowing = true;
            }

            @Override
            public void onDismissed(Snackbar transientBottomBar, int event) {
                super.onDismissed(transientBottomBar, event);
                mIsSnackbarShowing = false;
            }
        });

        mSnackBar.show();
    }

    private void hideSnackbar() {
        if (mSnackBar != null) {
            mSnackBar.dismiss();
            mSnackBar = null;
            mIsSnackbarShowing = false;
        }
    }

    private void onStateChanged(RecordingState recordingState) {
        if (mMode != LIVE_MODE) return;
        String stateString = "";

        // Only stop counting if no current state is recording
        List<RecordingState> states = mDashcamViewModel.getRecordingStates();
        boolean isRecording =
                states.stream().anyMatch(it -> it.getState() == RecordingState.STATE_RECORDING);

        switch (recordingState.getState()) {
            case RecordingState.STATE_READY -> {
                if (!isRecording) stopCounting();
                stateString = mContent.getContext().getString(R.string.label_state_recording_ready);
            }
            case RecordingState.STATE_RECORDING -> {
                stateString = mContent.getContext().getString(
                        R.string.label_state_recording_recording,
                        recordingState.getTrigger().getDescription());
                startCounting(recordingState);
            }
            case RecordingState.STATE_ERROR -> stateString =
                    mContent.getContext().getString(R.string.label_state_recording_error);
            case RecordingState.STATE_DELETE -> stateString =
                    mContent.getContext().getString(R.string.label_state_recording_deleted);
            case RecordingState.STATE_FINISHED -> {
                mContent.getContext().getString(R.string.label_state_recording_finished);
                if (!isRecording) stopCounting();
            }
            case RecordingState.STATE_UNAVAILABLE -> stateString =
                    mContent.getContext().getString(R.string.label_state_recording_unavailable);
            case RecordingState.STATE_ACCESSED -> stateString =
                    mContent.getContext().getString(R.string.label_state_recording_accessed);
            default -> {
                if (!isRecording) stopCounting();
            }
        }

        mFooterStateText.setText(stateString);
    }

    private void onPlaybackStateChanged(PlaybackState playbackState) {
        mTotalTimeMs = playbackState.getTotalTime();
        mCurrentTimeMs = playbackState.getCurrentTime();
        updateCounter();
        if (playbackState.getPlaybackMode() == PLAYING) {
            mPlayPauseButton.setImageResource(R.drawable.ic_pause);
        } else {
            mPlayPauseButton.setImageResource(R.drawable.ic_play);
        }
    }

    private void startCounting(RecordingState recordingState) {
        if (mIsCounting || mMode == RECORDING_VIEW) return;
        mHandler.removeCallbacks(mCounterRunnable);

        mIsCounting = true;
        mCurrentTimeMs = recordingState.getCurrRecordingLengthSeconds() * COUNT_TICK_TIME_MS;
        updateCounter();

        mCounterRunnable = new Runnable() {
            @Override
            public void run() {
                if (mIsCounting && mMode == LIVE_MODE) {
                    mCurrentTimeMs += COUNT_TICK_TIME_MS;
                    updateCounter();
                    mHandler.postDelayed(this, COUNT_TICK_TIME_MS);
                }
            }
        };

        mHandler.postDelayed(mCounterRunnable, COUNT_TICK_TIME_MS);
    }

    private void stopCounting() {
        mIsCounting = false;
        if (mCounterRunnable != null) {
            mHandler.removeCallbacks(mCounterRunnable);
            mCounterRunnable = null;
        }

        mCurrentTimeMs = 0;
        updateCounter();
    }

    private void updateCounter() {
        // Update the current time text
        long currentMinutes = (mCurrentTimeMs / 1000L) / 60;
        long currentSeconds = (mCurrentTimeMs / 1000L) % 60;
        String formattedCurrentTime = String.format(Locale.getDefault(), "%02d:%02d",
                currentMinutes, currentSeconds);
        if (mFooterCurrentTimeTextView != null) {
            mFooterCurrentTimeTextView.setText(formattedCurrentTime);
        }

        // Update the total time text
        long totalMinutes = (mTotalTimeMs / 1000L) / 60;
        long totalSeconds = (mTotalTimeMs / 1000L) % 60;
        String formattedTotalTime = String.format(Locale.getDefault(), "/ %02d:%02d", totalMinutes,
                totalSeconds);
        if (mFooterTotalTimeTextView != null
                && mFooterTotalTimeTextView.getVisibility() == View.VISIBLE) {
            mFooterTotalTimeTextView.setText(formattedTotalTime);
        }

        // Update the SeekBar progress
        if (mTotalTimeMs > 0 && !mIsSeeking) {
            mSeekbar.setMin(0);
            mSeekbar.setMax(Math.toIntExact(mTotalTimeMs));
            mSeekbar.setProgress(Math.toIntExact(Math.min(mCurrentTimeMs, mTotalTimeMs)));
        }
    }
}
