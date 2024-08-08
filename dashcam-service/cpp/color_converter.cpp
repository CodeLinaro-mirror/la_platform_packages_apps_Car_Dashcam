#include "include/color_converter.h"
#include "include/frame_utils.h"
#include "include/buffer_utils.h"

#include <algorithm>

#include <android/hardware_buffer_jni.h>
#include <android/log.h>

#include <libyuv.h>

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_convertRgbToYuvNative(
        JNIEnv* env,
        jclass /* clazz */,
        jobject rgbBuffer,
        jint rgbWidth,
        jint rgbHeight,
        jobject yuvBuffer,
        jint yuvWidth,
        jint yuvHeight) {

    // Get byte buffers and their sizes
    uint8_t* rgbData = (uint8_t*)env->GetDirectBufferAddress(rgbBuffer);
    uint8_t* yuvData = (uint8_t*)env->GetDirectBufferAddress(yuvBuffer);

    size_t rgbBufferSize = (size_t)env->GetDirectBufferCapacity(rgbBuffer);
    size_t yuvBufferSize = (size_t)env->GetDirectBufferCapacity(yuvBuffer);

    // Error handling for null pointers
    if (!rgbData || !yuvData) {
        LOGE("convertRgbToYuvNative: Null buffer pointers!");
        return;
    }

    // Error handling for buffer sizes (before scaling)
    if (rgbBufferSize < rgbWidth * rgbHeight * BYTES_PER_PIXEL_RGBA_8888) {
        LOGE("convertRgbToYuvNative: rgbBuffer too small!");
        return;
    }

    if (rgbWidth != yuvWidth || rgbHeight != yuvHeight) {
        scaleBuffer(rgbData, &rgbWidth, &rgbHeight, yuvWidth, yuvHeight);
    }

    // Recalculate YUV plane sizes based on (potentially scaled) dimensions
    size_t ySize = yuvWidth * yuvHeight;
    size_t chroma = ySize / 4;
    size_t vSize = chroma;

    // Error handling for buffer sizes (after scaling)
    if (yuvBufferSize < ySize + chroma + vSize) {
        LOGE("convertRgbToYuvNative: yuvBuffer too small after scaling!");
        return;
    }

    // Convert scaled RGBA to I420 (YUV 4:2:0) using libyuv
    int result = libyuv::ABGRToI420(
            rgbData, rgbWidth * BYTES_PER_PIXEL_RGBA_8888,
            yuvData, yuvWidth,
            yuvData + ySize, yuvWidth / 2,
            yuvData + ySize + chroma, yuvWidth / 2,
            rgbWidth, rgbHeight
    );

    if (result != 0) {
        LOGE("convertRgbToYuvNative: libyuv conversion failed with error %d", result);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_convertHardwareBufferToYuvNative(
        JNIEnv* env,
        jclass /* clazz */,
        jobject hardwareBufferRGB,
        jint rgbWidth,
        jint rgbHeight,
        jobject yuvBuffer,
        jint yuvWidth,
        jint yuvHeight,
        jint yuvStride) {

    // Get native handles
    AHardwareBuffer* nativeHardwareBuffer = AHardwareBuffer_fromHardwareBuffer(env,
                                                                               hardwareBufferRGB);

    // Error handling for null pointers
    if (!nativeHardwareBuffer) {
        LOGE("convertHardwareBufferToYuvNative: Null hardwareBuffer pointer!");
        return;
    }

    // Get dimensions from the HardwareBuffer
    AHardwareBuffer_Desc bufferDesc;
    AHardwareBuffer_describe(nativeHardwareBuffer, &bufferDesc);
    int32_t hardwareBufferWidth = bufferDesc.width;
    int32_t hardwareBufferHeight = bufferDesc.height;

    // Lock the HardwareBuffer for reading
    void* src = nullptr;
    int32_t result = AHardwareBuffer_lock(nativeHardwareBuffer,
                                          AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, nullptr, &src);
    if (result != 0) {
        LOGE("convertHardwareBufferToYuvNative: AHardwareBuffer_lock failed with error %d", result);
        return;
    }

    // Get byte buffer and its size for YUV output
    uint8_t* yuvData = (uint8_t*)env->GetDirectBufferAddress(yuvBuffer);
    size_t yuvBufferSize = (size_t)env->GetDirectBufferCapacity(yuvBuffer);

    // Error handling for null pointer and buffer sizes (before scaling)
    if (!yuvData) {
        LOGE("convertHardwareBufferToYuvNative: Null yuvBuffer pointer!");
        AHardwareBuffer_unlock(nativeHardwareBuffer, nullptr);
        return;
    }

    //Scales srcWidth and srcHeight as well
    if (rgbWidth != yuvWidth || rgbHeight != yuvHeight) {
        scaleBuffer((uint8_t*) src, &rgbWidth, &rgbHeight, yuvWidth, yuvHeight);
    }

    // Recalculate YUV plane sizes based on (potentially scaled) dimensions
    size_t ySize = yuvWidth * yuvHeight;
    size_t chroma = ySize / 4;
    size_t vSize = chroma;

    // Error handling for buffer sizes (after scaling)
    if (yuvBufferSize < ySize + chroma + vSize) {
        LOGE("convertRgbToYuvNative: yuvBuffer too small after scaling!");
        AHardwareBuffer_unlock(nativeHardwareBuffer, nullptr);
        return;
    }

    // Convert scaled ARGB to I420 (YUV 4:2:0) using libyuv
    result = libyuv::ABGRToI420(
        (const uint8_t*)src, rgbWidth * BYTES_PER_PIXEL_RGBA_8888,
        yuvData, yuvStride,
        yuvData + ySize, yuvStride / 2,
        yuvData + ySize + chroma, yuvStride / 2,
        rgbWidth, rgbHeight
    );

    if (result != 0) {
        LOGE("convertHardwareBufferToYuvNative: libyuv conversion failed with error %d", result);
    }

    // Cleanup
    AHardwareBuffer_unlock(nativeHardwareBuffer, nullptr);
}

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_convertImageToRGBANative(
        JNIEnv* env,
        jclass /* clazz */,
        jobject inputBuffer,
        jint inputFormat,
        jint inputWidth,
        jint inputHeight,
        jobject outputBuffer,
        jint outputWidth,
        jint outputHeight) {

    // Get native handles for input and output HardwareBuffers
    AHardwareBuffer* nativeInputBuffer = AHardwareBuffer_fromHardwareBuffer(env, inputBuffer);
    AHardwareBuffer* nativeOutputBuffer = AHardwareBuffer_fromHardwareBuffer(env, outputBuffer);

    // Error handling for null pointers
    if (!nativeInputBuffer || !nativeOutputBuffer) {
        LOGE("convertImageToRGBANative: Null buffer pointers!");
        return;
    }

    // Get dimensions and format from the input HardwareBuffer
    AHardwareBuffer_Desc inputDesc;
    AHardwareBuffer_describe(nativeInputBuffer, &inputDesc);

    // Lock the HardwareBuffers for reading and writing
    void* inputData = nullptr;
    void* outputData = nullptr;
    int32_t result = AHardwareBuffer_lock(nativeInputBuffer,AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN,
                                          -1, nullptr, &inputData);
    if (result != 0) {
        LOGE("convertImageToRGBANative: AHardwareBuffer_lock (input) failed with error %d", result);
        return;
    }

    result = AHardwareBuffer_lock(nativeOutputBuffer,
                                  AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1, nullptr, &outputData);
    if (result != 0) {
        LOGE("convertImageToRGBANative: AHardwareBuffer_lock (output) failed with error %d",
             result);
        AHardwareBuffer_unlock(nativeInputBuffer, nullptr); // Unlock the input buffer
        return;
    }

    // Perform color conversion based on input format
    switch (inputFormat) {
        case AHARDWAREBUFFER_FORMAT_Y8Cb8Cr8_420:
            // Convert YUV_420_888 to RGBA
            result = libyuv::I420ToABGR(
                    (const uint8_t*)inputData, inputWidth,
                    (const uint8_t*)inputData + inputWidth * inputHeight, inputWidth / 2,
                    (const uint8_t*)inputData + inputWidth * inputHeight * 5 / 4, inputWidth / 2,
                    (uint8_t*)outputData, outputWidth * BYTES_PER_PIXEL_RGBA_8888,
                    outputWidth, outputHeight
            );
            break;

        case AHARDWAREBUFFER_FORMAT_R5G6B5_UNORM:
            // Convert RGB_565 to RGBA
            result = libyuv::RGB565ToARGB(
                    (const uint8_t*)inputData, inputWidth * 2, // 2 bytes per pixel for RGB_565
                    (uint8_t*)outputData, outputWidth * BYTES_PER_PIXEL_RGBA_8888,
                    outputWidth, outputHeight
            );
            break;

        case AHARDWAREBUFFER_FORMAT_BLOB: // Assuming JPEG
            LOGE("convertImageToRGBANative: JPEG decoding not implemented yet!");
            break;

        case AHARDWAREBUFFER_FORMAT_R8G8B8_UNORM:
            result = libyuv::RGB24ToARGB(
                (const uint8_t*) inputData, inputWidth * 3,
                (uint8_t*) outputData, outputWidth * 4,
                outputWidth, outputHeight
            );
            break;

        case AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM:
            // No conversion needed, just copy
            result = libyuv::ARGBCopy(
                (const uint8_t*) inputData, inputWidth * 4,
                (uint8_t*) outputData, outputWidth * 4,
                outputWidth, outputHeight
            );
            break;

        // Add more cases for other supported input formats as needed

        default:
            LOGE("convertImageToRGBANative: Unsupported input format %d", inputFormat);
    }

    if (result != 0) {
        LOGE("convertImageToRGBANative: libyuv conversion failed with error %d", result);
    }

    // Cleanup
    AHardwareBuffer_unlock(nativeInputBuffer, nullptr);
    AHardwareBuffer_unlock(nativeOutputBuffer, nullptr);
}

// Function to convert RGBA to I420 (YUV 4:2:0)
void convertRgbToYuv(const uint8_t* rgbData, int rgbWidth, int rgbHeight,
                     uint8_t* yuvData, int yuvWidth, int yuvHeight) {

    //Scales srcWidth and srcHeight
    if (rgbWidth != yuvWidth || rgbHeight != yuvHeight) {
        scaleBuffer((uint8_t*) rgbData, &rgbWidth, &rgbHeight, yuvWidth, yuvHeight);
    }

    // Recalculate YUV plane sizes based on (potentially scaled) dimensions
    size_t ySize = yuvWidth * yuvHeight;
    size_t uSize = ySize / 4;
    size_t vSize = uSize;

    // Convert RGBA to I420 (YUV 4:2:0) using libyuv
    int result = libyuv::ABGRToI420(
            rgbData, rgbWidth * BYTES_PER_PIXEL_RGBA_8888,  // 4 bytes per pixel for RGBA
            yuvData, yuvWidth,
            yuvData + ySize, yuvWidth / 2,
            yuvData + ySize + uSize, yuvWidth / 2,
            rgbWidth, rgbHeight
    );

    if (result != 0) {
        LOGE("convertRgbToYuv: libyuv conversion failed with error %d", result);
    }
}
