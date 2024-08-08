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

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.car.dashcam.app.R;
import com.android.car.dashcam.sink.data.TriggerDesc;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Adapter for triggers */
public class TriggerAdapter extends ArrayAdapter<TriggerDesc> {

    public TriggerAdapter(Context context, List<TriggerDesc> triggers) {
        super(context, 0, triggers);
    }

    @NonNull
    @Override
    public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
        TriggerDesc trigger = getItem(position);

        if (convertView == null) {
            convertView = LayoutInflater.from(parent.getContext()).inflate(
                    R.layout.trigger_list_item, parent, false);
        }

        TextView triggerNameTextView = convertView.findViewById(R.id.trigger_name_text_view);
        TextView triggerDetailsTextView = convertView.findViewById(R.id.trigger_details_text_view);

        triggerNameTextView.setText(trigger.getTriggerName());

        long minutes = TimeUnit.MILLISECONDS.toMinutes(trigger.getRecordingLength());
        long seconds = TimeUnit.MILLISECONDS.toSeconds(trigger.getRecordingLength())
                - TimeUnit.MINUTES.toSeconds(minutes);
        String triggerString = String.join(", ", trigger.getRecordingSensorNames());
        String formattedTime = String.format(Locale.getDefault(), "%d min, %d sec",
                minutes, seconds);
        String description = String.format("Sensor: %s Camera: %s Length: %s",
                trigger.getDescription(),  triggerString, formattedTime);
        triggerDetailsTextView.setText(description);

        return convertView;
    }
}
