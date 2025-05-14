#include "include/color_converter.h"
#include "include/buffer_utils.h"

#include <algorithm>
#include <android/hardware_buffer.h>
#include <android/hardware_buffer_jni.h>
#include <android/imagedecoder.h>
#include <stdexcept>
#include <libyuv.h>
#include <vector>

//-----------------------------------------------------------------------------
//          RGBA HardwareBuffer -> YUV (I420 Planar) ByteBuffer Conversion
//-----------------------------------------------------------------------------
extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_convertRGBAToYuvNative(
        JNIEnv *env,
        jclass /* clazz */,
        jobject hardwareBufferRGBA, // Input: RGBA HardwareBuffer
        jobject yuvByteBufferObj,   // Output: YUV DirectByteBuffer (I420 format)
        jint targetWidth,           // Target width for output YUV (Codec's width)
        jint targetHeight,          // Target height for output YUV (Codec's height)
        jint targetYuvStride) {     // Target Y stride from Codec (bytes) -
                                    // MAY BE IGNORED FOR I420 OUTPUT

    // --- Input Validation ---
    if (!hardwareBufferRGBA || !yuvByteBufferObj) {
        ALOGE("convertRGBAToI420Native: Null buffer jobject");
        return;
    }
    if (targetWidth <= 0 || targetHeight <= 0) {
        ALOGE("convertRGBAToI420Native: Invalid target dims");
        return;
    }
    // I420 requires dimensions divisible by 2
    if (targetWidth % 2 != 0 || targetHeight % 2 != 0) {
        ALOGE("convertRGBAToI420Native: Target dims must be even!");
        return;
    }
    // Target stride might not be relevant if output buffer expects packed I420, but check > 0
    if (targetYuvStride <= 0) {
        ALOGE("convertRGBAToI420Native: Invalid target stride %d", targetYuvStride);
        return;
    }
    // Check passed Y stride >= width
    if (targetYuvStride < targetWidth) {
        ALOGE("convertRGBAToI420Native: Target stride %d < width %d", targetYuvStride, targetWidth);
        return;
    }

    // --- Get Native Handle & Input Desc ---
    AHardwareBuffer *nativeRgbaBuffer = AHardwareBuffer_fromHardwareBuffer(env, hardwareBufferRGBA);
    if (!nativeRgbaBuffer) {
        ALOGE("convertRGBAToI420Native: Failed native input handle");
        return;
    }
    AHardwareBuffer_Desc rgbaDesc;
    AHardwareBuffer_describe(nativeRgbaBuffer, &rgbaDesc);
    int inputWidth = rgbaDesc.width;
    int inputHeight = rgbaDesc.height;
    if (rgbaDesc.format != AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM) {
        ALOGE("convertRGBAToI420Native: Input not RGBA_8888");
        return;
    }
    int inputStrideBytes = rgbaDesc.stride * BYTES_PER_PIXEL_RGBA_8888;

    // --- Lock Input Buffer ---
    void *rgbaDataIn = nullptr;
    int32_t lockResult = AHardwareBuffer_lock(nativeRgbaBuffer,
                                              AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, nullptr,
                                              &rgbaDataIn);
    if (lockResult != 0 || !rgbaDataIn) {
        ALOGE("convertRGBAToI420Native: Failed lock input (res %d, ptr %p)", lockResult,
              rgbaDataIn);
        if (lockResult == 0) AHardwareBuffer_unlock(nativeRgbaBuffer, nullptr);
        return;
    }

    // --- Get Output Buffer Info ---
    uint8_t *yuvDataOut = (uint8_t *) env->GetDirectBufferAddress(yuvByteBufferObj);
    jlong yuvBufferCapacityJ = env->GetDirectBufferCapacity(yuvByteBufferObj);
    if (!yuvDataOut || yuvBufferCapacityJ <= 0) {
        ALOGE("convertRGBAToI420Native: Output BB invalid (ptr %p, cap %lld)", yuvDataOut,
              (long long) yuvBufferCapacityJ);
        AHardwareBuffer_unlock(nativeRgbaBuffer, nullptr);
        return;
    }
    size_t yuvBufferSize = static_cast<size_t>(yuvBufferCapacityJ);

    // --- Check Output Buffer Size (for packed I420 layout) ---
    // I420 strides are typically width for Y, width/2 for U and V.
    const uint32_t dstYStrideBytes = targetWidth;  // Packed Y stride
    const uint32_t dstUVStrideBytes = targetWidth / 2; // Packed UV stride
    size_t yPlaneSize = (size_t) dstYStrideBytes * targetHeight;
    size_t uPlaneSize = (size_t) dstUVStrideBytes * targetHeight / 2;
    size_t vPlaneSize = uPlaneSize; // Same as U plane
    size_t requiredYuvSize = yPlaneSize + uPlaneSize + vPlaneSize;

    if (yuvBufferSize < requiredYuvSize) {
        ALOGE("convertRGBAToI420Native: Output ByteBuffer too small! Req:%zu Has:%zu "
              "(WxH=%dx%d, Packed I420)",requiredYuvSize, yuvBufferSize, targetWidth, targetHeight);
        AHardwareBuffer_unlock(nativeRgbaBuffer, nullptr);
        return;
    }

    // --- Pointers and dimensions ---
    const uint8_t *sourceRgbaData = (const uint8_t *) rgbaDataIn;
    int sourceWidth = inputWidth;
    int sourceHeight = inputHeight;
    int sourceStrideBytes = inputStrideBytes;
    std::vector<uint8_t> scaledRgbaBuffer;

    // --- Scaling (if needed) ---
    if (inputWidth != targetWidth || inputHeight != targetHeight) {
        size_t scaledRgbaSize = (size_t) targetWidth * targetHeight * BYTES_PER_PIXEL_RGBA_8888;
        scaledRgbaBuffer.resize(scaledRgbaSize);
        if (scaledRgbaBuffer.empty() && scaledRgbaSize > 0) {
            ALOGE("Failed scaling alloc (empty)");
            AHardwareBuffer_unlock(nativeRgbaBuffer, nullptr);
            return;
        }
        int scaleResult = libyuv::ARGBScale( /* Assumes ARGB input */
                (const uint8_t *) rgbaDataIn, sourceStrideBytes, sourceWidth, sourceHeight,
                scaledRgbaBuffer.data(), targetWidth * BYTES_PER_PIXEL_RGBA_8888, targetWidth,
                targetHeight,
                libyuv::kFilterBilinear);
        if (scaleResult != 0) {
            ALOGE("ARGBScale failed: %d", scaleResult);
            AHardwareBuffer_unlock(nativeRgbaBuffer, nullptr);
            return;
        }
        sourceRgbaData = scaledRgbaBuffer.data();
        sourceWidth = targetWidth;
        sourceHeight = targetHeight;
        sourceStrideBytes = targetWidth * BYTES_PER_PIXEL_RGBA_8888;
    }

    // --- Format Conversion (ARGB -> I420) ---
    // Define destination plane pointers within the output ByteBuffer
    uint8_t *yPlaneDest = yuvDataOut;
    uint8_t *uPlaneDest = yPlaneDest + yPlaneSize; // U starts after Y
    uint8_t *vPlaneDest = uPlaneDest + uPlaneSize; // V starts after U

    // *** ASSUMES input HWBuffer locks to ABGR [R,G,B,A]. ***
    int convertResult = libyuv::ABGRToI420(
            sourceRgbaData, sourceStrideBytes, // Input ARGB data & stride
            yPlaneDest, dstYStrideBytes,       // Dest Y plane & its stride (packed)
            uPlaneDest, dstUVStrideBytes,      // Dest U plane & its stride (packed)
            vPlaneDest, dstUVStrideBytes,      // Dest V plane & its stride (packed)
            sourceWidth, sourceHeight          // Use source (potentially scaled) dimensions
    );

    // --- Unlock Input Buffer ---
    AHardwareBuffer_unlock(nativeRgbaBuffer, nullptr);
}

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_convertYUVToRGBANative(
        JNIEnv *env,
        jclass /* clazz */,
        jobject inputBuffer,
        jint inputFormat,
        jint inputHeight,
        jobject outputBuffer,
        jint outputWidth,
        jint outputHeight) {

    // Get native handles
    AHardwareBuffer *nativeInputBuffer = AHardwareBuffer_fromHardwareBuffer(env, inputBuffer);
    AHardwareBuffer *nativeOutputBuffer = AHardwareBuffer_fromHardwareBuffer(env, outputBuffer);

    if (!nativeInputBuffer || !nativeOutputBuffer) {
        ALOGE("convertYUVToRGBANative: Null buffer pointers!");
        // Note: No need to release null pointers
        return;
    }

    // Get dimensions and format from the input HardwareBuffer description
    AHardwareBuffer_Desc inputDesc;
    AHardwareBuffer_describe(nativeInputBuffer, &inputDesc);

    // Lock buffers
    void *inputData = nullptr;
    void *outputData = nullptr;
    int32_t fence = -1; // No fence initially

    // Lock Input for reading
    int32_t result = AHardwareBuffer_lock(nativeInputBuffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN,
                                          fence, nullptr, &inputData);
    if (result != 0) {
        ALOGE("convertYUVToRGBANative: AHardwareBuffer_lock (input) failed: %d", result);
        return;
    }

    // Lock Output for writing
    result = AHardwareBuffer_lock(nativeOutputBuffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN,
                                  fence, nullptr, &outputData);
    if (result != 0) {
        ALOGE("convertYUVToRGBANative: AHardwareBuffer_lock (output) failed: %d", result);
        AHardwareBuffer_unlock(nativeInputBuffer, nullptr); // Unlock input successfully locked
        return;
    }

    result = -1; // Initialize result to indicate failure

    switch (inputFormat) {
        // YUV_420_888 usually means NV12 or NV21 on Android Camera2
        case AHARDWAREBUFFER_FORMAT_Y8Cb8Cr8_420: { // android.graphics.ImageFormat.YUV_420_888
            const auto *yPlane = (const uint8_t *) inputData;
            const auto yStride = inputDesc.stride;
            const uint8_t *uvPlane = yPlane + yStride * inputHeight; // Correct for NV12/NV21
            const int uvStride = yStride; // Usually same stride for UV plane

            // Try NV12 first
            result = libyuv::NV12ToARGB(
                    yPlane, yStride,
                    uvPlane, uvStride,
                    (uint8_t *) outputData, outputWidth * BYTES_PER_PIXEL_RGBA_8888,
                    outputWidth, outputHeight);

            if (result != 0) {
                // Try NV21 next
                result = libyuv::NV21ToARGB(
                        yPlane, yStride,
                        uvPlane, uvStride, // Pointers are same, libyuv handles VU vs UV order
                        (uint8_t *) outputData, outputWidth * BYTES_PER_PIXEL_RGBA_8888,
                        outputWidth, outputHeight);
            }
            break;
        }

        case AHARDWAREBUFFER_FORMAT_R5G6B5_UNORM: // RGB_565
            result = libyuv::RGB565ToARGB( // libyuv uses ABGR output for this
                    (const uint8_t *) inputData, inputDesc.stride * 2, // Stride in bytes
                    (uint8_t *) outputData, outputWidth * BYTES_PER_PIXEL_RGBA_8888,
                    outputWidth, outputHeight);
            break;

        case AHARDWAREBUFFER_FORMAT_R8G8B8_UNORM: // RGB_888
            result = libyuv::RGB24ToARGB(
                    (const uint8_t *) inputData, inputDesc.stride * 3, // Stride in bytes
                    (uint8_t *) outputData, outputWidth * BYTES_PER_PIXEL_RGBA_8888,
                    outputWidth, outputHeight);
            break;

        case AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM: // RGBA_8888
            result = libyuv::ARGBCopy( // Use ARGBCopy if layout matches
                    (const uint8_t *) inputData, inputDesc.stride * BYTES_PER_PIXEL_RGBA_8888,
                    (uint8_t *) outputData, outputWidth * BYTES_PER_PIXEL_RGBA_8888,
                    outputWidth, outputHeight);
            break;

        default:
            ALOGE("convertYUVToRGBANative: Unsupported input format %d (0x%X)", inputFormat,
                  inputFormat);
            result = -1;
    }

    if (result != 0) {
        ALOGE("convertYUVToRGBANative: libyuv conversion failed with error %d for format %d",
              result, inputFormat);
    }

    AHardwareBuffer_unlock(nativeOutputBuffer, nullptr);
    AHardwareBuffer_unlock(nativeInputBuffer, nullptr);
}
