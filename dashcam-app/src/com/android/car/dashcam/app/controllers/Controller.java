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

package com.android.car.dashcam.app.controllers;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;

import com.google.android.material.snackbar.Snackbar;

/** Base controller */
public abstract class Controller {
    protected final ViewGroup mContainer;
    protected View mContent;
    protected final DashcamViewModel mDashcamViewModel;
    protected final LifecycleOwner mLifecycleOwner;

    public Controller(ViewGroup container, View content, DashcamViewModel mDashcamViewModel,
            LifecycleOwner lifecycleOwner) {
        this.mContainer = container;
        this.mContent = content;
        mContainer.addView(content);
        this.mDashcamViewModel = mDashcamViewModel;
        this.mLifecycleOwner = lifecycleOwner;
    }

    /** Sets visibility of controller */
    public abstract void setVisibility(int visibility);

    /** Tells controller to setup */
    public abstract void setup();

    /** Cleans up any resources such as cameras before closing */
    public abstract void cleanup();

    /** Saved instance state */
    public void saveInstanceState(@NonNull Bundle outState) {}

    /** Restore instance state */
    public void restoreInstanceState(@NonNull Bundle inState) {}

    void showToast(@StringRes int stringRes, String... args) {
        String text = mContent.getContext().getString(stringRes, (Object[]) args);
        Snackbar.make(mContainer, text, Snackbar.LENGTH_SHORT)
                .setTextColor(ContextCompat.getColor(mContainer.getContext(),
                        R.color.text_primary))
                .setBackgroundTint(ContextCompat.getColor(mContainer.getContext(),
                        R.color.surface_container))
                .setAnchorView(mContainer.getRootView())
                .show();
    }
}
