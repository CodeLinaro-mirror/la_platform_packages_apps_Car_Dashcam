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

import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.HardwareBuffer;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteException;
import android.util.Log;
import android.util.Size;
import android.view.Surface;

import androidx.annotation.NonNull;

import com.android.car.dashcam.utils.FrameUtils;
import com.android.car.dashcam.utils.ThreadUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executor;

/** Source for Camera2 Frames from a single Camera2 sensor */
public class Camera2SensorFrameSource extends SensorFrameSource {

    public static final String TAG = Camera2SensorFrameSource.class.getSimpleName();
    private final Size mSize;
    private final CameraManager mCameraManager;
    private final Set<ISensorFrameCallback> mSensorFrameCallbacks =
            Collections.synchronizedSet(new HashSet<>());
    private CameraDevice mCameraDevice;
    private CameraCaptureSession mCaptureSession;
    private SurfaceTexture mSurfaceTexture; // To hold the SurfaceTexture
    private Surface mSurface; // Surface for the camera preview
    private HandlerThread mBackgroundThread;
    private Handler mBackgroundHandler;
    private int mFrameNumber = 0;
    private ImageReader mImageReader;
    private int mCameraIndex;
    private Executor mHandlerExecutor;

    Camera2SensorFrameSource(CameraManager cameraManager, long cameraId, Size size) {
        super(cameraId);
        this.mCameraManager = cameraManager;
        this.mSize = size;

        int[] decodedId = Camera2SensorFrameGroup.decodeId((int) cameraId);
        this.mCameraIndex = decodedId[Camera2SensorFrameGroup.CAMERA];


        mBackgroundThread = new HandlerThread("DashcamCamera2Background");
        mBackgroundThread.start();
        mBackgroundHandler = new Handler(mBackgroundThread.getLooper());
        mHandlerExecutor = ThreadUtils.getHandlerExecutor(mBackgroundHandler);
    }

    @Override
    public void start() {
        if (mStatus == PLAYING) {
            Log.w(TAG, "Start called, already playing");
        }

        mStatus = PLAYING;

        try {

            String cameraId = mCameraManager.getCameraIdList()[mCameraIndex];

            CameraCharacteristics characteristics = mCameraManager
                    .getCameraCharacteristics(cameraId);

            int[] supportedFormats = characteristics
                    .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    .getOutputFormats();

            int imageFormat = findCompatibleFormat(supportedFormats);

            mImageReader = ImageReader.newInstance(mSize.getWidth(), mSize.getHeight(),
                    imageFormat, 5);
            mSurface = mImageReader.getSurface();
            mImageReader.setOnImageAvailableListener(this::deliverNewFrame, mBackgroundHandler);

            Log.v(TAG, "mImageReader inited");

            if (cameraId == null) {
                this.mStatus = ERROR;
                return;
            }

            mCameraManager.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(@NonNull CameraDevice camera) {
                    mCameraDevice = camera;
                    createCaptureSession();
                }

                @Override
                public void onDisconnected(@NonNull CameraDevice camera) {
                    // Handle camera disconnection
                    Log.e(TAG, "Camera disconnected");
                    camera.close();
                    stop();
                }

                @Override
                public void onError(@NonNull CameraDevice camera, int error) {
                    // Handle camera error
                    Log.e(TAG, "Camera error: " + error);
                    camera.close();
                    mCameraDevice = null;
                    mStatus = ERROR;
                }
            }, mBackgroundHandler);
        } catch (CameraAccessException | SecurityException | IllegalStateException e) {
            mStatus = ERROR;
            Log.e(TAG, "Error opening camera", e);
        }
    }

    private int findCompatibleFormat(int[] supportedFormats) {
        for (int format : supportedFormats) {
            if (format == ImageFormat.FLEX_RGBA_8888) {
                return format;
            }
            if (format == ImageFormat.YUV_420_888) {
                return format;
            }
            if (format == ImageFormat.NV21) {
                return format;
            }
            if (format == ImageFormat.RGB_565) {
                return format;
            }
        }
        return ImageFormat.RAW_SENSOR;
    }


    @Override
    public void stop() {
        if (mStatus == IDLE) {
            Log.w(TAG, "stop called, already stopped");
        }

        mStatus = IDLE;

        // Stop the capture session and close the camera device
        if (mCaptureSession != null) {
            mCaptureSession.close();
            mCaptureSession = null;
        }
        if (mCameraDevice != null) {
            mCameraDevice.close();
            mCameraDevice = null;
        }

        // Close the ImageReader
        if (mImageReader != null) {
            mImageReader.close();
            mImageReader = null;
        }

        // Release the SurfaceTexture and Surface
        if (mSurfaceTexture != null) {
            mSurfaceTexture.release();
            mSurfaceTexture = null;
        }
        if (mSurface != null) {
            mSurface.release();
            mSurface = null;
        }

        // Quit the background thread
        if (mBackgroundThread != null) {
            mBackgroundThread.quitSafely();
            try {
                mBackgroundThread.join();
                mBackgroundThread = null;
                mBackgroundHandler = null;
            } catch (InterruptedException e) {
                Log.e(TAG, "Error stopping background thread", e);
                mStatus = ERROR;
            }
        }
    }

    @Override
    public void addFrameCallback(ISensorFrameCallback callback) {
        mSensorFrameCallbacks.add(callback);
    }

    @Override
    public void removeFrameCallback(ISensorFrameCallback callback) {
        mSensorFrameCallbacks.remove(callback);
    }

    @Override
    public void releaseFrame(SensorFrameDescriptor frame) {
        frame.close();
    }

    @Override
    public boolean inSinkAttached() {
        return !mSensorFrameCallbacks.isEmpty();
    }

    @Override
    public int[] getResolution() {
        return new int[]{1920, 1080};
    }

    // Method to deliver new frames to callbacks
    private void deliverNewFrame(ImageReader reader) {
        Image image = reader.acquireLatestImage();

        if (image == null) {
            Log.e(TAG, "Failed to acquire Image from ImageReader");
            return;
        }

        HardwareBuffer buffer = image.getHardwareBuffer();

        if (buffer == null) {
            image.close();
            return;
        }

        int imageFormat = image.getFormat();

        // Check if color conversion is needed
        if (imageFormat != ImageFormat.FLEX_RGBA_8888) {
            // Create a new HardwareBuffer for RGBA output
            HardwareBuffer rgbaBuffer = HardwareBuffer.create(
                    buffer.getWidth(), buffer.getHeight(),
                    HardwareBuffer.RGBA_8888, 1,
                    HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_CPU_WRITE_OFTEN
            );

            if (rgbaBuffer == null) {
                Log.e(TAG, "Failed to create RGBA HardwareBuffer");
                image.close();
                return;
            }

            // Perform color conversion
            FrameUtils.convertImageToRGBA(buffer, imageFormat,
                    buffer.getWidth(), buffer.getHeight(),
                    rgbaBuffer, rgbaBuffer.getWidth(), rgbaBuffer.getHeight());

            buffer.close(); // Close the original buffer
            buffer = rgbaBuffer;
        }

        SensorFrameDescriptor frame = new SensorFrameDescriptor(mFrameNumber++, buffer,
                System.currentTimeMillis());

        //Receiver of the frame must return to be closed.
        ArrayList<ISensorFrameCallback> callbacksToRemove = new ArrayList<>();
        for (ISensorFrameCallback callback: mSensorFrameCallbacks) {
            try {
                callback.onNewFrame(frame);
            } catch (RemoteException e) {
                Log.e(TAG, "Error delivering frame to callback", e);
                callbacksToRemove.add(callback); // Mark the callback for removal
            }
        }

        // Remove the problematic callbacks after the iteration
        mSensorFrameCallbacks.removeAll(callbacksToRemove);

        //We made copies of all frames - so we can clean up the camera2 frame now.
        frame.close();

        // Close the Image after delivering the frame
        image.close();
    }

    private void createCaptureSession() {
        try {
            CaptureRequest.Builder captureRequestBuilder = mCameraDevice.createCaptureRequest(
                    CameraDevice.TEMPLATE_RECORD);
            captureRequestBuilder.addTarget(mSurface);

            SessionConfiguration config = new SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    Collections.singletonList(new OutputConfiguration(mSurface)), mHandlerExecutor,
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(@NonNull CameraCaptureSession session) {
                            mCaptureSession = session;
                            try {
                                mCaptureSession.setRepeatingRequest(captureRequestBuilder.build(),
                                        null, mBackgroundHandler);
                            } catch (CameraAccessException e) {
                                Log.e(TAG, "Error starting capture session", e);
                                mStatus = ERROR;
                                stop();
                            }
                        }

                        @Override
                        public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                            Log.e(TAG, "Capture session configuration failed");
                            mStatus = ERROR;
                            stop();
                        }
                    });

            mCameraDevice.createCaptureSession(config);

        } catch (CameraAccessException | IllegalStateException e) {
            Log.e(TAG, "Error creating capture session", e);
        }
    }
}
