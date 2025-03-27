#include "include/render_utils.h"

#include <algorithm>
#include <csetjmp>
#include <cstring>

#include <android/bitmap.h>
#include <android/hardware_buffer.h>
#include <android/hardware_buffer_jni.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>

#include <jni.h>

//Scales
void scaleBufferCopy(void* destBuffer, int destWidth, int destHeight, int destStride,
                     void* sourceBuffer, int sourceWidth, int sourceHeight, int sourceStride) {

    // Calculate scaling factors (truncate for integer math)
    float scaleX = (float)destWidth / (float) sourceWidth;
    float scaleY = (float)destHeight / (float) sourceHeight;


    // Log before memcpy in the scaling loop
    LOGD("Scaling: Copying from (%d, %d) to (%d, %d)", sourceWidth, sourceHeight, destWidth,
    destHeight);

    // Iterate over destination pixels
    for (int y = 0; y < destHeight; y++) {
        for (int x = 0; x < destWidth; x++) {
            // Calculate source coordinates based on scaling factors
            int sourceX = (int)((float) x / scaleX);
            int sourceY = (int)((float) y / scaleY);

            // Clamp source coordinates within frame bounds
            sourceX = std::min(sourceX, sourceWidth - 1);
            sourceY = std::min(sourceY, sourceHeight - 1);

            // Copy pixel data from source to destination
            int sourceIndex = (sourceY * sourceStride + sourceX) * BYTES_PER_PIXEL_RGBA_8888;
            int destIndex = (y * destStride + x) * BYTES_PER_PIXEL_RGBA_8888;

            memcpy((uint8_t*)destBuffer + destIndex, (uint8_t*)sourceBuffer + sourceIndex,
                   BYTES_PER_PIXEL_RGBA_8888);
        }
    }
}

jmp_buf jumpBuffer;

void signalHandler(int signum) {
    if (signum == SIGSEGV) {
        LOGE("Segmentation fault occurred during memcpy, jumping past it!");
        longjmp(jumpBuffer, 1);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_BufferUtils_renderHardwareBufferToSurfaceNative(
                                                                    JNIEnv* env,
                                                                    jclass /* this */,
                                                                    jobject hardwareBufferRGB,
                                                                    jobject surface) {
    // Get native handles
    AHardwareBuffer* nativeHardwareBuffer = AHardwareBuffer_fromHardwareBuffer(env,
                                                                               hardwareBufferRGB);
    ANativeWindow* nativeWindow = ANativeWindow_fromSurface(env, surface);

    // Error handling
    if (!nativeHardwareBuffer || !nativeWindow) {
        LOGE("renderHardwareBufferToSurface: Invalid native handles!");
        if (nativeWindow) {
            ANativeWindow_release(nativeWindow);
        }
        return;
    }

    // Get dimensions and format from the HardwareBuffer2q
    AHardwareBuffer_Desc bufferDesc;
    AHardwareBuffer_describe(nativeHardwareBuffer, &bufferDesc);
    int32_t hardwareBufferWidth = bufferDesc.width;
    int32_t hardwareBufferHeight = bufferDesc.height;
    int32_t hardwareBufferStride = bufferDesc.stride;
    int32_t hardwareBufferFormat = bufferDesc.format;

    int32_t result = ANativeWindow_setBuffersGeometry(
            nativeWindow,
            hardwareBufferStride, hardwareBufferHeight,
            AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM
    );

    // Error handling for ANativeWindow_setBuffersGeometry - Log the error code
    if (result != 0) {
        LOGE("renderHardwareBufferToSurface: ANativeWindow_setBuffersGeometry failed with "
                                                    "error %d", result);
        ANativeWindow_release(nativeWindow);
        return;
    }

    // Acquire buffer from ANativeWindow
    ANativeWindow_Buffer outBuffer;
    ARect dirtyBounds;
    result = ANativeWindow_lock(nativeWindow, &outBuffer, &dirtyBounds);
    // Error handling for ANativeWindow_lock - Log the error code
    if (result != 0) {
        LOGE("renderHardwareBufferToSurface: ANativeWindow_lock failed with error %d", result);
        ANativeWindow_release(nativeWindow);
        return;
    }

    // Copy HardwareBuffer to acquired buffer
    void* src = nullptr;
    result = AHardwareBuffer_lock(nativeHardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1,
                                  nullptr, &src);

    // Error handling for AHardwareBuffer_lock - Log the error code
    if (result != 0) {
        LOGE("renderHardwareBufferToSurface: AHardwareBuffer_lock failed with error %d", result);
        // Unlock the window even if locking the buffer failed
        ANativeWindow_unlockAndPost(nativeWindow);
        ANativeWindow_release(nativeWindow);
        return;
    }

    // Log before memcpy - Check for null pointers and buffer sizes
    size_t copySize = outBuffer.stride * outBuffer.height * BYTES_PER_PIXEL_RGBA_8888;

    if (outBuffer.bits == nullptr) {
        LOGE("renderHardwareBufferToSurfaceNative: outBuffer.bits Null pointer detected before "
             "memcpy!");
        AHardwareBuffer_unlock(nativeHardwareBuffer, nullptr);
        ANativeWindow_unlockAndPost(nativeWindow);
        ANativeWindow_release(nativeWindow);
        return;
    }

    if (src == nullptr) {
        LOGE("renderHardwareBufferToSurfaceNative: src Null pointer detected before memcpy!");
        AHardwareBuffer_unlock(nativeHardwareBuffer, nullptr);
        ANativeWindow_unlockAndPost(nativeWindow);
        ANativeWindow_release(nativeWindow);
        return;
    }

    // Register the signal handler
    //signal(SIGSEGV, signalHandler);

    if (setjmp(jumpBuffer) == 0) {
        if (outBuffer.width != hardwareBufferWidth || outBuffer.height != hardwareBufferHeight) {
            scaleBufferCopy(outBuffer.bits, outBuffer.width, outBuffer.height, outBuffer.stride,
                            nativeHardwareBuffer, hardwareBufferWidth, hardwareBufferHeight,
                            hardwareBufferStride);
        } else {
            memcpy(outBuffer.bits, src, copySize);
        }
    } else {
        LOGD("Recovered from segmentation fault during memcpy!");
    }

    ANativeWindow_unlockAndPost(nativeWindow);
    AHardwareBuffer_unlock(nativeHardwareBuffer, nullptr);
    ANativeWindow_release(nativeWindow);
}

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_BufferUtils_hardwareBufferToHardwareBufferNative(
        JNIEnv* env, jclass /*thiz*/, jobject srcHardwareBuffer, jobject dstHardwareBuffer) {

    // Get AHardwareBuffer objects
    AHardwareBuffer* srcBuffer = AHardwareBuffer_fromHardwareBuffer(env, srcHardwareBuffer);
    AHardwareBuffer* dstBuffer = AHardwareBuffer_fromHardwareBuffer(env, dstHardwareBuffer);

    if (!srcBuffer || !dstBuffer) {
        LOGE("ERROR: Source or destination AHardwareBuffer is null.");
        return;
    }

    // Describe the source buffer
    AHardwareBuffer_Desc srcDesc;
    AHardwareBuffer_describe(srcBuffer, &srcDesc);

    // Describe the destination buffer
    AHardwareBuffer_Desc dstDesc;
    AHardwareBuffer_describe(dstBuffer, &dstDesc);

    // Check if buffers are compatible
    if (srcDesc.width != dstDesc.width || srcDesc.height != dstDesc.height ||
        srcDesc.format != dstDesc.format || srcDesc.layers != dstDesc.layers) {
        LOGE("ERROR: Source and destination AHardwareBuffer dimensions or format mismatch.");
        return;
    }

    // Lock both buffers
    void* srcData = nullptr;
    int srcLockResult = AHardwareBuffer_lock(srcBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1,
                                             nullptr, &srcData);

    if (srcLockResult != 0) {
        LOGE("ERROR: Failed to lock source AHardwareBuffer with result %d", srcLockResult);
        return;
    }

    void* dstData = nullptr;
    int dstLockResult = AHardwareBuffer_lock(dstBuffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1,
                                             nullptr, &dstData);

    if (dstLockResult != 0) {
        LOGE("ERROR: Failed to lock destination AHardwareBuffer with result %d", dstLockResult);
        AHardwareBuffer_unlock(srcBuffer, nullptr);  // Unlock source buffer in case of error
        return;
    }

    // Calculate buffer size and copy the data
    const size_t bufferSize = srcDesc.width * srcDesc.height * BYTES_PER_PIXEL_RGBA_8888;
    memcpy(dstData, srcData, bufferSize);

    // Unlock both buffers
    AHardwareBuffer_unlock(srcBuffer, nullptr);
    AHardwareBuffer_unlock(dstBuffer, nullptr);
}
