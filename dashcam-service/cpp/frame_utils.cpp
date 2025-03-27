#include "frame_utils.h"
#include "buffer_utils.h"

#include <algorithm>
#include <csetjmp>
#include <cstdint>
#include <cstdlib>
#include <ctime>
#include <iostream>

#include <android/hardware_buffer.h>
#include <android/hardware_buffer_jni.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <jni.h>

std::atomic<long long> sessionCounter = 1;

// Helper function to get bytes per pixel based on format
int bytesPerPixel(int format) {
    switch (format) {
        case AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM:
        case AHARDWAREBUFFER_FORMAT_R8G8B8X8_UNORM:
            return 4;
        case AHARDWAREBUFFER_FORMAT_R8G8B8_UNORM:
            return 3;
        case AHARDWAREBUFFER_FORMAT_R5G6B5_UNORM:
            return 2;
        case AHARDWAREBUFFER_FORMAT_R16G16B16A16_FLOAT:
            return 8;
            // Add more cases as needed for other formats
        default:
            // Handle unsupported or unknown formats (log error, throw exception, etc.)
            return BYTES_PER_PIXEL_RGBA_8888;
    }
}


jmp_buf jumpBuffer;

void signalHandler(int signum) {
    if (signum == SIGSEGV) {
        LOGE("Segmentation fault occurred during memcpy jumping past it!");
        longjmp(jumpBuffer, 1);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_renderHardwareBufferToSurface(JNIEnv *env,
                                                                            jclass /* this */,
                                                                            jobject
                                                                            hardwareBufferRGB,
                                                                            jobject surface) {
    // Get native handles
    AHardwareBuffer* nativeHardwareBuffer = AHardwareBuffer_fromHardwareBuffer(env,
                                                                               hardwareBufferRGB);
    ANativeWindow* nativeWindow = ANativeWindow_fromSurface(env, surface);

    if (ANativeWindow_getWidth(nativeWindow) <= 0
            || ANativeWindow_getHeight(nativeWindow) <= 0) {
        LOGE("renderHardwareBufferToSurface: Invalid ANativeWindow dimensions!");
        if (nativeWindow) {
            ANativeWindow_release(nativeWindow);
        }
        return;
    }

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
    if (bufferDesc.width <= 0 || bufferDesc.height <= 0 || bufferDesc.stride <= 0) {
        LOGE("renderHardwareBufferToSurface: Invalid HardwareBuffer dimensions!");
        ANativeWindow_release(nativeWindow);
        return;
    }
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



void renderFrameToSurface(FrameData* frameData, ANativeWindow* nativeWindow) {
    if (frameData == nullptr || nativeWindow == nullptr) {
        LOGE("renderFrameToSurface: Invalid input: frameData or nativeWindow is null!");
        return;
    }

    AHardwareBuffer* srcHwBuffer = frameData->hardwareBuffer;
    if (!srcHwBuffer) {
        LOGE("renderFrameToSurface: Invalid HardwareBuffer in frameData!");
        return;
    }

    AHardwareBuffer_Desc bufferDesc;
    AHardwareBuffer_describe(srcHwBuffer, &bufferDesc);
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
        LOGE("renderFrameToSurface: ANativeWindow_setBuffersGeometry failed with "
                                                    "error %d", result);
        return;
    }

    // Acquire buffer from ANativeWindow
    ANativeWindow_Buffer outBuffer;
    ARect dirtyBounds;
    result = ANativeWindow_lock(nativeWindow, &outBuffer, &dirtyBounds);
    // Error handling for ANativeWindow_lock - Log the error code
    if (result != 0) {
        LOGE("renderHardwareBufferToSurface: ANativeWindow_lock failed with error %d", result);
        return;
    }

    //Lock the hardware buffer
    void* srcBuffer = nullptr;
    result = AHardwareBuffer_lock(srcHwBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, nullptr,
                                          &srcBuffer);
    // Error handling for AHardwareBuffer_lock - Log the error code
    if (result != 0) {
        LOGE("renderHardwareBufferToSurface: AHardwareBuffer_lock failed with error %d", result);
        return;
    }

    size_t copySize = hardwareBufferWidth * hardwareBufferHeight * BYTES_PER_PIXEL_RGBA_8888;

    // Check if scaling is necessary
    if (hardwareBufferWidth != outBuffer.width || hardwareBufferHeight != outBuffer.height) {
        // Perform scaling
        scaleBufferCopy(outBuffer.bits, outBuffer.width, outBuffer.height,
                        outBuffer.stride,
                        srcBuffer, hardwareBufferWidth, hardwareBufferHeight,
                        hardwareBufferStride);
    } else {
        // No scaling required, copy directly
        memcpy(outBuffer.bits, srcBuffer, copySize);
    }

    AHardwareBuffer_unlock(srcHwBuffer, nullptr);

    ANativeWindow_unlockAndPost(nativeWindow);
}

FrameData* createFrameData(AHardwareBuffer* buffer) {
    if (buffer != nullptr) {
        auto* frameData = new FrameData();

        AHardwareBuffer_Desc desc;
        AHardwareBuffer_describe(buffer, &desc);

        frameData->format = (int) desc.format;  // Assume RGBA_8888
        frameData->width = (int) desc.width;
        frameData->height = (int) desc.height;

        AHardwareBuffer* hardwareBuffer;

        int result = AHardwareBuffer_allocate(&desc, &hardwareBuffer);
        if (result != 0) {
            logNegative("Error allocating hardware in copy constructor ", result);
            hardwareBuffer = nullptr;
            delete frameData;
            return nullptr;
        }

        frameData->hardwareBuffer = hardwareBuffer;

        // Copy the contents of the original buffer to the new one
        void* srcPtr = nullptr;
        void* dstPtr = nullptr;

        // Lock both buffers
        int lockResult = AHardwareBuffer_lock(buffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1,
                                              nullptr, &srcPtr);
        if (lockResult != 0) {
            logNegative("Error locking source hardware buffer in copy constructor", lockResult);
            delete frameData;
            return nullptr;
        }

        lockResult = AHardwareBuffer_lock(hardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN,
                                          -1, nullptr, &dstPtr);
        if (lockResult != 0) {
            logNegative("Error locking destination hardware buffer in copy constructor",
                        lockResult);
            AHardwareBuffer_unlock(buffer, nullptr);  // Unlock the source buffer
            delete frameData;
            return nullptr;
        }

        // Copy the data (assuming the format is compatible)
        memcpy(dstPtr, srcPtr, desc.width * desc.height * BYTES_PER_PIXEL_RGBA_8888);

        // Unlock both buffers
        AHardwareBuffer_unlock(buffer, nullptr);
        AHardwareBuffer_unlock(hardwareBuffer, nullptr);

        return frameData;
    } else {
        return nullptr;
    }
}

FrameData* createBlankFrame(int32_t width, int32_t height) {
    AHardwareBuffer_Desc bufferDesc = {};
    bufferDesc.width = width;
    bufferDesc.height = height;
    bufferDesc.layers = 1;
    bufferDesc.format = AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM;
    bufferDesc.usage = AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN;

    AHardwareBuffer* hardwareBufferRGB;
    int result = AHardwareBuffer_allocate(&bufferDesc, &hardwareBufferRGB);
    logNegative("createBlankFrame -> AHardwareBuffer_allocate", result);
    if (result < 0) {
        return nullptr;
    }

    ARect rect = {0, 0, width, height};  // Lock the whole buffer
    int32_t fence = -1;                  // No fence needed here
    uint8_t* blankPixels = nullptr;

    int lockResult = AHardwareBuffer_lock(hardwareBufferRGB, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN,
                                          fence, &rect, (void**)&blankPixels);
    logNegative("createBlankFrame -> AHardwareBuffer_lock", lockResult);
    if (lockResult < 0) {
        AHardwareBuffer_release(hardwareBufferRGB);
        return nullptr;
    }

    memset(blankPixels, 0xFF000000, width * height * 4);  // Sets all pixels to black RGBA
    AHardwareBuffer_unlock(hardwareBufferRGB, nullptr);

    return createFrameData(hardwareBufferRGB);
}

long long generateSessionId() {
    int randomComponent = std::rand();
    long sessionId = randomComponent | sessionCounter++;
    return sessionId;
}

void logStatus(const char* tag, media_status_t status) {
    if (status != AMEDIA_OK) {
        LOGE("Error %s not ok, status: %d", tag, status);
    }
}

void logNull(const char* tag, void* ptr) {
    if (ptr == nullptr) {
        LOGE("Error %s null", tag);
    }
}

void logNegative(const char* tag, int status) {
    if (status < 0) {
        LOGE("Error %s less than zero %d", tag, status);
    }
}
