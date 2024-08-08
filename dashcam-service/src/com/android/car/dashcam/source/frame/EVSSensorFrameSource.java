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

import static com.android.car.dashcam.source.frame.SensorFrameCallback.FRAME_EVENT_OTHER_ERRORS;
import static com.android.car.dashcam.source.frame.SensorFrameCallback.FRAME_EVENT_STREAM_STOPPED;

import android.car.evs.CarEvsBufferDescriptor;
import android.car.evs.CarEvsManager;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.ReentrantLock;

/** Source for EVS Frames from a single EVS camera sensor */
public class EVSSensorFrameSource extends SensorFrameSource {

    private static final String TAG = "dash-EVSSensorFrameSource";
    private final CarEvsManager mCarEvsManager;
    private final Set<ISensorFrameCallback> mSensorFrameCallbacks =
            Collections.synchronizedSet(new HashSet<>());
    private final ExecutorService mCallbackExecutor = Executors.newFixedThreadPool(3);
    private final IBinder mToken;
    private final ReentrantLock mLock = new ReentrantLock(true);

    private final CarEvsManager.CarEvsStreamCallback mEvsFrameListener =
            new CarEvsManager.CarEvsStreamCallback() {
                @Override
                public void onStreamEvent(int event) {
                    mLock.lock();

                    Log.v(TAG, "EVSSensorFrameSource -> onStreamEvent: " + event);
                    if (event == FRAME_EVENT_OTHER_ERRORS || event == FRAME_EVENT_STREAM_STOPPED) {
                        mStatus = IDLE;
                    }
                    List<ISensorFrameCallback> callbacksToRemove =
                            Collections.synchronizedList(new ArrayList<>());
                    for (ISensorFrameCallback callback: mSensorFrameCallbacks) {
                        try {
                            callback.onStreamEvent(event);
                        } catch (RemoteException e) {
                            Log.e(TAG, "Error delivering event", e);
                            callbacksToRemove.add(callback);
                        }
                    }
                    mSensorFrameCallbacks.removeAll(callbacksToRemove);

                    mLock.unlock();
                }

                @Override
                public void onNewFrame(@NonNull CarEvsBufferDescriptor buffer) {
                    //Receiver of the frame must return to be closed.
                    mLock.lock();

                    ArrayList<ISensorFrameCallback> callbacksToRemove = new ArrayList<>();

                    //Clients to this callback should not unregister in response to a frame, we
                    // will get concurrent modification exceptions.
                    for (ISensorFrameCallback callback: mSensorFrameCallbacks) {
                        try {
                            callback.onNewFrame(SensorFrameDescriptor.fromEvsBuffDesc(buffer));
                        } catch (RemoteException e) {
                            Log.e(TAG, "Error delivering frame to callback", e);
                            callbacksToRemove.add(callback); // Mark the callback for removal
                        }
                    }

                    mSensorFrameCallbacks.removeAll(callbacksToRemove);
                    mLock.unlock();

                    //We made copies of all frames - so we can clean up the EVS now.
                    releaseFrameEVS(buffer);
                }
            };

    public EVSSensorFrameSource(CarEvsManager carEvsManager, long cameraId) {
        super(cameraId);
        this.mCarEvsManager = carEvsManager;
        mToken = this.mCarEvsManager.generateSessionToken();
    }

    @Override
    public void start() {
        if (this.mStatus == PLAYING) {
            return;
        }

        int status = mCarEvsManager.startVideoStream((int) this.mCameraType, mToken,
                mCallbackExecutor, this.mEvsFrameListener);

        Log.w(TAG, "EVSSensorFrameSource -> status: " + status);

        this.mStatus = status == 0 ? PLAYING : ERROR;
    }

    @Override
    public void stop() {
        if (this.mStatus != PLAYING) {
            return;
        }

        mCarEvsManager.stopVideoStream();
        this.mStatus = IDLE;
    }

    @Override
    public void addFrameCallback(ISensorFrameCallback callback) {
        mLock.lock();

        this.mSensorFrameCallbacks.add(callback);

        mLock.unlock();
    }

    @Override
    public void removeFrameCallback(ISensorFrameCallback callback) {
        mLock.lock();

        this.mSensorFrameCallbacks.remove(callback);

        mLock.unlock();
    }

    @Override
    public boolean inSinkAttached() {
        return !mSensorFrameCallbacks.isEmpty();
    }

    @Override
    public void releaseFrame(SensorFrameDescriptor frame) {
        frame.close();
    }

    @Override
    public int[] getResolution() {
        return new int[]{1920, 1080};
    }

    private void releaseFrameEVS(CarEvsBufferDescriptor frame) {
        if (frame == null) return;
        try {
            this.mCarEvsManager.returnFrameBuffer(frame);
        } catch (Exception e) {
            Log.e(TAG, "EVSSensorFrameSource -> releaseFrame exception!", e);
        }
    }

    private void releaseFrameEVS(SensorFrameDescriptor frame) {
        try {
            this.mCarEvsManager.returnFrameBuffer(frame.toEvsBuffDesc());
        } catch (Exception e) {
            Log.e(TAG, "EVSSensorFrameSource -> releaseFrame exception!", e);
        }
    }
}
