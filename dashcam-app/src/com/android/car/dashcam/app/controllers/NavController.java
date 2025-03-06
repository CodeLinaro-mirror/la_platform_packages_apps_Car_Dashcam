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

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.viewmodels.DashcamViewModel;

import java.util.Stack;

public class NavController extends Controller {

    private static final String TAG = NavController.class.getSimpleName();
    private static final String NAV_STATE_KEY = "nav_state";
    private final Stack<Integer> mNavStack = new Stack<>();
    private @NavState int mCurrentNavState = NO_VIEW;
    private NavStateListener mNavStateListener;

    public static final int NO_VIEW = 0;
    public static final int LIVE_VIEW = 1;
    public static final int RECORDINGS_VIEW = 2;
    public static final int SETTINGS_VIEW = 3;

    @IntDef(value = {NO_VIEW, LIVE_VIEW, RECORDINGS_VIEW, SETTINGS_VIEW})
    public @interface NavState { }

    public interface NavStateListener {
        /** Callback when a navigation item is clicked */
        void onNavItemClicked(@NavState int navState);
    }

    public NavController(ViewGroup container,
            DashcamViewModel mDashcamViewModel,
            LifecycleOwner lifecycleOwner) {
        super(container, LayoutInflater.from(container.getContext())
                        .inflate(R.layout.nav_bar, container, false),
                mDashcamViewModel, lifecycleOwner);
    }

    /** Sets the navigation state listener */
    public void setNavStateListener(NavStateListener navStateListener) {
        this.mNavStateListener = navStateListener;
    }

    @Override
    public void setVisibility(int visibility) {
        mContent.setVisibility(visibility);
    }

    @Override
    public void setup() {
        if (mContainer == null) {
            Log.e(TAG, "mContainer is null in setup()");
            return;
        }

        setupCustomNavBar();
    }

    @Override
    public void cleanup() {

    }

    @Override
    public void restoreInstanceState(Bundle inState) {
        if (inState != null) {
            mCurrentNavState = inState.getInt(NAV_STATE_KEY, NO_VIEW);
        } else {
            mCurrentNavState = NO_VIEW;
        }

        updateUIForSelectedNavItem();
    }

    @Override
    public void saveInstanceState(Bundle outState) {
        super.saveInstanceState(outState);
        if (outState != null) {
            outState.putInt(NAV_STATE_KEY, mCurrentNavState);
        }
    }

    /** Sets the Navigation state */
    public void setNavState(@NavState int viewState) {
        mNavStack.push(mCurrentNavState);
        mCurrentNavState = viewState;
        updateUIForSelectedNavItem();
        mNavStateListener.onNavItemClicked(viewState);
    }

    /** Sets state to previous state if possible, returns true if previous state was set */
    public boolean setPreviousNavState() {
        boolean hasPrevState = !mNavStack.isEmpty();

        mCurrentNavState = mNavStack.isEmpty() ? LIVE_VIEW : mNavStack.pop();
        updateUIForSelectedNavItem();
        mNavStateListener.onNavItemClicked(mCurrentNavState);

        return hasPrevState;
    }

    private void setupCustomNavBar() {
        if (mContainer == null) {
            Log.e(TAG, "mContainer is null in setupCustomNavBar()");
            return;
        }

        mContainer.findViewById(R.id.nav_live_container).setOnClickListener(
                v -> setNavState(LIVE_VIEW));
        mContainer.findViewById(R.id.nav_recordings_container).setOnClickListener(
                v -> setNavState(RECORDINGS_VIEW));
        mContainer.findViewById(R.id.nav_settings_container).setOnClickListener(
                v -> setNavState(SETTINGS_VIEW));
    }

    @SuppressLint("NonConstantResourceId")
    private void updateUIForSelectedNavItem() {
        switch (mCurrentNavState) {
            case LIVE_VIEW:
                setNavigationItemActive(mContainer.findViewById(R.id.nav_live_container), true);
                setNavigationItemActive(mContainer.findViewById(R.id.nav_recordings_container),
                        false);
                setNavigationItemActive(mContainer.findViewById(R.id.nav_settings_container),
                        false);
                break;
            case RECORDINGS_VIEW:
                setNavigationItemActive(mContainer.findViewById(R.id.nav_live_container), false);
                setNavigationItemActive(mContainer.findViewById(R.id.nav_recordings_container),
                        true);
                setNavigationItemActive(mContainer.findViewById(R.id.nav_settings_container),
                        false);
                break;
            case SETTINGS_VIEW:
                setNavigationItemActive(mContainer.findViewById(R.id.nav_live_container), false);
                setNavigationItemActive(mContainer.findViewById(R.id.nav_recordings_container),
                        false);
                setNavigationItemActive(mContainer.findViewById(R.id.nav_settings_container), true);
                break;
            default:
                setNavigationItemActive(mContainer.findViewById(R.id.nav_live_container), false);
                setNavigationItemActive(mContainer.findViewById(R.id.nav_recordings_container),
                        false);
                setNavigationItemActive(mContainer.findViewById(R.id.nav_settings_container),
                        false);
        }
    }

    private void setNavigationItemActive(View item, boolean isActive) {
        ImageView icon = null;
        TextView text = null;
        CardView card = null;

        // Find the icon, text view, and CardView
        if (item == null) {
            Log.w(TAG, "Navigation item null");
        } else if (item.getId() == R.id.nav_live_container) {
            card = (CardView) item;
            icon = item.findViewById(R.id.nav_live_icon);
            text = item.findViewById(R.id.nav_live_text);
        } else if (item.getId() == R.id.nav_recordings_container) {
            card = (CardView) item;
            icon = item.findViewById(R.id.nav_recordings_icon);
            text = item.findViewById(R.id.nav_recordings_text);
        } else if (item.getId() == R.id.nav_settings_container) {
            card = (CardView) item;
            icon = item.findViewById(R.id.nav_settings_icon);
            text = item.findViewById(R.id.nav_settings_text);
        }

        if (icon != null) {
            icon.setColorFilter(ContextCompat.getColor(mContainer.getContext(),
                    isActive ? R.color.nav_item_icon_active : R.color.nav_item_icon_inactive));
        }

        if (text != null) {
            text.setTextColor(ContextCompat.getColor(mContainer.getContext(),
                    isActive ? R.color.nav_text_active : R.color.nav_text_inactive));
        }

        if (card != null) {
            card.setCardBackgroundColor(ContextCompat.getColor(mContainer.getContext(),
                    isActive ? R.color.nav_item_background_active
                            : R.color.nav_item_background_inactive));
        }
    }
}
