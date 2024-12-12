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
import static com.android.car.dashcam.app.controllers.FooterController.FooterMode.RECORDING_VIEW;
import static com.android.car.dashcam.app.player.PlaybackState.PlaybackMode.PLAYING;

import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.lifecycle.LifecycleOwner;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.player.PlaybackState;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;
import com.android.car.dashcam.app.widgets.RecordingPlayerSlider;
import com.android.car.dashcam.recording.RecordingState;

import com.google.android.material.slider.LabelFormatter;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public class FooterController extends Controller {

    public static final long COUNT_TICK_TIME_MS = 500L;

    @IntDef(value = {LIVE_MODE, RECORDING_VIEW})
    public @interface FooterMode {
        int LIVE_MODE = 0;
        int RECORDING_VIEW = 1;
    }

    private @FooterMode int mMode = LIVE_MODE;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private Runnable mCounterRunnable;
    private final TextView mFooterStateText;
    private final TextView mFooterCurrentTimeTextView;
    private final TextView mFooterTotalTimeTextView;
    private final ImageButton mPlayPauseButton;
    private PlaybackControl mPlaybackController;

    private final Slider mSlider;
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
        mSlider = mContent.findViewById(R.id.footer_seek_bar);

        mPlayPauseButton.setOnClickListener(v -> {
            if (mPlaybackController != null) {
                if (mDashcamViewModel.getPlaybackState().getPlaybackMode() == PLAYING) {
                    mPlaybackController.pausePlayback();
                } else {
                    mPlaybackController.resumePlayback();
                }
            }
        });

        mSlider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider slider) {
                mIsSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider slider) {
                if (mPlaybackController != null) {
                    mCurrentTimeMs = (long) slider.getValue();
                    mPlaybackController.seekTo(mCurrentTimeMs);
                    mIsSeeking = false;
                    updateCounter();
                }
            }
        });

        mSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (fromUser) {
                mCurrentTimeMs = (long) value;
                updateCounter();
            }
        });

        mSlider.setLabelFormatter(new LabelFormatter() {
            @NonNull
            @Override
            public String getFormattedValue(float value) {
                long timeMs = (long) value;
                long minutes = (timeMs / 1000L) / 60;
                long seconds = (timeMs / 1000L) % 60;

                return String.format(Locale.getDefault(), "%02d:%02d", minutes,
                        seconds);
            }
        });
    }

    @Override
    public void setVisibility(int visibility) {
        mContainer.setVisibility(visibility);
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
        if (mSlider instanceof RecordingPlayerSlider slider) {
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
            mSlider.setVisibility(View.VISIBLE);
        } else if (footerMode == LIVE_MODE) {
            mCurrentTimeMs = 0L;
            updateCounter();
            mFooterCurrentTimeTextView.setVisibility(View.VISIBLE);
            mFooterStateText.setVisibility(View.VISIBLE);
            mFooterTotalTimeTextView.setVisibility(View.GONE);
            mPlayPauseButton.setVisibility(View.GONE);
            mSlider.setVisibility(View.GONE);
        }
    }

    /**
     * Ticks are relative to video. e.g. 1000L tick is the first second of the video. NOT epoch
     * timestamps.
     */
    public void setTriggerTicks(List<Long> timestampMsList, List<String> triggerNames) {
        if (mSlider != null && mSlider instanceof RecordingPlayerSlider slider) {
            slider.setTickPositions(timestampMsList);
        }

        Long startTimeStamp =
                mDashcamViewModel.getPlaybackState().getStartTimeStamp();

        if (mSlider instanceof RecordingPlayerSlider slider) {
            slider.setOnTickProximityListener(new RecordingPlayerSlider.OnTickProximityListener() {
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
        View rootView = mContent.getRootView();
        if (rootView != null) {
            LocalDateTime startDateTime = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(timeStampMs),
                    ZoneId.systemDefault());

            // e.g., October 23
            String date = startDateTime.format(DateTimeFormatter.ofPattern("MMMM d"));
            // e.g., 9:46 AM
            String startTime = startDateTime.format(DateTimeFormatter.ofPattern("h:mm a"));
            String message = mContent.getContext()
                    .getString(R.string.snackbar_trigger_string, triggerName, date, startTime);

            if (mSnackBar != null && mIsSnackbarShowing) {
                mSnackBar.setText(message);
                return;
            }

            mSnackBar = Snackbar.make(mContent, message, Snackbar.LENGTH_INDEFINITE);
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
            mSnackBar.setText(message);
            mSnackBar.setTextColor(mContent.getResources().getColor(R.color.text_primary, null));
            mSnackBar.setAnchorView(mContent);
            mSnackBar.getView().findViewById(com.google.android.material.R.id.snackbar_text)
                    .setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            mSnackBar.show();
        }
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
            mSlider.setValueFrom(0);
            mSlider.setValueTo(mTotalTimeMs);
            mSlider.setValue(Math.min(mCurrentTimeMs, mTotalTimeMs));
        }
    }
}
