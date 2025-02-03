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

package com.android.car.dashcam.recording;

import android.os.IBinder;

/** Listens to result of a {@link RecordingRequest} */
public class RecordingRequestResultListener extends IRecordingRequestResultListener.Stub {
    /**
     * Result of a {@link RecordingRequest}.
     *
     * @param recording   The Recording if no errorStatus.
     * @param errorStatus if non-null than there is an error.
     */
    public void onResult(Recording recording, ErrorStatus errorStatus) {
    }

    @Override
    public IBinder asBinder() {
        return this;
    }
}
