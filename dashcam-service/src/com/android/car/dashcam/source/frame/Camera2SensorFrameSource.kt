/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.car.dashcam.source.frame

import android.Manifest
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.annotation.RequiresPermission
import com.android.car.dashcam.config.Camera
import com.android.car.dashcam.utils.Camera2Utils
import com.android.car.dashcam.utils.FrameUtils
import com.android.car.dashcam.utils.ThreadUtils
import java.util.Collections
import java.util.LinkedList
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
    private var mImageReaderSurface: Surface? = null
    private val mBackgroundHandler: Handler
    private var mImageReader: ImageReader? = null
    private val mHandlerExecutor: Executor
    private var mFpsRange: Range<Int>? = null
    private val mCameraOpenCloseLock = Semaphore(1)

    private sealed class SurfaceOperation {
        data class Add(val surface: Surface) : SurfaceOperation()

        data class Remove(val surface: Surface) : SurfaceOperation()
    }

    private val mPendingSurfaceOperations = LinkedList<SurfaceOperation>()
    private val mActiveExternalSurfaces = Collections.synchronizedSet(HashSet<Surface>())

    private val mCameraDeviceCallback: CameraDevice.StateCallback =
        object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                Log.i(TAG, "CameraDevice.onOpened for ID: $cameraId. Releasing lock.")
                mCameraOpenCloseLock.release()
                mCameraDevice = camera
                transitionTo(OPENED)
            }

            override fun onDisconnected(camera: CameraDevice) {
                Log.w(TAG, "CameraDevice.onDisconnected for ID: $cameraId. Releasing lock.")
                mCameraOpenCloseLock.release()
                camera.close()
                if (mCameraDevice == camera) {
                    mCameraDevice = null
                }
                transitionTo(IDLE) // Lets orchestrator handle us not running
            }

            override fun onError(camera: CameraDevice, error: Int) {
                Log.e(TAG, "CameraDevice.onError for ID: $cameraId, error: $error. Releasing lock.")
                mCameraOpenCloseLock.release()
                camera.close()
                if (mCameraDevice == camera) {
                    mCameraDevice = null
                }
                transitionTo(ERROR)
            }

            override fun onClosed(camera: CameraDevice) {
                Log.v(TAG, "StateCallback -> CameraDevice closed for ID: $cameraId")
            }
        }

    private val mCameraCaptureStateCallback: CameraCaptureSession.StateCallback =
        object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                synchronized(this@Camera2SensorFrameSource) {
                    if (mCameraDevice == null || session.device.id != mCameraDevice?.id) {
                        session.close()
                        return
                    }
                    mCaptureSession = session

                    val reconfigured = processPendingSurfaceOperations()
                    if (!reconfigured) {
                        if (mStatus == CONFIGURING) {
                            transitionTo(CONFIGURED)
                        } else {
                            // If already CONFIGURED or ACTIVE, and no reconfig,
                            // ensure frames are running with current surfaces
                            if (mStatus == CONFIGURED || mStatus == ACTIVE) {
                                startFrames()
                            }
                        }
                    }
                }
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                Log.w(TAG, "CaptureSession.onConfigureFailed for ID: $cameraId. Session: $session")
                session.close()
                synchronized(this@Camera2SensorFrameSource) {
                    if (mCaptureSession == session) {
                        mCaptureSession = null
                    }

                    if (mStatus == CONFIGURING) {
                        transitionTo(ERROR)
                    }
                }
            }

            override fun onClosed(session: CameraCaptureSession) {
                Log.i(TAG, "CaptureSession.onClosed for ID: $cameraId. Session: $session")
                synchronized(this@Camera2SensorFrameSource) {
                    // If this closed session is the one we were actively using
                    //  or expecting to close
                    if (mCaptureSession == session) {
                        mCaptureSession = null
                        // If not part of an explicit stop (CLOSING state),
                        //  it's an unexpected closure.
                        if (mStatus != CLOSING && mStatus != IDLE) {
                            transitionTo(IDLE) // Lets orchestrator handle us not running
                        }
                    }
                }
            }
        }

    init {
        val backgroundThread = HandlerThread("DashcamCamera2BackgroundThread:$cameraId")
        backgroundThread.start()
        mBackgroundHandler = Handler(backgroundThread.looper)
        mHandlerExecutor = ThreadUtils.getHandlerExecutor(mBackgroundHandler)
    }

    override fun isRunning(): Boolean = synchronized(this) { mStatus == ACTIVE }

    @Synchronized
    override fun start() {
        if (mStatus == IDLE || mStatus == ERROR) {
            transitionTo(IDLE)
            openCamera()
        }
    }

    @Synchronized
    override fun stop() {
        if (mStatus == IDLE || mStatus == CLOSING) {
            return
        }
        transitionTo(CLOSING)

        stopCaptureSession()
        closeCamera()

        mImageReader?.close()
        mImageReader = null

        mImageReaderSurface = null

        mActiveExternalSurfaces.clear() // Clear tracked external surfaces
        mPendingSurfaceOperations.clear() // Clear any pending operations

        transitionTo(IDLE) // Final state is IDLE
    }

    @Synchronized
    override fun addSurface(surface: Surface?) {
        if (surface == null) {
            Log.w(TAG, "Attempted to add a null surface to camera ID: $cameraId.")
            return
        }

        mPendingSurfaceOperations.offer(SurfaceOperation.Add(surface))

        if (
            mStatus == CONFIGURED ||
                mStatus == ACTIVE ||
                (mStatus == OPENED && mCaptureSession != null)
        ) {
            processPendingSurfaceOperations()
        } else if (mStatus == OPENED && mCaptureSession == null) {
            if (mCameraDevice != null) { // Ensure device is actually open
                createCaptureSession() // Attempt to create session now that a surface is available
            }
        } else if (mStatus == IDLE || mStatus == ERROR) {
            Log.w(
                TAG,
                "AddSurface called while IDLE/ERROR. Surface queued. Call start() to initialize.",
            )
        }
    }

    @Synchronized
    override fun removeSurface(surface: Surface?) {
        if (surface == null) {
            Log.w(TAG, "Attempted to remove a null surface from camera ID: $cameraId.")
            return
        }

        mPendingSurfaceOperations.offer(SurfaceOperation.Remove(surface))

        if (
            mStatus == CONFIGURED ||
                mStatus == ACTIVE ||
                (mStatus == OPENED && mCaptureSession != null)
        ) {
            processPendingSurfaceOperations()
        } else if (mStatus == IDLE || mStatus == ERROR) {
            Log.w(TAG, "RemoveSurface called while IDLE/ERROR. Surface operation queued.")
        }
    }

    @Synchronized
    override fun inSinkAttached(): Boolean {
        return mActiveExternalSurfaces.isNotEmpty()
    }

    override fun getResolution(): IntArray =
        mSize?.let { intArrayOf(it.width, it.height) }
            ?: intArrayOf(DEFAULT_SIZE.width, DEFAULT_SIZE.height)

    override fun getOrientation(): Int = cameraConfig?.orientation ?: 0

    @RequiresPermission(Manifest.permission.CAMERA)
    @Synchronized
    private fun openCamera() {
        if (mStatus != IDLE) {
            Log.w(TAG, "openCamera() called when not idle for ID: $cameraId. Status: $mStatus")
            return
        }

        transitionTo(OPENING)

        try {
            if (
                mImageReader == null ||
                    mImageReaderSurface == null ||
                    mImageReaderSurface?.isValid == false
            ) {
                createImageReader()
            }

            if (!mCameraOpenCloseLock.tryAcquire(TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                Log.e(TAG, "Timeout waiting for camera open/close lock for ID: $cameraId.")
                transitionTo(ERROR)
                return
            }
            cameraManager.openCamera(cameraId, mHandlerExecutor, mCameraDeviceCallback)
        } catch (e: Exception) {
            if (mCameraOpenCloseLock.availablePermits() == 0) {
                mCameraOpenCloseLock.release()
            }
            Log.e(TAG, "Exception during openCamera for ID: $cameraId", e)
            transitionTo(ERROR)
        }
    }

    @Throws(
        CameraAccessException::class,
        IllegalArgumentException::class,
        IllegalStateException::class,
    )
    private fun createImageReader() {
        Log.d(TAG, "createImageReader for ID: $cameraId")
        mImageReader?.close()
        mImageReaderSurface = null

        val maxImages = 7
        val characteristics = cameraManager.getCameraCharacteristics(cameraId)
        val availableFpsRanges =
            characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        mFpsRange =
            Camera2Utils.selectFpsRange(availableFpsRanges ?: emptyArray(), DEFAULT_TARGET_FPS)

        val map =
            characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: throw CameraAccessException(
                    CameraAccessException.CAMERA_ERROR,
                    "Missing SCALER_STREAM_CONFIGURATION_MAP for camera ID $cameraId",
                )

        val imageFormat = Camera2Utils.findCompatibleFormat(map.outputFormats)

        mSize =
            Camera2Utils.getOptimalSize(
                cameraManager,
                cameraId,
                cameraConfig?.width ?: DEFAULT_SIZE.width,
                cameraConfig?.height ?: DEFAULT_SIZE.height,
                imageFormat,
            )

        mImageReader =
            ImageReader.newInstance(mSize!!.width, mSize!!.height, imageFormat, maxImages).apply {
                setOnImageAvailableListener(onImageAvailableListener, mBackgroundHandler)
                mImageReaderSurface = surface
            }
    }

    @Synchronized
    private fun createCaptureSession() {
        if (mStatus != OPENED) {
            Log.w(
                TAG,
                "createCaptureSession called when not OPENED for ID: $cameraId. Status: $mStatus",
            )
            return
        }
        if (mCameraDevice == null) {
            Log.e(TAG, "createCaptureSession: mCameraDevice is null for ID: $cameraId.")
            transitionTo(ERROR)
            return
        }
        if (mImageReaderSurface == null || mImageReaderSurface?.isValid == false) {
            Log.e(
                TAG,
                "createCaptureSession: mImageReaderSurface is null or invalid for ID: $cameraId.",
            )
            try {
                createImageReader() // Attempt to recreate it
                if (mImageReaderSurface == null || mImageReaderSurface?.isValid == false) {
                    Log.e(TAG, "Failed to recreate valid ImageReaderSurface for ID: $cameraId.")
                    transitionTo(ERROR)
                    return
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception recreating ImageReaderSurface for ID: $cameraId.", e)
                transitionTo(ERROR)
                return
            }
        }

        transitionTo(CONFIGURING)

        try {
            val surfacesForSessionConfig = mutableListOf<Surface>()
            mImageReaderSurface?.let { if (it.isValid) surfacesForSessionConfig.add(it) }
            synchronized(mActiveExternalSurfaces) {
                mActiveExternalSurfaces.forEach { if (it.isValid) surfacesForSessionConfig.add(it) }
            }

            if (surfacesForSessionConfig.isEmpty()) {
                Log.e(TAG, "No valid surfaces to create capture session for ID: $cameraId.")
                transitionTo(ERROR)
                return
            }

            val outputConfigurations = surfacesForSessionConfig.map { OutputConfiguration(it) }

            val sessionConfig =
                SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    outputConfigurations,
                    mHandlerExecutor,
                    mCameraCaptureStateCallback,
                )
            mCameraDevice!!.createCaptureSession(sessionConfig)
        } catch (e: Exception) {
            Log.e(TAG, "Error creating capture session for ID: $cameraId", e)
            transitionTo(ERROR)
        }
    }

    @Throws(CameraAccessException::class)
    private fun getRequestBuilderForSurfaces(surfaces: List<Surface>): CaptureRequest.Builder? {
        if (mCameraDevice == null) {
            Log.w(
                TAG,
                "getRequestBuilderForSurfaces called but mCameraDevice is null for ID: $cameraId.",
            )
            return null
        }
        if (surfaces.isEmpty()) {
            Log.w(TAG, "getRequestBuilderForSurfaces called with no surfaces for ID: $cameraId.")
            return null
        }

        val builder = mCameraDevice!!.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
        surfaces.forEach {
            if (it.isValid) {
                builder.addTarget(it)
            } else {
                Log.w(
                    TAG,
                    "Attempted to add an invalid surface to CaptureRequest: $it for ID: $cameraId",
                )
            }
        }

        builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
        builder.set(
            CaptureRequest.CONTROL_MODE,
            CaptureRequest.CONTROL_MODE_AUTO,
        ) // Auto mode for general settings
        mFpsRange?.let { builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
        return builder
    }

    @Synchronized
    private fun startFrames() {
        if (
            mStatus != CONFIGURED && mStatus != ACTIVE
        ) { // Should only start from CONFIGURED, or restart if already ACTIVE (e.g. surface change)
            Log.w(
                TAG,
                "startFrames called when not CONFIGURED or ACTIVE for ID: $cameraId. Status: $mStatus",
            )
            if (mStatus == OPENED && mCaptureSession == null) {
                Log.i(
                    TAG,
                    "Camera OPENED, no session yet. Creating session before starting frames for ID: $cameraId.",
                )
                createCaptureSession()
            }
            return
        }
        if (mCaptureSession == null) {
            Log.e(TAG, "startFrames: mCaptureSession is null for ID: $cameraId.")
            transitionTo(ERROR)
            return
        }

        val currentTargets = mutableListOf<Surface>()
        mImageReaderSurface?.let { if (it.isValid) currentTargets.add(it) }
        synchronized(mActiveExternalSurfaces) {
            mActiveExternalSurfaces.forEach { if (it.isValid) currentTargets.add(it) }
        }

        if (currentTargets.isEmpty()) {
            Log.w(
                TAG,
                "startFrames: No valid target surfaces to start repeating request for ID: $cameraId.",
            )
            // If ImageReader is the only intended surface and it's bad, this is an error.
            if (
                mImageReaderSurface == null ||
                    mImageReaderSurface?.isValid == false && mActiveExternalSurfaces.isEmpty()
            ) {
                Log.e(
                    TAG,
                    "ImageReaderSurface is invalid or null, and no external surfaces. Cannot start frames for ID: $cameraId.",
                )
                transitionTo(ERROR)
            }
            return // If there are external surfaces pending but not yet valid, wait.
        }

        Log.i(TAG, "Starting/Restarting frames for ID: $cameraId. Targets: $currentTargets")
        try {
            val requestBuilder = getRequestBuilderForSurfaces(currentTargets)
            if (requestBuilder == null) {
                Log.e(
                    TAG,
                    "Failed to get request builder in startFrames for ID: $cameraId (no valid targets?).",
                )
                transitionTo(ERROR)
                return
            }
            mCaptureSession!!.setRepeatingRequest(requestBuilder.build(), null, mBackgroundHandler)
            Log.d(TAG, "Set repeating request successfully for ID: $cameraId.")
            if (mStatus == CONFIGURED)
                transitionTo(ACTIVE) // Transition to ACTIVE once repeating request is set
        } catch (e: Exception) { // CameraAccessException, IllegalStateException
            Log.e(TAG, "Error starting/restarting frames for ID: $cameraId", e)
            transitionTo(ERROR)
        }
    }

    private val onImageAvailableListener =
        ImageReader.OnImageAvailableListener { reader ->
            try {
                reader?.acquireLatestImage()?.use { image ->
                    image.hardwareBuffer?.let { hwBuffer ->
                        if (mShouldCaptureThumbnail) {
                            val copiedHwBuffer =
                                FrameUtils.createHardwareBufferFromHardwareBuffer(hwBuffer)
                            captureThumbnailFromBuffer(copiedHwBuffer, orientation)
                            copiedHwBuffer?.close()
                            mShouldCaptureThumbnail = false
                        }
                    }
                        ?: {
                            Log.w(TAG, "Image.hardwareBuffer was null for ID: $cameraId.")
                            // If this buffer is bad they probably all are, return null.
                            captureThumbnailFromBuffer(null, 0)
                        }
                }
            } catch (e: Exception) {
                Log.w(
                    TAG,
                    "Unable to get imagereader image for camera: $cameraId. Error: ${e.message}",
                )
            }
        }

    @Synchronized
    private fun transitionTo(@ProducerStatus newState: Int) {
        if (mStatus == newState) {
            // Allow re-transition to OPENED if current session is null and we need to re-create it
            if (newState == OPENED && mCaptureSession == null && mCameraDevice != null) {
                Log.i(
                    TAG,
                    "Re-transitioning to OPENED to re-trigger session creation for ID: $cameraId",
                )
            } else {
                return
            }
        }

        val oldState = mStatus
        mStatus = newState

        when (mStatus) {
            OPENING -> {}
            OPENED -> {
                if (mCameraDevice != null) {
                    createCaptureSession()
                } else {
                    transitionTo(ERROR)
                }
            }
            CONFIGURING -> {
                /* Waiting for onConfigured */
            }
            CONFIGURED -> {
                startFrames()
            }
            ACTIVE -> {
                if (oldState != CONFIGURED && oldState != ACTIVE) {
                    startFrames()
                }
            }
            CLOSING -> {
                /* Stop operations are in progress */
            }
            ERROR -> {
                // In error state, recording orchestrator should handle recovery
                stopCaptureSession()
                closeCamera()
                mImageReader?.close()
                mImageReader = null
                mImageReaderSurface = null
            }
            IDLE -> {
                Log.i(TAG, "Camera ID: $cameraId transitioned to IDLE state.")
                // Resources should have been cleaned up by stop() or error handling path.
            }
            RECOVERING -> {
                // Let recording orchestrator handle recovery
            }
        }
    }

    @Synchronized
    private fun closeCamera() {
        try {
            mCameraDevice?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Exception during mCameraDevice.close() for ID: $cameraId", e)
        } finally {
            mCameraDevice = null
            if (mCameraOpenCloseLock.availablePermits() == 0) {
                mCameraOpenCloseLock.release()
            }
        }
    }

    @Synchronized
    private fun stopCaptureSession() {
        if (mCaptureSession == null) {
            return
        }

        try {
            mCaptureSession?.stopRepeating()
            mCaptureSession?.abortCaptures()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping repeating/aborting captures for ID: $cameraId", e)
        } finally {
            try {
                mCaptureSession?.close()
            } catch (e: Exception) {
                Log.e(TAG, "Error closing capture session for ID: $cameraId", e)
            }
            mCaptureSession = null
        }
    }

    /**
     * Processes pending surface operations.
     *
     * @return true if any operation triggered a session reconfiguration, false otherwise.
     */
    @Synchronized
    private fun processPendingSurfaceOperations(): Boolean {
        if (mStatus < OPENED) {
            return false
        }

        // If mCaptureSession is null AND we are in a state where it *should* be
        // (e.g. OPENED, CONFIGURING), it means createCaptureSession needs to run first.
        if (mCaptureSession == null && (mStatus == OPENED || mStatus == CONFIGURING)) {
            // Trigger session creation if device is open
            if (mStatus == OPENED && mCameraDevice != null) createCaptureSession()
            return false
        }

        if (mPendingSurfaceOperations.isEmpty()) {
            // If session is configured/active and no pending ops, ensure frames are (re)started.
            if (mCaptureSession != null && (mStatus == CONFIGURED || mStatus == ACTIVE)) {
                startFrames()
            }
            return false
        }

        var operationsTriggeredReconfiguration = false
        // Process a copy to avoid issues if handleSurfaceOperation itself queues more ops
        val opsToProcess = LinkedList(mPendingSurfaceOperations)
        mPendingSurfaceOperations.clear()

        for (operation in opsToProcess) {
            if (handleSurfaceOperation(operation)) {
                operationsTriggeredReconfiguration = true
                // If reconfig was triggered, remaining ops in opsToProcess will be handled by the
                // *next* call to processPendingSurfaceOperations after new session is configured.
                // Add them back to the main queue.
                mPendingSurfaceOperations.addAll(
                    opsToProcess.subList(opsToProcess.indexOf(operation) + 1, opsToProcess.size)
                )
                break
            }
        }

        // If no operation triggered a reconfigure, but the session is configured/active,
        // ensure frames are (re)started with current active surfaces.
        if (
            !operationsTriggeredReconfiguration &&
                mCaptureSession != null &&
                (mStatus == CONFIGURED || mStatus == ACTIVE)
        ) {
            startFrames()
        }
        return operationsTriggeredReconfiguration
    }

    /**
     * Handles a single surface operation. FORCES FULL SESSION RECONFIGURATION if active external
     * surface set changes.
     *
     * @return true if the active external surface set changed AND a reconfiguration was initiated,
     *   false otherwise.
     */
    @Synchronized
    private fun handleSurfaceOperation(operation: SurfaceOperation): Boolean {
        val surface =
            when (operation) {
                is SurfaceOperation.Add -> operation.surface
                is SurfaceOperation.Remove -> operation.surface
            }

        var activeSetChanged = false
        synchronized(mActiveExternalSurfaces) {
            when (operation) {
                is SurfaceOperation.Add -> {
                    if (surface.isValid) {
                        if (mActiveExternalSurfaces.add(surface)) {
                            activeSetChanged = true
                        }
                    }
                }
                is SurfaceOperation.Remove -> {
                    if (mActiveExternalSurfaces.remove(surface)) {
                        activeSetChanged = true
                    }
                }
            }
        }

        if (activeSetChanged) {
            if (mCaptureSession != null) {
                stopCaptureSession()
            }

            if (mCameraDevice != null && mStatus >= OPENED) {
                transitionTo(OPENED)
            } else {
                transitionTo(ERROR)
            }
            return true
        }
        return false
    }

    companion object {
        val TAG: String = Camera2SensorFrameSource::class.java.simpleName
        private val DEFAULT_SIZE = Size(1920, 1080)
        private const val DEFAULT_TARGET_FPS = 30
        private const val TIMEOUT_MS = 2500L
    }
}
