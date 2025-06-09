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

package com.android.car.dashcam.source.frame;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

import androidx.annotation.IntDef;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * Frame callback for frame sources
 */
public class SensorFrameCallback extends ISensorFrameCallback.Stub {

    /** This is a default Stream event type. */
    public static final int FRAME_EVENT_NONE = 0;

    /** Stream event to notify a video stream has been started. */
    public static final int FRAME_EVENT_STREAM_STARTED = 1;

    /** Stream event to notify a video stream has been stopped. */
    public static final int FRAME_EVENT_STREAM_STOPPED = 2;

    /** Stream event to notify that a video stream is dropped. */
    public static final int FRAME_EVENT_FRAME_DROPPED = 3;

    /** Stream event occurs when a timer for a new frame's arrival is expired. */
    public static final int FRAME_EVENT_TIMEOUT = 4;

    /** Stream event occurs when a camera parameter is changed. */
    public static final int FRAME_EVENT_PARAMETER_CHANGED = 5;

    /** Stream event to notify the primary owner has been changed. */
    public static final int FRAME_EVENT_PRIMARY_OWNER_CHANGED = 6;

    /** Other Stream errors */
    public static final int FRAME_EVENT_OTHER_ERRORS = 7;
    /** Status to tell that a request is successfully processed. */
    public static final int ERROR_NONE = 0;
    /** Status to tell a requested service is not available. */
    public static final int ERROR_UNAVAILABLE = -1;
    /** Status to tell CarEvsService is busy to serve the privileged client. */
    public static final int ERROR_BUSY = -2;

    /** @hide */
    @IntDef(value = {FRAME_EVENT_NONE, FRAME_EVENT_STREAM_STARTED, FRAME_EVENT_STREAM_STOPPED,
            FRAME_EVENT_FRAME_DROPPED, FRAME_EVENT_TIMEOUT, FRAME_EVENT_PARAMETER_CHANGED,
            FRAME_EVENT_PRIMARY_OWNER_CHANGED, FRAME_EVENT_OTHER_ERRORS})
    @Retention(RetentionPolicy.SOURCE)
    public @interface FrameEvent {
    }

    /** @hide */
    @IntDef(value = {ERROR_NONE, ERROR_UNAVAILABLE, ERROR_BUSY})
    @Retention(RetentionPolicy.SOURCE)
    public @interface CarEvsError {
    }

    protected SensorFrameCallback(Parcel in) {
    }

    public SensorFrameCallback() {
    }

    /** Called upon a new stream event */
    @Override
    public void onStreamEvent(int event) throws RemoteException {
    }

    /** Called when a new frame arrives. Buffer MUST be in RGBA_8888 */
    @Override
    public void onNewFrame(SensorFrameDescriptor buffer) throws RemoteException {
    }

    @Override
    public IBinder asBinder() {
        return this;
    }
}
