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

package com.android.car.dashcam.app.widgets;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.android.car.dashcam.app.R;


import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class RecordingPlayerSeekbar extends androidx.appcompat.widget.AppCompatSeekBar {

    private final Paint mTickPaint = new Paint();
    private final Paint mTickSecondaryPaint = new Paint();
    private List<Long> mTickMarks = new ArrayList<>();
    private int mTickShape = 1; // 0 for line, 1 for circle
    private float mTickRadius = 2; // Default radius for circle
    private float mTickSecondaryRadius = 1; // Default radius for circle
    private float mTickSize = 3; // Default size for line
    private float mTickSecondarySize = 1;
    private OnTickProximityListener mOnTickProximityListener;
    private float mProximityThreshold = 0.03f; // Default threshold (3% of slider width)
    private final Set<Integer> mNearTickIndices = new HashSet<>();
    private OnSeekBarChangeListener mWrappedListener;

    /**
     * Callback interface for listening to tick proximity events.
     */
    public interface OnTickProximityListener {
        /**
         * Called when the thumb is within a certain proximity to a tick mark.
         *
         * @param tickIndex    The index of the closest tick mark in the mTickMarks list.
         * @param tickPosition The actual position (0.0 to 1.0) of the tick mark.
         * @param distance     The distance from the thumb to the tick mark.
         */
        void onNearTick(int tickIndex, float tickPosition, float distance);

        /**
         * Called when the thumb is leaving a tick mark.
         *
         * @param tickIndex    The index of the closest tick mark in the mTickMarks list.
         * @param tickPosition The actual position (0.0 to 1.0) of the tick mark.
         * @param distance     The distance from the thumb to the tick mark.
         * @param totalNear    How many are still in der nahe.
         */
        void onLeaveTick(int tickIndex, float tickPosition, float distance, int totalNear);
    }

    public RecordingPlayerSeekbar(Context context) {
        super(context);
        init(null);
    }

    public RecordingPlayerSeekbar(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(attrs);
    }

    public RecordingPlayerSeekbar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(attrs);
    }

    private void init(AttributeSet attrs) {
        mTickPaint.setStyle(Paint.Style.FILL_AND_STROKE);
        mTickPaint.setAntiAlias(true);
        mTickSecondaryPaint.setStyle(Paint.Style.FILL_AND_STROKE);
        mTickSecondaryPaint.setAntiAlias(true);

        // Initialize default values
        int tickColor = ContextCompat.getColor(getContext(), R.color.default_tick_color);
        int tickSecondaryColor = ContextCompat.getColor(getContext(),
                R.color.default_tick_secondary_color);
        mTickShape = 1; // Default to circle
        mTickRadius = 5;
        mTickSecondaryRadius = 3;
        mTickSize = 5;

        // Retrieve the style reference from the theme attribute
        TypedArray themeAttrs = getContext().obtainStyledAttributes(
                new int[]{R.attr.recordingPlayerSliderTickStyle});
        int tickStyleResId = themeAttrs.getResourceId(0, 0);
        themeAttrs.recycle();

        if (attrs != null) {
            // First, get attributes defined in the XML layout definition
            TypedArray a = getContext().obtainStyledAttributes(attrs,
                    R.styleable.RecordingPlayerSlider);

            // Get the tick shape, radius, and size from XML attributes, if set
            mTickShape = a.getInt(R.styleable.RecordingPlayerSlider_tickShape, mTickShape);
            mTickRadius = a.getDimension(R.styleable.RecordingPlayerSlider_tickRadius, mTickRadius);
            mTickSecondaryRadius = a.getDimension(
                    R.styleable.RecordingPlayerSlider_tickSecondaryRadius, mTickSecondaryRadius);
            mTickSize = a.getDimension(R.styleable.RecordingPlayerSlider_tickSize, mTickSize);
            mTickSecondarySize = a.getDimension(R.styleable.RecordingPlayerSlider_tickSecondarySize,
                    mTickSecondarySize);
            tickColor = a.getColor(R.styleable.RecordingPlayerSlider_sliderTickColor, tickColor);
            tickSecondaryColor = a.getColor(
                    R.styleable.RecordingPlayerSlider_sliderTickSecondaryColor, tickSecondaryColor);

            // Check if sliderTickColor is set in the theme and use it if tickColor is not set in
            // XML
            if (a.peekValue(R.styleable.RecordingPlayerSlider_sliderTickColor) == null
                    && tickStyleResId != 0) {
                int[] themeAttrsArray = new int[]{R.attr.sliderTickColor};
                TypedArray themeTypedArray = getContext().obtainStyledAttributes(attrs,
                        themeAttrsArray);
                try {
                    int themeTickColor = themeTypedArray.getColor(0, tickColor);
                    if (themeTickColor != 0) {
                        tickColor = themeTickColor;
                    }
                } finally {
                    themeTypedArray.recycle();
                }
            }

            // Check if sliderTickColor is set in the theme and use it if tickColor is not set in
            // XML
            if (a.peekValue(R.styleable.RecordingPlayerSlider_sliderTickSecondaryColor) == null
                    && tickStyleResId != 0) {
                int[] themeAttrsArray = new int[]{R.attr.sliderTickColor};
                TypedArray themeTypedArray = getContext().obtainStyledAttributes(attrs,
                        themeAttrsArray);
                try {
                    int themeTickColor = themeTypedArray.getColor(0, tickSecondaryColor);
                    if (themeTickColor != 0) {
                        tickSecondaryColor = themeTickColor;
                    }
                } finally {
                    themeTypedArray.recycle();
                }
            }

            // Check if tickShape is set in the theme and use it if not set in XML
            if (a.peekValue(R.styleable.RecordingPlayerSlider_tickShape) == null
                    && tickStyleResId != 0) {
                int[] themeAttrsArray = new int[]{R.attr.tickShape};
                TypedArray themeTypedArray = getContext().obtainStyledAttributes(attrs,
                        themeAttrsArray);
                try {
                    mTickShape = themeTypedArray.getInt(0, mTickShape);
                } finally {
                    themeTypedArray.recycle();
                }
            }


            // Check if tickRadius is set in the theme and use it if not set in XML
            if (a.peekValue(R.styleable.RecordingPlayerSlider_tickRadius) == null) {
                int[] themeAttrsArray = new int[]{R.attr.tickRadius};
                TypedArray themeTypedArray = getContext().obtainStyledAttributes(attrs,
                        themeAttrsArray);
                try {
                    mTickRadius = themeTypedArray.getDimension(0, mTickRadius);
                } finally {
                    themeTypedArray.recycle();
                }
            }

            // Check if tickRadius is set in the theme and use it if not set in XML
            if (a.peekValue(R.styleable.RecordingPlayerSlider_tickSecondaryRadius) == null) {
                int[] themeAttrsArray = new int[]{R.attr.tickRadius};
                TypedArray themeTypedArray = getContext().obtainStyledAttributes(attrs,
                        themeAttrsArray);
                try {
                    mTickSecondaryRadius = themeTypedArray.getDimension(0, mTickSecondaryRadius);
                } finally {
                    themeTypedArray.recycle();
                }
            }

            // Check if tickSize is set in the theme and use it if not set in XML
            if (a.peekValue(R.styleable.RecordingPlayerSlider_tickSize) == null
                    && tickStyleResId != 0) {
                int[] themeAttrsArray = new int[]{R.attr.tickSize};
                TypedArray themeTypedArray = getContext().obtainStyledAttributes(attrs,
                        themeAttrsArray);
                try {
                    mTickSize = themeTypedArray.getDimension(0, mTickSize);
                } finally {
                    themeTypedArray.recycle();
                }
            }

            // Check if tickSize is set in the theme and use it if not set in XML
            if (a.peekValue(R.styleable.RecordingPlayerSlider_tickSecondarySize) == null
                    && tickStyleResId != 0) {
                int[] themeAttrsArray = new int[]{R.attr.tickSecondarySize};
                TypedArray themeTypedArray = getContext().obtainStyledAttributes(attrs,
                        themeAttrsArray);
                try {
                    mTickSecondarySize = themeTypedArray.getDimension(0, mTickSecondarySize);
                } finally {
                    themeTypedArray.recycle();
                }
            }

            a.recycle(); // Make sure to recycle this

            // Set the tick color and stroke width
            mTickPaint.setColor(tickColor);
            mTickPaint.setStrokeWidth(mTickSize);
            mTickSecondaryPaint.setColor(tickSecondaryColor);
            mTickSecondaryPaint.setStrokeWidth(mTickSecondarySize);
        }

        super.setOnSeekBarChangeListener(new OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                checkTickProximity();
                if (mWrappedListener != null) {
                    mWrappedListener.onProgressChanged(seekBar, progress, fromUser);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                if (mWrappedListener != null) {
                    mWrappedListener.onStartTrackingTouch(seekBar);
                }
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                if (mWrappedListener != null) {
                    mWrappedListener.onStopTrackingTouch(seekBar);
                }
            }
        });
    }

    @Override
    public void setOnSeekBarChangeListener(OnSeekBarChangeListener listener) {
        this.mWrappedListener = listener;
    }

    /** Sets the tick position, between valueFrom and ValueTo */
    public void setTickPositions(List<Long> positions) {
        mTickMarks = positions;
        invalidate();
    }

    private void checkTickProximity() {
        if (mOnTickProximityListener != null && mTickMarks != null) {
            float currentValue = getProgress();
            float offset;
            if (mTickShape == 0) {
                offset = mTickSize;
            } else {
                offset = mTickRadius;
            }
            float deltaNeeded = mProximityThreshold * getMax();

            for (int i = 0; i < mTickMarks.size(); i++) {
                float tickPosition = mTickMarks.get(i)
                        - (offset * 2); // TODO: Include thumbsize here. 
                float distance = Math.abs(currentValue - tickPosition);
                if (distance < deltaNeeded) {
                    if (mNearTickIndices.add(i)) {
                        mOnTickProximityListener.onNearTick(i, tickPosition, distance);
                    }
                } else {
                    if (mNearTickIndices.contains(i)) {
                        mNearTickIndices.remove(i);
                        mOnTickProximityListener.onLeaveTick(i, tickPosition, distance,
                                mNearTickIndices.size());
                    }
                }
            }

            // If the thumb was near a tick and is now beyond the last tick
            if (currentValue >= getMax()) {
                mNearTickIndices.forEach(index ->
                        mOnTickProximityListener.onLeaveTick(index, mTickMarks.get(index),
                                currentValue, mNearTickIndices.size()));
                mNearTickIndices.clear();
            }
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (mTickMarks != null && !mTickMarks.isEmpty()) {
            float width = (float) (getWidth() - getPaddingLeft() - getPaddingRight());
            float xOffset = (float) getPaddingLeft();
            float height = (float) getHeight() / 2;

            for (Long tick : mTickMarks) {
                // Calculate the x position of the tick mark
                float tickPosition = (float) tick / getMax();
                float x = xOffset + (width * tickPosition);

                if (mTickShape == 0) { // Line
                    canvas.drawLine(
                            x - (mTickSize / 2), height - (mTickSize / 2),
                            x + (mTickSize / 2), height + (mTickSize / 2), mTickPaint);
                    canvas.drawLine(
                            x - (mTickSecondarySize / 2),
                            height - (mTickSecondarySize / 2),
                            x + (mTickSecondarySize / 2),
                            height + (mTickSecondarySize / 2), mTickSecondaryPaint);
                } else { // Circle
                    canvas.drawCircle(x, height, mTickRadius, mTickPaint);
                    canvas.drawCircle(x, height, mTickSecondaryRadius, mTickSecondaryPaint);
                }
            }
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed) {
            invalidate();
        }
    }

    /**
     * Sets the listener for tick proximity events.
     *
     * @param listener The listener.
     */
    public void setOnTickProximityListener(OnTickProximityListener listener) {
        mOnTickProximityListener = listener;
    }

    /**
     * Sets the proximity threshold for triggering the callback.
     *
     * @param threshold The threshold (a value between 0.0 and 1.0).
     */
    public void setProximityThreshold(float threshold) {
        mProximityThreshold = threshold;
    }

    /** Clears ticks */
    public void clearState() {
        mTickMarks = new ArrayList<>();
        mNearTickIndices.clear();
    }
}
