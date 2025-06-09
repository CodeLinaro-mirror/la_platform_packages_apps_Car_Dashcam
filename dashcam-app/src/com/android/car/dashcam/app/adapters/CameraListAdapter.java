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

package com.android.car.dashcam.app.adapters;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.SwitchCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.source.frame.CameraDescription;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CameraListAdapter extends RecyclerView.Adapter<CameraListAdapter.CameraViewHolder> {

    private List<CameraDescription> mCameraList;
    private List<CameraDescription> mEnabledCameras = new ArrayList<>();
    private final OnCameraToggleListener mListener;
    private final Map<String, CameraViewHolder> mCameraHolderMap = new HashMap<>();

    public interface OnCameraToggleListener {
        /** Toggle callback */
        void onCameraToggled(CameraDescription camera, boolean isEnabled);
    }

    public CameraListAdapter(List<CameraDescription> cameraList, OnCameraToggleListener listener) {
        mCameraList = cameraList;
        mListener = listener;
    }

    @NonNull
    @Override
    public CameraViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View itemView = LayoutInflater.from(parent.getContext()).inflate(
                R.layout.item_camera, parent, false);
        return new CameraViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull CameraViewHolder holder, int position) {
        CameraDescription camera = mCameraList.get(position);
        holder.mParent.setOnClickListener((v) -> holder.mCameraToggle.toggle());
        holder.mCameraName.setText(camera.getName());

        holder.mCameraToggle.setOnCheckedChangeListener(null);
        holder.mCameraToggle.setChecked(mEnabledCameras.contains(camera));
        mCameraHolderMap.put(camera.getSensorId(), holder);
        holder.mCameraToggle.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (mListener != null) {
                mListener.onCameraToggled(camera, isChecked);
            }
        });
    }

    @Override
    public int getItemCount() {
        return mCameraList.size();
    }

    /** Sets cameras */
    @SuppressLint("NotifyDataSetChanged")
    public void setCameras(List<CameraDescription> cameras) {
        mCameraList = cameras;
        notifyDataSetChanged();
    }

    /** Sets enabled cameras */
    @SuppressLint("NotifyDataSetChanged")
    public void setEnabledCameras(List<CameraDescription> enabledCameras) {
        this.mEnabledCameras = enabledCameras;
        notifyDataSetChanged();
    }

    /** Update camera enablement state */
    @SuppressLint("NotifyDataSetChanged")
    public void updateCameraEnabledState(CameraDescription camera, boolean isEnabled) {
        // Update the mEnabledCameras list
        if (isEnabled) {
            if (!this.mEnabledCameras.contains(camera)) {
                this.mEnabledCameras.add(camera);
            }
        } else {
            this.mEnabledCameras.remove(camera);
        }

        CameraViewHolder holder = mCameraHolderMap.get(camera.getSensorId());

        if (holder != null) {
            holder.mCameraToggle.setOnCheckedChangeListener(null);
            holder.mCameraToggle.setChecked(isEnabled);
            holder.mCameraToggle.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (mListener != null) {
                    mListener.onCameraToggled(camera, isChecked);
                }
            });
        }
    }

    public static class CameraViewHolder extends RecyclerView.ViewHolder {
        private final View mParent;
        public TextView mCameraName;
        public SwitchCompat mCameraToggle;

        public CameraViewHolder(View itemView) {
            super(itemView);
            mParent = itemView;
            mCameraName = itemView.findViewById(R.id.camera_name);
            mCameraToggle = itemView.findViewById(R.id.camera_toggle);
        }
    }
}
