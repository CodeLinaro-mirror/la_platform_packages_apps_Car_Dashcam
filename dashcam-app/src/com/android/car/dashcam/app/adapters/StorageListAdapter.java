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

import static com.android.car.dashcam.app.storage.StorageRepo.STORAGE_INTERNAL_ONLY;
import static com.android.car.dashcam.app.storage.StorageRepo.STORAGE_NONE_FOUND;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.app.storage.Storage;

import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

public class StorageListAdapter extends RecyclerView.Adapter<StorageListAdapter.StorageViewHolder> {

    public interface OnEjectClickListener {
        /** Callback when eject clicked */
        void onEjectClicked(Storage storage);
    }

    private List<Storage> mStorageList;
    private final OnEjectClickListener mEjectListener;

    public StorageListAdapter(List<Storage> storageList, OnEjectClickListener ejectListener) {
        mStorageList = storageList;
        this.mEjectListener = ejectListener;
    }

    @NonNull
    @Override
    public StorageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View itemView = LayoutInflater.from(parent.getContext()).inflate(
                R.layout.item_storage, parent, false);
        return new StorageViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull StorageViewHolder holder, int position) {
        Storage storage = mStorageList.get(position);
        holder.mStorageName.setText(storage.getName());
        holder.mStorageSpace.setText(
                holder.itemView.getContext().getString(R.string.settings_storage_space,
                        storage.getUsedSpace(), storage.getTotalSpace()));
        if (storage.getLastUsedMs() > STORAGE_NONE_FOUND) {
            SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",
                    Locale.getDefault());
            String lastUsed = dateFormat.format(storage.getLastUsedMs());
            holder.mLastUsed.setText(
                    holder.itemView.getContext().getString(R.string.settings_storage_last_used,
                            lastUsed));
        } else if (storage.getLastUsedMs() == STORAGE_NONE_FOUND){
            holder.mLastUsed.setText(holder.itemView.getContext().getString(
                    R.string.settings_storage_last_used_never));
        } else if (storage.getLastUsedMs() == STORAGE_INTERNAL_ONLY) {
            // Do nothing, we can't know when internal was last written to since it's private.
        }

        holder.mEjectButton.setOnClickListener(v -> {
            if (mEjectListener != null) {
                mEjectListener.onEjectClicked(storage);
            }
        });
    }

    @Override
    public int getItemCount() {
        return mStorageList.size();
    }

    /** Sets storage devices */
    @SuppressLint("NotifyDataSetChanged")
    public void setStorageDevices(List<Storage> storageDevices) {
        mStorageList = storageDevices;
        notifyDataSetChanged();
    }

    public static class StorageViewHolder extends RecyclerView.ViewHolder {
        public TextView mStorageName;
        public TextView mStorageSpace;
        public TextView mLastUsed;
        public MaterialButton mEjectButton;

        public StorageViewHolder(View itemView) {
            super(itemView);
            mStorageName = itemView.findViewById(R.id.storage_name);
            mStorageSpace = itemView.findViewById(R.id.storage_space);
            mLastUsed = itemView.findViewById(R.id.last_used);
            mEjectButton = itemView.findViewById(R.id.storage_eject_button);
        }
    }
}
