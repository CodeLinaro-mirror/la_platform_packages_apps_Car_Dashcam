/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.car.dashcam.source.frame

import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.RemoteException
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import com.android.car.dashcam.config.Camera
import com.android.car.dashcam.utils.Camera2Utils
import com.android.car.dashcam.utils.FrameUtils
import com.android.car.dashcam.utils.ThreadUtils
import java.util.concurrent.Executor
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/** Source for Camera2 Frames from a single Camera2 sensor */
class Camera2SensorFrameSource(
    private val cameraManager: CameraManager,
    private val cameraId: String,
    private val cameraConfig: Camera?,
) : SensorFrameSource(Integer.parseInt(cameraId)) {

    private var mSize: Size? = null
    private var mCameraDevice: CameraDevice? = null
    private var mCaptureSession: CameraCaptureSession? = null
    private var mRequestBuilder: CaptureRequest.Builder? = null
    private var mImageReaderSurface: Surface? = null
    private val mBackgroundHandler: Handler
    private var mFrameNumber = 0
    private var mImageReader: ImageReader? = null
    private val mHandlerExecutor: Executor
    private var mFpsRange: Range<Int>? = null
    private val mCameraOpenCloseLock = Semaphore(1)
    private var mRetry = 0
    private var mRestartRunnable: Runnable = Runnable {
        transitionTo(IDLE)
        openCamera()
    }

    private val mCameraDeviceCallback: CameraDevice.StateCallback =
        object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                mCameraOpenCloseLock.release()
                mCameraDevice = camera
                transitionTo(OPENED)
            }

            override fun onDisconnected(camera: CameraDevice) {
                mCameraOpenCloseLock.release()
                Log.i(TAG, "StateCallback-> Camera disconnected, ID: $cameraId")
                transitionTo(IDLE)
            }

            override fun onError(camera: CameraDevice, error: Int) {
                mCameraOpenCloseLock.release()
                Log.w(TAG, "StateCallback-> Camera error: $error, ID: $cameraId")
                when (error) {
                    ERROR_CAMERA_IN_USE,
                    ERROR_MAX_CAMERAS_IN_USE -> {
                        Log.e(TAG, "Max cameras in use for ID: $cameraId")
                    }
                    ERROR_CAMERA_DEVICE,
                    ERROR_CAMERA_SERVICE,
                    ERROR_CAMERA_DISABLED -> {
                        Log.e(
                            TAG,
                            "Fatal camera error $error for ID: $cameraId. " +
                                "Transitioning to permanent ERROR.",
                        )
                    }

                    else -> {
                        Log.w(
                            TAG,
                            "Unhandled camera error $error for ID: $cameraId. " +
                                "May lead to onDisconnected.",
                        )
                    }
                }
            }

            override fun onClosed(camera: CameraDevice) {
                Log.v(TAG, "StateCallback -> closed")
            }
        }

    private val mCameraCaptureStateCallback: CameraCaptureSession.StateCallback =
        object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                mCameraDevice = session.device
                mCaptureSession = session
                transitionTo(CONFIGURED)
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                Log.w(TAG, "Capture session configuration failed")
                transitionTo(IDLE)
            }

            override fun onClosed(session: CameraCaptureSession) {
                Log.w(TAG, "Capture session configuration closed")
                transitionTo(IDLE)
            }
        }

    init {
        val backgroundThread = HandlerThread("DashcamCamera2BackgroundThread:$cameraId")
        backgroundThread.start()
        mBackgroundHandler = Handler(backgroundThread.looper)
        mHandlerExecutor = ThreadUtils.getHandlerExecutor(mBackgroundHandler)
    }

    override fun isRunning(): Boolean = mStatus > IDLE

    @Synchronized
    override fun start() {
        if (mStatus == IDLE || mStatus == ERROR) {
            transitionTo(IDLE)
            openCamera()
        } else {
            Log.w(TAG, "Start called, not Idle or Error")
        }
    }

    @Synchronized
    override fun stop() {
        transitionTo(CLOSING)
        stopCaptureSession()
        closeCamera()

        mImageReader?.close()
        mImageReader = null

        mImageReaderSurface?.release()
        mImageReaderSurface = null

        transitionTo(IDLE)
    }

    @Synchronized
    override fun addFrameCallback(callback: ISensorFrameCallback) {
        mSensorFrameCallbacks.add(callback)
    }

    @Synchronized
    override fun removeFrameCallback(callback: ISensorFrameCallback) {
        mSensorFrameCallbacks.remove(callback)
    }

    @Synchronized
    override fun inSinkAttached(): Boolean {
        return mSensorFrameCallbacks.isNotEmpty()
    }

    override fun getResolution(): IntArray =
        mSize?.let { intArrayOf(it.width, it.height) }
            ?: intArrayOf(DEFAULT_SIZE.width, DEFAULT_SIZE.height)

    override fun getOrientation(): Int = cameraConfig?.orientation ?: 0

    private fun openCamera() {
        if (mStatus != IDLE) {
            Log.d(TAG, "openCamera() called when not idle: $mStatus")
            return
        }

        transitionTo(OPENING)

        try {
            createImageReader()

            mCameraOpenCloseLock.tryAcquire(TIMEOUT, TimeUnit.MILLISECONDS)
            cameraManager.openCamera(cameraId, mHandlerExecutor, mCameraDeviceCallback)
        } catch (e: Exception) {
            when (e) {
                is CameraAccessException,
                is SecurityException,
                is IllegalStateException,
                is IllegalArgumentException -> {
                    Log.e(TAG, "openCamera -> Error during setup", e)
                    transitionTo(ERROR)
                }
                else -> throw e
            }
        }
    }

    @Throws(
        CameraAccessException::class,
        IllegalArgumentException::class,
        IllegalStateException::class,
    )
    private fun createImageReader() {
        val maxImages = 7

        val characteristics = cameraManager.getCameraCharacteristics(cameraId)
        val availableFpsRanges =
            characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        if (availableFpsRanges != null) {
            mFpsRange = Camera2Utils.selectFpsRange(availableFpsRanges, DEFAULT_TARGET_FPS)
        }

        val supportedFormats =
            characteristics
                .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?.outputFormats
        val imageFormat = Camera2Utils.findCompatibleFormat(supportedFormats)

        mSize =
            Camera2Utils.getOptimalSize(
                cameraManager,
                cameraId,
                cameraConfig?.width ?: DEFAULT_SIZE.width,
                cameraConfig?.height ?: DEFAULT_SIZE.height,
                imageFormat,
            )

        mImageReader =
            ImageReader.newInstance(
                    mSize?.width ?: DEFAULT_SIZE.width,
                    mSize?.height ?: DEFAULT_SIZE.height,
                    imageFormat,
                    maxImages,
                )
                .apply {
                    setOnImageAvailableListener(onImageAvailableListener, mBackgroundHandler)
                    mImageReaderSurface = surface
                }
    }

    @Synchronized
    private fun createCaptureSession() {
        if (mStatus != OPENED) {
            Log.e(TAG, "createCaptureSession called in non-opened state:  $mStatus")
            return
        }

        transitionTo(CONFIGURING)

        try {
            mImageReaderSurface?.let { surface ->
                mCameraDevice?.createCaptureSession(
                    listOf(surface),
                    mCameraCaptureStateCallback,
                    mBackgroundHandler,
                )
                    ?: run { // mCameraDevice was null
                        Log.w(TAG, "createCaptureSession called, but camera is null")
                        transitionTo(ERROR)
                    }
            }
                ?: run { // mImageReaderSurface was null
                    Log.w(TAG, "createCaptureSession: Surface is null!")
                    transitionTo(ERROR)
                }
        } catch (e: CameraAccessException) {
            Log.e(TAG, "Error creating capture session", e)
            transitionTo(ERROR)
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Error creating capture session", e)
            transitionTo(ERROR)
        } catch (e: NullPointerException) {
            Log.e(TAG, "Error creating capture session", e)
            transitionTo(ERROR)
        }
    }

    @Throws(CameraAccessException::class)
    private fun getRequestBuilder(surface: Surface): CaptureRequest.Builder? {
        return mCameraDevice?.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)?.apply {
            addTarget(surface)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            if (mFpsRange != null) {
                set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, mFpsRange)
            }
        }
    }

    @Synchronized
    private fun startFrames() {
        try {
            mRequestBuilder = mImageReaderSurface?.let { getRequestBuilder(it) }
            mRequestBuilder?.build()?.let {
                mCaptureSession?.setRepeatingRequest(it, null, mBackgroundHandler)
            }
                ?: run {
                    Log.w(TAG, "startRecording: mCaptureSession is null")
                    transitionTo(ERROR)
                }
        } catch (e: CameraAccessException) {
            Log.e(TAG, "Error starting frames", e)
            transitionTo(ERROR)
        }
    }

    private val onImageAvailableListener =
        ImageReader.OnImageAvailableListener { reader ->
            reader?.acquireLatestImage()?.use { image ->
                image.hardwareBuffer?.use { frame ->
                    SensorFrameDescriptor(
                            mFrameNumber++,
                            frame,
                            image.format,
                            System.currentTimeMillis(),
                        )
                        .use {
                            if (mShouldCaptureThumbnail) {
                                val copiedHwBuffer =
                                    FrameUtils.createHardwareBufferFromHardwareBuffer(
                                        it.hardwareBuffer
                                    )
                                if (copiedHwBuffer != null) {
                                    captureThumbnailFromBuffer(copiedHwBuffer)
                                    copiedHwBuffer.close()
                                }
                                mShouldCaptureThumbnail = false
                            }

                            for (callback in mSensorFrameCallbacks) {
                                try {
                                    callback.onNewFrame(it)
                                } catch (e: RemoteException) {
                                    Log.e(TAG, "Error delivering frame to callback", e)
                                    mSensorFrameCallbacks.remove(callback)
                                }
                            }
                        }
                }
            }
        }

    @Synchronized
    private fun transitionTo(@ProducerStatus newState: Int) {
        if (mStatus == newState) return

        mStatus = newState

        when (mStatus) {
            OPENING -> {}
            OPENED -> createCaptureSession()
            CONFIGURING -> {}
            CONFIGURED -> transitionTo(ACTIVE)
            ACTIVE -> {
                mRetry = 0
                // Reset
                startFrames()
            }
            CLOSING -> {}
            RECOVERING -> attemptRestart()
            ERROR -> {}
            IDLE -> {}
        }
    }

    @Synchronized
    private fun closeCamera() {
        mCameraDevice?.close()
        mCameraDevice = null
    }

    @Synchronized
    private fun stopCaptureSession() {
        try {
            mCaptureSession?.abortCaptures()
            mCaptureSession?.close()
        } catch (e: CameraAccessException) {
            Log.e(TAG, "Error stopping repeating request during close", e)
        } catch (e: java.lang.IllegalStateException) {
            Log.e(TAG, "Error stopping repeating request during close", e)
        } finally {
            mCaptureSession = null
        }
    }

    @Synchronized
    private fun attemptRestart() {
        mRetry++
        if (mRetry < MAX_RETRY) {
            mBackgroundHandler.removeCallbacks(mRestartRunnable)
            mBackgroundHandler.postDelayed(mRestartRunnable, 250)
        } else {
            transitionTo(ERROR)
        }
    }

    companion object {
        val TAG: String = Camera2SensorFrameSource::class.java.simpleName
        private val DEFAULT_SIZE = Size(1920, 1080)
        private const val DEFAULT_TARGET_FPS = 24
        private const val MAX_RETRY: Int = 10
        private const val TIMEOUT = 2500L
    }
}
