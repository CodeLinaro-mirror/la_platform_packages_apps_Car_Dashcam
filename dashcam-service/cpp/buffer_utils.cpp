#include "include/buffer_utils.h"
#include "include/frame_utils.h"

#include <cstring>
#include <algorithm>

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

//Scales in place
void scaleBuffer(uint8_t* buffer, int* width, int* height,
                     int targetWidth, int targetHeight) {
    // Calculate scaling factors
    float scaleX = (float) targetWidth / (float) *width;
    float scaleY = (float) targetHeight / (float) *height;

    // Create a temporary buffer to hold the scaled data
    size_t scaledBufferSize = targetWidth * targetHeight * BYTES_PER_PIXEL_RGBA_8888;
    uint8_t* scaledBuffer = new uint8_t[scaledBufferSize];

    // Perform scaling (nearest-neighbor)
    for (int y = 0; y < targetHeight; ++y) {
        for (int x = 0; x < targetWidth; ++x) {
            // Calculate source coordinates based on scaling factors
            int sourceX = (int)(x / scaleX);
            int sourceY = (int)(y / scaleY);

            // Clamp source coordinates within original image bounds
            sourceX = std::min(sourceX, *width - 1);
            sourceY = std::min(sourceY, *height - 1);

            // Copy pixel data from source to temporary buffer
            int sourceIndex = (sourceY * (*width) + sourceX) * BYTES_PER_PIXEL_RGBA_8888;
            int destIndex = (y * targetWidth + x) * BYTES_PER_PIXEL_RGBA_8888;
            memcpy(scaledBuffer + destIndex, buffer + sourceIndex, BYTES_PER_PIXEL_RGBA_8888);
        }
    }

    // Copy the scaled data back to the original buffer (in-place scaling)
    memcpy(buffer, scaledBuffer, scaledBufferSize);

    // Update the width and height
    *width = targetWidth;
    *height = targetHeight;

    // Delete the temporary buffer
    delete[] scaledBuffer;
}


extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_hardwareBufferToBytebufferNative(
        JNIEnv *env, jclass /*thiz*/, jobject hardwardBuffer, jobject byteBuffer) {
    auto* fromBuffer = AHardwareBuffer_fromHardwareBuffer(env, hardwardBuffer);
    auto *const toBuffer = static_cast<uint8_t *>(env->GetDirectBufferAddress(byteBuffer));

    // Check for Null Pointers (with logging)
    if (toBuffer == nullptr) {
        LOGE("ERROR: toBuffer (byteBuffer) is null.");
        return;  // Exit the function if a null pointer is detected
    }

    AHardwareBuffer_Desc bufferDesc{};
    AHardwareBuffer_describe(fromBuffer, &bufferDesc);

    void *rawFromBuffer = nullptr;

    // Lock Hardware Buffer and Check Result (with logging)
    int lockResult = AHardwareBuffer_lock(
            fromBuffer,
            AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN | AHARDWAREBUFFER_USAGE_CPU_WRITE_NEVER, -1,
            nullptr, &rawFromBuffer);

    if (lockResult != 0) {
        LOGE("ERROR: AHardwareBuffer_lock failed with result %d", lockResult);
        return;
    }

    if (rawFromBuffer == nullptr) {
        LOGE( "ERROR: rawFromBuffer is null after lock.");
        AHardwareBuffer_unlock(fromBuffer, nullptr);  // Unlock even in error
        return;
    }

    // Validate Buffer Size (with logging)
    size_t requiredSize = bufferDesc.width * bufferDesc.height * BYTES_PER_PIXEL_RGBA_8888;
    auto bufferSize = static_cast<size_t>(env->GetDirectBufferCapacity(byteBuffer));

    if (bufferSize < requiredSize) {
        LOGE("ERROR: byteBuffer too small.  Needs %zu bytes, has %zu bytes.",requiredSize,
             bufferSize);
        AHardwareBuffer_unlock(fromBuffer, nullptr);
        return;
    }

    // 4. If everything checks out, proceed with the memory copy
    memcpy(toBuffer, rawFromBuffer, requiredSize);
    AHardwareBuffer_unlock(fromBuffer, nullptr);
}

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_byteBufferToHardwareBufferNative(
        JNIEnv* env, jclass /*thiz*/, jobject jHardwareBuffer, jobject byteBuffer, jint width,
        jint height) {
    AHardwareBuffer* buffer = AHardwareBuffer_fromHardwareBuffer(env, jHardwareBuffer);

    // Check for Null Pointers (with logging)
    if (buffer == nullptr) {
        LOGE( "ERROR: AHardwareBuffer is null.");
        return;
    }

    // Validate Image Dimensions (with logging)
    if (width <= 0 || height <= 0) {
        LOGE("ERROR: Invalid image dimensions (width: %d, height: %d).", width, height);
        return;
    }

    // Lock Hardware Buffer and Check Result (with logging)
    void* data = nullptr;
    int lockResult =
            AHardwareBuffer_lock(buffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1, NULL, &data);

    if (lockResult != 0) {
        LOGE("ERROR: AHardwareBuffer_lock failed with result %d", lockResult);
        return;
    }

    if (data == nullptr) {
        LOGE( "ERROR: data pointer is null after lock.");
        AHardwareBuffer_unlock(buffer, NULL);
        return;
    }

    // Get Byte Array and Check for Errors
    jbyte* byteArray = env->GetByteArrayElements(static_cast<jbyteArray>(byteBuffer), nullptr);
    if (byteArray == nullptr) {
        LOGE("ERROR: Failed to get byte array from ByteBuffer.");
        AHardwareBuffer_unlock(buffer, NULL);
        return;
    }

    // Validate Array Size (with logging)
    size_t arrayLength =
            static_cast<size_t>(env->GetArrayLength(static_cast<jbyteArray>(byteBuffer)));
    size_t requiredSize = width * height * 4;  // 4 bytes per pixel (RGBA_8888)

    if (arrayLength < requiredSize) {
        LOGE("ERROR: ByteBuffer too small. Needs %zu bytes, has %zu bytes.",requiredSize,
             arrayLength);
        env->ReleaseByteArrayElements(static_cast<jbyteArray>(byteBuffer), byteArray, JNI_ABORT);
        AHardwareBuffer_unlock(buffer, NULL);
        return;
    }

    // Proceed with the Copy
    memcpy(data, byteArray, requiredSize);

    // Unlock and Release
    AHardwareBuffer_unlock(buffer, NULL);
    env->ReleaseByteArrayElements(static_cast<jbyteArray>(byteBuffer), byteArray, JNI_ABORT);
}

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_hardwareBufferToHardwareBufferNative(
        JNIEnv* env, jclass /*thiz*/, jobject srcHardwareBuffer, jobject dstHardwareBuffer) {
    // Get AHardwareBuffer objects
    AHardwareBuffer* srcBuffer = AHardwareBuffer_fromHardwareBuffer(env, srcHardwareBuffer);
    AHardwareBuffer* dstBuffer = AHardwareBuffer_fromHardwareBuffer(env, dstHardwareBuffer);

    // Check for null pointers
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
        LOGE("ERROR: Failed to lock destination AHardwareBuffer with result %d",dstLockResult);
        AHardwareBuffer_unlock(srcBuffer, nullptr);  // Unlock source buffer in case of error
        return;
    }

    // Calculate buffer size and copy the data
    const size_t bufferSize = srcDesc.width * srcDesc.height * 4;  // Assuming RGBA_8888
    memcpy(dstData, srcData, bufferSize);

    // Unlock both buffers
    AHardwareBuffer_unlock(srcBuffer, nullptr);
    AHardwareBuffer_unlock(dstBuffer, nullptr);
}