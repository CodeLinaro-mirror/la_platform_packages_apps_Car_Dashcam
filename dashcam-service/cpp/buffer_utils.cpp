#include "include/buffer_utils.h"

#include <vector>
#include <cstdint>
#include <cstddef>
#include <cstring>
#include <stdexcept>

#include <android/hardware_buffer.h>
#include <android/hardware_buffer_jni.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <android/log.h>
#include <jni.h>

#include <libyuv.h>

int getBytesPerPixel(int format) {
    switch (format) {
        case AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM:
            return 4;
        case AHARDWAREBUFFER_FORMAT_R5G6B5_UNORM:
            return 2;
        case AHARDWAREBUFFER_FORMAT_R8G8B8_UNORM:
            return 3;
        case AHARDWAREBUFFER_FORMAT_Y8Cb8Cr8_420:
            return 1; // For Y plane, UV planes are accessed separately
        default:
            ALOGE("getBytesPerPixel: Unsupported format %d", format);
            return 0; // Indicate error
    }
}

//Scales
void scaleBufferCopy(void *destBuffer, int destWidth, int destHeight, int destStride,
                     void *sourceBuffer, int sourceWidth, int sourceHeight, int sourceStride,
                     int format) {

    int bytesPerPixel = getBytesPerPixel(format);

    if (bytesPerPixel == 0) {
        ALOGE("scaleBufferCopy: Invalid format provided.");
        return;
    }

    // Handle YUV by scaling the Y plane
    if (format == AHARDWAREBUFFER_FORMAT_Y8Cb8Cr8_420) {
        // Calculate scaling factors
        float scaleX = (float) destWidth / (float) sourceWidth;
        float scaleY = (float) destHeight / (float) sourceHeight;

        // Iterate over destination Y plane
        for (int y = 0; y < destHeight; y++) {
            for (int x = 0; x < destWidth; x++) {
                int sourceX = (int) ((float) x / scaleX);
                int sourceY = (int) ((float) y / scaleY);
                sourceX = std::min(sourceX, sourceWidth - 1);
                sourceY = std::min(sourceY, sourceHeight - 1);

                int sourceIndex = (sourceY * sourceStride + sourceX);
                int destIndex = (y * destStride + x);

                *((uint8_t *) destBuffer + destIndex) = *((uint8_t *) sourceBuffer + sourceIndex);
            }
        }
        // UV planes would need separate scaling if a different size is required
    } else {
        // Calculate scaling factors
        float scaleX = (float) destWidth / (float) sourceWidth;
        float scaleY = (float) destHeight / (float) sourceHeight;

        // Iterate over destination pixels
        for (int y = 0; y < destHeight; y++) {
            for (int x = 0; x < destWidth; x++) {
                // Calculate source coordinates
                int sourceX = (int) ((float) x / scaleX);
                int sourceY = (int) ((float) y / scaleY);
                sourceX = std::min(sourceX, sourceWidth - 1);
                sourceY = std::min(sourceY, sourceHeight - 1);

                // Copy pixel data
                int sourceIndex = (sourceY * sourceStride + sourceX) * bytesPerPixel;
                int destIndex = (y * destStride + x) * bytesPerPixel;

                memcpy((uint8_t *) destBuffer + destIndex, (uint8_t *) sourceBuffer + sourceIndex,
                       bytesPerPixel);
            }
        }
    }
}

/**
 * Copies data between two compatible AHardwareBuffers using libyuv,
 * respecting strides and preserving the format (including UV/VU order for YUV).
 */
extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_hardwareBufferToHardwareBufferNative(
        JNIEnv *env, jclass /*thiz*/, jobject srcHardwareBuffer, jobject dstHardwareBuffer) {

    // --- 1. Get Native Handles ---
    AHardwareBuffer *srcBuffer = AHardwareBuffer_fromHardwareBuffer(env, srcHardwareBuffer);
    AHardwareBuffer *dstBuffer = AHardwareBuffer_fromHardwareBuffer(env, dstHardwareBuffer);

    if (!srcBuffer || !dstBuffer) {
        ALOGE("hardwareBufferToHardwareBufferNative: "
              "Source or destination AHardwareBuffer is null.");
        return;
    }

    // --- 2. Get Descriptions & Check Compatibility ---
    AHardwareBuffer_Desc srcDesc;
    AHardwareBuffer_describe(srcBuffer, &srcDesc);
    AHardwareBuffer_Desc dstDesc;
    AHardwareBuffer_describe(dstBuffer, &dstDesc);

    // Dimensions, format, and layers must match for a direct copy. Strides can differ.
    if (srcDesc.width != dstDesc.width || srcDesc.height != dstDesc.height ||
        srcDesc.format != dstDesc.format || srcDesc.layers != dstDesc.layers) {
        ALOGE("ERROR: HWBuffer->HWBuffer copy: Source and destination buffer mismatch! "
              "Src(W:%u H:%u F:%u L:%u) Dst(W:%u H:%u F:%u L:%u)",
              srcDesc.width, srcDesc.height, srcDesc.format, srcDesc.layers,
              dstDesc.width, dstDesc.height, dstDesc.format, dstDesc.layers);
        return;
    }
    // Basic dimension sanity check
    if (srcDesc.width <= 0 || srcDesc.height <= 0 || srcDesc.stride <= 0 || dstDesc.stride <= 0) {
        ALOGE("ERROR: HWBuffer->HWBuffer copy: Invalid buffer dimensions/strides. "
              "Src(W:%u H:%u S:%u) Dst(S:%u)",
              srcDesc.width, srcDesc.height, srcDesc.stride, dstDesc.stride);
        return;
    }
    // YUV formats require even height
    if (srcDesc.format == AHARDWAREBUFFER_FORMAT_Y8Cb8Cr8_420 && (srcDesc.height % 2 != 0)) {
        ALOGE("ERROR: HWBuffer->HWBuffer copy: YUV height must be even (is %u)", srcDesc.height);
        return;
    }

    // --- 3. Lock Buffers ---
    void *srcData = nullptr;
    int srcLockResult = AHardwareBuffer_lock(
            srcBuffer,
            AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, // Source for reading
            -1, nullptr, &srcData);
    if (srcLockResult != 0 || !srcData) {
        ALOGE("ERROR: HWBuffer->HWBuffer copy: Failed to lock source buffer (result %d, data %p)",
              srcLockResult, srcData);
        // No need to unlock if lock failed or data is null
        if (srcLockResult == 0 && !srcData) AHardwareBuffer_unlock(srcBuffer, nullptr);
        return;
    }

    void *dstData = nullptr;
    int dstLockResult = AHardwareBuffer_lock(
            dstBuffer,
            AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, // Destination for writing
            -1, nullptr, &dstData);
    if (dstLockResult != 0 || !dstData) {
        ALOGE("ERROR: HWBuffer->HWBuffer copy: Failed to lock destination buffer "
              "(result %d, data %p)", dstLockResult, dstData);
        AHardwareBuffer_unlock(srcBuffer, nullptr); // Unlock source before returning
        if (dstLockResult == 0 && !dstData) AHardwareBuffer_unlock(dstBuffer, nullptr);
        return;
    }

    // --- 4. Perform Copy using libyuv (Handles Strides) ---
    int copyResult = -1; // libyuv result status
    const uint8_t *srcPtr = static_cast<const uint8_t *>(srcData);
    uint8_t *dstPtr = static_cast<uint8_t *>(dstData);
    const uint32_t width = srcDesc.width;
    const uint32_t height = srcDesc.height;

    switch (srcDesc.format) {
        case AHARDWAREBUFFER_FORMAT_Y8Cb8Cr8_420: {
            // Use NV12Copy for semi-planar data. Preserves UV/VU order. Handles strides.
            const uint32_t srcYStride = srcDesc.stride;
            const uint32_t srcUVStride = srcDesc.stride;
            const uint8_t *srcY = srcPtr;
            const uint8_t *srcUV_VU = srcPtr + (size_t) srcYStride * height; // Start of chroma

            const uint32_t dstYStride = dstDesc.stride;
            const uint32_t dstUVStride = dstDesc.stride;
            uint8_t *dstY = dstPtr;
            uint8_t *dstUV_VU = dstPtr + (size_t) dstYStride * height; // Start of dest chroma

            copyResult = libyuv::NV12Copy(
                    srcY, srcYStride,
                    srcUV_VU, srcUVStride, // Source Y and Chroma planes/strides
                    dstY, dstYStride,
                    dstUV_VU, dstUVStride, // Dest Y and Chroma planes/strides
                    width, height);
            break;
        }

        case AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM: { // RGBA_8888
            const uint32_t srcStrideBytes = srcDesc.stride * BYTES_PER_PIXEL_RGBA_8888;
            const uint32_t dstStrideBytes = dstDesc.stride * BYTES_PER_PIXEL_RGBA_8888;
            // ARGBCopy assumes compatible ARGB/RGBA layout. Adjust if specific byte swap needed.
            copyResult = libyuv::ARGBCopy(
                    srcPtr, srcStrideBytes,
                    dstPtr, dstStrideBytes,
                    width, height);
            break;
        }

        case AHARDWAREBUFFER_FORMAT_R8G8B8_UNORM: { // RGB_888
            const uint32_t srcStrideBytes = srcDesc.stride * BYTES_PER_PIXEL_RGB_888;
            const uint32_t widthBytes = width * BYTES_PER_PIXEL_RGB_888; // Bytes to copy per row
            const uint32_t dstStrideBytes = dstDesc.stride * BYTES_PER_PIXEL_RGB_888;
            libyuv::CopyPlane(srcPtr, srcStrideBytes,
                              dstPtr, dstStrideBytes,
                              widthBytes, height);
            copyResult = 0; // CopyPlane is void, assume success
            break;
        }

        case AHARDWAREBUFFER_FORMAT_R5G6B5_UNORM: { // RGB_565
            const uint32_t srcStrideBytes = srcDesc.stride * BYTES_PER_PIXEL_RGB_565;
            const uint32_t widthBytes = width * BYTES_PER_PIXEL_RGB_565; // Bytes to copy per row
            const uint32_t dstStrideBytes = dstDesc.stride * BYTES_PER_PIXEL_RGB_565;
            libyuv::CopyPlane(srcPtr, srcStrideBytes,
                              dstPtr, dstStrideBytes,
                              widthBytes, height);
            copyResult = 0; // CopyPlane is void
            break;
        }
        default:
            ALOGE("ERROR: Unsupported format %d for HWBuffer to HWBuffer copy", srcDesc.format);
            copyResult = -1; // Indicate error
    }

    // --- 5. Unlock Buffers ---
    AHardwareBuffer_unlock(srcBuffer, nullptr);
    AHardwareBuffer_unlock(dstBuffer, nullptr);
}

//-----------------------------------------------------------------------------
//          Generic HardwareBuffer -> Packed ByteBuffer Copy/Conversion
//-----------------------------------------------------------------------------
/**
 * Copies/Converts data from an AHardwareBuffer to a Direct ByteBuffer using libyuv.
 * Handles strides correctly.
 * Converts YUV source (assuming NV21) to I420 format for codec.
 * Assumes destination ByteBuffer expects packed data layout based on width.
 */
extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_hardwareBufferToBytebufferNative(
        JNIEnv *env, jclass /*thiz*/,
        jobject hardwareBuffer,     // Source HardwareBuffer (Any supported format)
        jobject byteBuffer,         // Destination DirectByteBuffer
        jint codecYStrideBytes) { // Codec's expected Y stride (bytes) - MAY BE IGNORED FOR I420

    // --- 1. Input Validation & Handle Acquisition ---
    if (!hardwareBuffer || !byteBuffer) {
        ALOGE("HWBuffer->BB: Null jobject");
        return;
    }
    // Codec stride isn't strictly needed if outputting packed I420, but check > 0
    if (codecYStrideBytes <= 0) {
        ALOGE("HWBuffer->BB: Invalid codec stride %d (unused for I420 out)",
              codecYStrideBytes); /* Maybe allow? return for now*/ return;
    }
    AHardwareBuffer *nativeBuffer = AHardwareBuffer_fromHardwareBuffer(env, hardwareBuffer);
    if (!nativeBuffer) {
        ALOGE("HWBuffer->BB: Failed get native handle");
        return;
    }
    uint8_t *dstData = static_cast<uint8_t *>(env->GetDirectBufferAddress(byteBuffer));
    jlong dstCapacityJ = env->GetDirectBufferCapacity(byteBuffer);
    if (!dstData || dstCapacityJ <= 0) {
        ALOGE("HWBuffer->BB: Output BB invalid (ptr %p, cap %lld)", dstData,
              (long long) dstCapacityJ);
        return;
    }
    size_t dstCapacity = static_cast<size_t>(dstCapacityJ);

    // --- 2. Get Buffer Description ---
    AHardwareBuffer_Desc bufferDesc{};
    AHardwareBuffer_describe(nativeBuffer, &bufferDesc);
    if (bufferDesc.width <= 0 || bufferDesc.height <= 0 || bufferDesc.stride <= 0) {
        ALOGE("HWBuffer->BB: Invalid source dims/stride");
        return;
    }
    // I420 output requires width&height divisible by 2
    if (bufferDesc.width % 2 != 0 || bufferDesc.height % 2 != 0) {
        ALOGE("HWBuffer->BB: Dimensions W:%u H:%u must be even for I420 output", bufferDesc.width,
              bufferDesc.height);
        return;
    }

    // --- 3. Lock Input Buffer ---
    void *srcData = nullptr;
    int lockResult = AHardwareBuffer_lock(nativeBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN |
                                                        AHARDWAREBUFFER_USAGE_CPU_WRITE_NEVER, -1,
                                          nullptr, &srcData);
    if (lockResult != 0 || !srcData) {
        ALOGE("HWBuffer->BB: Failed lock input (res %d, ptr %p)", lockResult, srcData);
        if (lockResult == 0) AHardwareBuffer_unlock(nativeBuffer, nullptr);
        return;
    }
    const uint8_t *srcPtr = static_cast<const uint8_t *>(srcData);
    uint8_t *dstPtr = dstData;
    int copyResult = -1;
    bool success = false;
    const uint32_t width = bufferDesc.width;
    const uint32_t height = bufferDesc.height;


    // --- 4. Calculate Required Size & Check Capacity (Based on Destination Packed Layout) ---
    size_t requiredDstSize = 0;
    uint32_t dstUsedStrideBytes = 0; // Effective stride used for libyuv output

    switch (bufferDesc.format) {
        case AHARDWAREBUFFER_FORMAT_Y8Cb8Cr8_420: {
            // Required size for packed I420 output
            dstUsedStrideBytes = width; // Y stride = width
            uint32_t dstUVStrideBytes = width / 2; // U/V stride = width / 2
            requiredDstSize = (size_t) dstUsedStrideBytes * height +       // Y plane
                              (size_t) dstUVStrideBytes * height / 2 * 2;  // U plane + V plane
            break;
        }
            // --- RGBx cases calculate packed size ---
        case AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM: {
            dstUsedStrideBytes = width * BYTES_PER_PIXEL_RGBA_8888;
            requiredDstSize = (size_t) dstUsedStrideBytes * height;
            break;
        }
        case AHARDWAREBUFFER_FORMAT_R8G8B8_UNORM: {
            dstUsedStrideBytes = width * BYTES_PER_PIXEL_RGB_888;
            requiredDstSize = (size_t) dstUsedStrideBytes * height;
            break;
        }
        case AHARDWAREBUFFER_FORMAT_R5G6B5_UNORM: {
            dstUsedStrideBytes = width * BYTES_PER_PIXEL_RGB_565;
            requiredDstSize = (size_t) dstUsedStrideBytes * height;
            break;
        }
        default:
            ALOGE("Unsupported format %d", bufferDesc.format);
            AHardwareBuffer_unlock(nativeBuffer, nullptr);
            return;
    }

    if (dstCapacity < requiredDstSize) {
        ALOGE("Destination BB too small. Needs %zu, has %zu. Fmt:%d WxH:%ux%u DstStride:%u",
              requiredDstSize, dstCapacity, bufferDesc.format, width, height, dstUsedStrideBytes);
        AHardwareBuffer_unlock(nativeBuffer, nullptr);
        return;
    }


    // --- 5. Perform Copy/Conversion using libyuv ---
    switch (bufferDesc.format) {
        case AHARDWAREBUFFER_FORMAT_Y8Cb8Cr8_420: {
            // Source strides and plane pointers
            const uint32_t srcYStride = bufferDesc.stride;
            const uint32_t srcUVStride = bufferDesc.stride; // NV21 VU stride
            const uint8_t *srcY = srcPtr;
            const uint8_t *srcVU = srcPtr + (size_t) srcYStride * height; // Assuming NV21 source

            // Destination plane pointers and strides for I420 (packed)
            uint8_t *dstY = dstPtr;
            const uint32_t dstYStride = width; // Packed I420 Y stride
            const uint32_t dstUVStride = width / 2; // Packed I420 U/V stride
            uint8_t *dstU = dstY + (size_t) dstYStride * height;
            uint8_t *dstV = dstU + (size_t) dstUVStride * height / 2;

            // *** Perform NV21 -> I420 conversion ***
            copyResult = libyuv::NV21ToI420(
                    srcY, srcYStride,    // Source Y plane, stride
                    srcVU, srcUVStride,  // Source VU plane (NV21), stride
                    dstY, dstYStride,    // Dest Y plane, stride
                    dstU, dstUVStride,   // Dest U plane, stride
                    dstV, dstUVStride,   // Dest V plane, stride
                    width, height);
            // NOTE: If source is NV12, use NV12ToI420 instead. Still assumes source is NV21.
            break;
        }

            // --- RGBx cases remain the same (copying to packed buffer) ---
        case AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM: {
            const uint32_t srcStrideBytes = bufferDesc.stride * BYTES_PER_PIXEL_RGBA_8888;
            copyResult = libyuv::ARGBCopy(srcPtr, srcStrideBytes, dstPtr, dstUsedStrideBytes, width,
                                          height);
            break;
        }
        case AHARDWAREBUFFER_FORMAT_R8G8B8_UNORM: {
            const uint32_t srcStrideBytes = bufferDesc.stride * BYTES_PER_PIXEL_RGB_888;
            const uint32_t widthBytes = width * BYTES_PER_PIXEL_RGB_888;
            libyuv::CopyPlane(srcPtr, srcStrideBytes, dstPtr, dstUsedStrideBytes, widthBytes,
                              height);
            copyResult = 0;
            break;
        }
        case AHARDWAREBUFFER_FORMAT_R5G6B5_UNORM: {
            const uint32_t srcStrideBytes = bufferDesc.stride * BYTES_PER_PIXEL_RGB_565;
            const uint32_t widthBytes = width * BYTES_PER_PIXEL_RGB_565;
            libyuv::CopyPlane(srcPtr, srcStrideBytes, dstPtr, dstUsedStrideBytes, widthBytes,
                              height);
            copyResult = 0;
            break;
        }
    }

    // --- 6. Check Result & Unlock ---
    AHardwareBuffer_unlock(nativeBuffer, nullptr);
}

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_renderRGBAHardwareBufferToSurfaceNative(
        JNIEnv *env,
        jclass /* this */,
        jobject
        hardwareBufferRGB,
        jobject surface) {
    // Get native handles
    AHardwareBuffer *nativeHardwareBuffer = AHardwareBuffer_fromHardwareBuffer(env,
                                                                               hardwareBufferRGB);
    ANativeWindow *nativeWindow = ANativeWindow_fromSurface(env, surface);

    if (ANativeWindow_getWidth(nativeWindow) <= 0
        || ANativeWindow_getHeight(nativeWindow) <= 0) {
        ALOGE("renderHardwareBufferToSurface: Invalid ANativeWindow dimensions!");
        if (nativeWindow) {
            ANativeWindow_release(nativeWindow);
        }
        return;
    }

    // Error handling
    if (!nativeHardwareBuffer || !nativeWindow) {
        ALOGE("renderHardwareBufferToSurface: Invalid native handles!");
        if (nativeWindow) {
            ANativeWindow_release(nativeWindow);
        }
        return;
    }

    // Get dimensions and format from the HardwareBuffer2q
    AHardwareBuffer_Desc bufferDesc;
    AHardwareBuffer_describe(nativeHardwareBuffer, &bufferDesc);
    if (bufferDesc.width <= 0 || bufferDesc.height <= 0 || bufferDesc.stride <= 0) {
        ALOGE("renderHardwareBufferToSurface: Invalid HardwareBuffer dimensions!");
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
            hardwareBufferFormat
    );

    // Error handling for ANativeWindow_setBuffersGeometry - Log the error code
    if (result != 0) {
        ALOGE("renderHardwareBufferToSurface: ANativeWindow_setBuffersGeometry failed with "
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
        ALOGE("renderHardwareBufferToSurface: ANativeWindow_lock failed with error %d", result);
        ANativeWindow_release(nativeWindow);
        return;
    }

    // Copy HardwareBuffer to acquired buffer
    void *src = nullptr;
    result = AHardwareBuffer_lock(nativeHardwareBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1,
                                  nullptr, &src);

    // Error handling for AHardwareBuffer_lock - Log the error code
    if (result != 0) {
        ALOGE("renderHardwareBufferToSurface: AHardwareBuffer_lock failed with error %d", result);
        // Unlock the window even if locking the buffer failed
        ANativeWindow_unlockAndPost(nativeWindow);
        ANativeWindow_release(nativeWindow);
        return;
    }

    // Log before memcpy - Check for null pointers and buffer sizes
    size_t copySize = outBuffer.stride * outBuffer.height * BYTES_PER_PIXEL_RGBA_8888;

    if (outBuffer.bits == nullptr) {
        ALOGE("outBuffer.bits Null pointer detected before memcpy!");
        AHardwareBuffer_unlock(nativeHardwareBuffer, nullptr);
        ANativeWindow_unlockAndPost(nativeWindow);
        ANativeWindow_release(nativeWindow);
        return;
    }

    if (src == nullptr) {
        ALOGE("src Null pointer detected before memcpy!");
        AHardwareBuffer_unlock(nativeHardwareBuffer, nullptr);
        ANativeWindow_unlockAndPost(nativeWindow);
        ANativeWindow_release(nativeWindow);
        return;
    }

    if (outBuffer.width != hardwareBufferWidth || outBuffer.height != hardwareBufferHeight) {
        scaleBufferCopy(outBuffer.bits, outBuffer.width, outBuffer.height, outBuffer.stride,
                        nativeHardwareBuffer, hardwareBufferWidth, hardwareBufferHeight,
                        hardwareBufferStride, hardwareBufferFormat);
    } else {
        memcpy(outBuffer.bits, src, copySize);
    }

    ANativeWindow_unlockAndPost(nativeWindow);
    AHardwareBuffer_unlock(nativeHardwareBuffer, nullptr);
    ANativeWindow_release(nativeWindow);
}
