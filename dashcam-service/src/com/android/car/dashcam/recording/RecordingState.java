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

import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.IntDef;
import androidx.annotation.Nullable;

import com.android.car.dashcam.sink.data.TriggerDesc;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * Global State of recording for a camera type. Used by UI to indicate recording state for a camera
 * type.
 */
public class RecordingState implements Parcelable {
    // No camera or external storage - don't show sysUI
    public static final int STATE_UNAVAILABLE = -1;
    // We have camera and external storage, show sysUI
    public static final int STATE_READY = 0;
    // Stream is being accessed, show privacy indicator
    public static final int STATE_ACCESSED = 1;
    // Show recording indicator in sysUI, and dashcam app
    public static final int STATE_RECORDING = 3;
    public static final int STATE_FINISHED = 4;
    public static final int STATE_DELETE = 5;
    public static final int STATE_ERROR = -2;
    // State is used by UI to indicate recording state.
    @IntDef(value = {STATE_UNAVAILABLE, STATE_ACCESSED, STATE_READY, STATE_RECORDING,
            STATE_FINISHED, STATE_DELETE, STATE_ERROR})
    @Retention(RetentionPolicy.SOURCE)
    public @interface State {
    }
    public static final String GLOBAL_CLIENT = "global_client";

    /** 0 indicated preroll recording. */
    @RecordingSession
    private long mSessionId;
    private long mGroupId;
    private int mCameraId;
    private long mCurrRecordingLength;
    //Latest trigger for recording.
    private TriggerDesc mTrigger;
    private @State int mState;
    private transient String mClientId = "GLOBAL_CLIENT";

    public RecordingState(@Nullable RecordingState previousState) {
        if (previousState == null) return;
        this.mSessionId = previousState.mSessionId;
        this.mCameraId = previousState.mCameraId;
        this.mCurrRecordingLength = previousState.mCurrRecordingLength;
        this.mTrigger = previousState.mTrigger;
        this.mState = previousState.mState;
        this.mGroupId = previousState.getGroupId();
    }

    public RecordingState(long sessionId, long groupId,  int cameraId, long currRecordingLength,
            TriggerDesc trigger, int state) {
        this.mSessionId = sessionId;
        this.mCameraId = cameraId;
        this.mCurrRecordingLength = currRecordingLength;
        this.mTrigger = trigger;
        this.mState = state;
        this.mGroupId = groupId;
    }

    private RecordingState(Parcel in) {
        mSessionId = in.readLong();
        mGroupId = in.readLong();
        mCameraId = in.readInt();
        mCurrRecordingLength = in.readLong();
        mTrigger = in.readParcelable(TriggerDesc.class.getClassLoader(), TriggerDesc.class);
        mState = in.readInt();
    }

    public static final Parcelable.Creator<RecordingState> CREATOR = new Parcelable.Creator<>() {
        @Override
        public RecordingState createFromParcel(Parcel in) {
            return new RecordingState(in);
        }

        @Override
        public RecordingState[] newArray(int size) {
            return new RecordingState[size];
        }
    };

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeLong(mSessionId);
        dest.writeLong(mGroupId);
        dest.writeInt(mCameraId);
        dest.writeLong(mCurrRecordingLength);
        dest.writeParcelable(mTrigger, flags);
        dest.writeInt(mState);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public long getSessionId() {
        return mSessionId;
    }

    public void setGroupId(long groupId) {
        mGroupId = groupId;
    }

    public long getGroupId() {
        return mGroupId;
    }

    public void setSessionId(long sessionId) {
        this.mSessionId = sessionId;
    }

    public int getCameraId() {
        return mCameraId;
    }

    public void setCameraId(int cameraId) {
        this.mCameraId = cameraId;
    }

    public long getCurrRecordingLength() {
        return mCurrRecordingLength;
    }

    public void setCurrRecordingLength(long currRecordingLength) {
        this.mCurrRecordingLength = currRecordingLength;
    }

    public TriggerDesc getTrigger() {
        return mTrigger;
    }

    public void setTrigger(TriggerDesc trigger) {
        this.mTrigger = trigger;
    }

    public int getState() {
        return mState;
    }
    public void setState(int state) {
        this.mState = state;
    }

    public String getClientId() {
        return mClientId;
    }

    public void setClientId(String clientId) {
        mClientId = clientId;
    }
}
