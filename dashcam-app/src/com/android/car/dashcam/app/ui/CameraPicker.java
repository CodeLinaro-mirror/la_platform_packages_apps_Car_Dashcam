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

package com.android.car.dashcam.app.ui;

import android.view.View;
import android.widget.AdapterView;
import android.widget.Spinner;

import com.android.car.dashcam.app.adapters.CameraSpinnerAdapter;
import com.android.car.dashcam.source.frame.CameraDescription;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Camera Picker UI */
public class CameraPicker {

    /** Callback for camera picker */
    public interface CameraPickerCallback {
        /** Called when camera picked */
        void onCameraSelected(CameraDescription cameraDescription);
    }

    /** Creates a camera picker */
    public static void createCameraPicker(Spinner spinner, List<CameraDescription> cameras,
            CameraPickerCallback callback) {

        List<String> cameraNames =
                cameras.stream()
                        .map(CameraDescription::getName)
                        .collect(Collectors.toCollection(ArrayList::new));

        CameraSpinnerAdapter mCameraSpinnerAdapter = new CameraSpinnerAdapter(spinner.getContext(),
                cameraNames);
        spinner.setAdapter(mCameraSpinnerAdapter);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                callback.onCameraSelected(cameras.get(position));
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                callback.onCameraSelected(null);
            }
        });
    }

}
