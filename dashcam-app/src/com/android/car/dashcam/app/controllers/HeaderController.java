/*
 * Copyright 2025 The Android Open Source Project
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

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.ColorRes;
import androidx.annotation.LayoutRes;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;

import com.google.android.material.button.MaterialButton;

public class HeaderController extends Controller {

    /** Header nav button listener */
    public interface HeaderNavButtonCallback {
        /** Callback when the nav button is clicked */
        void onNavButtonClicked();
    }
    private final MaterialButton mStartHeaderButton;
    private final MaterialButton mEndHeaderButton;
    private HeaderNavButtonCallback mStartHeaderButtonCallback;
    private HeaderNavButtonCallback mEndHeaderButtonCallback;
    private final ViewGroup mHeaderContent;

    public HeaderController(ViewGroup container,
            DashcamViewModel mDashcamViewModel,
            LifecycleOwner lifecycleOwner) {
        super(container,
                LayoutInflater.from(container.getContext())
                        .inflate(R.layout.header_layout, container, false),
                mDashcamViewModel, lifecycleOwner);

        mStartHeaderButton = mContent.findViewById(R.id.header_nav_button_start);
        mEndHeaderButton = mContent.findViewById(R.id.header_nav_button_end);

        mHeaderContent = mContent.findViewById(R.id.header_content);
    }

    @Override
    public void setVisibility(int visibility) {
        mContent.setVisibility(visibility);
    }

    @Override
    public void setup() {
        mStartHeaderButton.setOnClickListener(
                (v) -> mStartHeaderButtonCallback.onNavButtonClicked());
        mEndHeaderButton.setOnClickListener((v) -> mEndHeaderButtonCallback.onNavButtonClicked());
    }

    @Override
    public void cleanup() {

    }

    public void setStartHeaderNavButtonCallback(HeaderNavButtonCallback headerNavButtonCallback) {
        mStartHeaderButtonCallback = headerNavButtonCallback;
    }

    /** Sets Icon and Text for the nav button */
    @SuppressLint("ResourceType")
    public void setStartHeaderNavIconAndText(@ColorRes int backgroundTint, Drawable icon,
            @ColorRes int iconTint, String text, @ColorRes int textTint) {
        Context context = mStartHeaderButton.getContext();

        if (icon == null && text == null) {
            mStartHeaderButton.setVisibility(View.INVISIBLE);
        } else {
            mStartHeaderButton.setVisibility(View.VISIBLE);
        }

        if (text == null) {
            mStartHeaderButton.setIconPadding(0);
        } else {
            int padding = context.getResources().getDimensionPixelSize(
                    R.dimen.header_nav_button_padding);
            mStartHeaderButton.setIconPadding(padding);
        }

        mStartHeaderButton.setIcon(icon);
        mStartHeaderButton.setText(text);

        if (backgroundTint > 0) {
            mStartHeaderButton.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(context, backgroundTint)));
        }
        if (iconTint > 0) {
            mStartHeaderButton.setIconTint(
                    ColorStateList.valueOf(ContextCompat.getColor(context, iconTint)));
        }
        if (textTint > 0) {
            mStartHeaderButton.setTextColor(
                    ContextCompat.getColor(context, textTint));
        }
    }

    public void setEndHeaderNavButtonCallback(HeaderNavButtonCallback headerNavButtonCallback) {
        mEndHeaderButtonCallback = headerNavButtonCallback;
    }

    /** Sets Icon and Text for the nav button */
    @SuppressLint("ResourceType")
    public void setEndHeaderNavIconAndText(@ColorRes int backgroundTint, Drawable icon,
            @ColorRes int iconTint, String text, @ColorRes int textTint) {
        Context context = mEndHeaderButton.getContext();

        if (icon == null && text == null) {
            mEndHeaderButton.setVisibility(View.INVISIBLE);
        } else {
            mEndHeaderButton.setVisibility(View.VISIBLE);
        }

        if (text == null) {
            mEndHeaderButton.setIconPadding(0);
        } else {
            int padding = context.getResources().getDimensionPixelSize(
                    R.dimen.header_nav_button_padding);
            mEndHeaderButton.setIconPadding(padding);
        }

        mEndHeaderButton.setIcon(icon);
        mEndHeaderButton.setText(text);

        if (backgroundTint > 0) {
            mEndHeaderButton.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(context, backgroundTint)));
        }
        if (iconTint > 0) {
            mEndHeaderButton.setIconTint(
                    ColorStateList.valueOf(ContextCompat.getColor(context, iconTint)));
        }
        if (textTint > 0) mEndHeaderButton.setTextColor(ContextCompat.getColor(context, textTint));
    }

    /** Sets the content of the header */
    public void setHeaderContent(@LayoutRes int layoutResource) {
        mHeaderContent.removeAllViews();
        LayoutInflater.from(mHeaderContent.getContext())
                .inflate(layoutResource, mHeaderContent);
    }

    /** Returns the header content view */
    public View getHeaderView() {
        return mHeaderContent;
    }
}
