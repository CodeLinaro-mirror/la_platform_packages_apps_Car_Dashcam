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
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.IdRes;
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
    public void saveInstanceState(@NonNull Bundle outState) {
    }

    /** Restore instance state */
    public void restoreInstanceState(@NonNull Bundle inState) {
    }

    /**
     * Show a snackbar with the given string resource.
     *
     * @param anchor The view to anchor the snackbar to, snackbar will be shown above.
     * @param stringRes The string resource to display in the snackbar.
     * @param args The arguments to pass to the string resource.
     */
    void showToast(@IdRes int anchor, @StringRes int stringRes, String... args) {
        String text = mContent.getContext().getString(stringRes, (Object[]) args);
        Snackbar snackBar = Snackbar.make(mContent, text, Snackbar.LENGTH_SHORT).setTextColor(
                ContextCompat.getColor(mContent.getContext(), R.color.inverse_surface))
                .setAnchorView(anchor).setBackgroundTint(
                ContextCompat.getColor(mContent.getContext(), R.color.surface_container));
        TextView textView = snackBar.getView().findViewById(
                com.google.android.material.R.id.snackbar_text);
        textView.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        textView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) textView.getLayoutParams();
        params.width = LinearLayout.LayoutParams.MATCH_PARENT;
        textView.setLayoutParams(params);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                mContent.getContext().getResources().getDimensionPixelSize(
                        R.dimen.text_header_small));
        snackBar.show();

    }
}
