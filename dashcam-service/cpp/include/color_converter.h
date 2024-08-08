#ifndef COLOR_CONVERTER_H
#define COLOR_CONVERTER_H

#include <jni.h>
#include <android/hardware_buffer.h>

#ifdef __cplusplus
extern "C" {
#endif

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_convertRgbToYuvNative(
        JNIEnv* env,
        jclass /* clazz */,
        jobject rgbBuffer,
        jint srcWidth,
        jint rgbHeight,
        jobject yuvBuffer,
        jint yuvWidth,
        jint destHeight);

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_convertHardwareBufferToYuvNative(
        JNIEnv* env,
        jclass /* clazz */,
        jobject hardwareBufferRGB,
        jint srcWidth,
        jint rgbHeight,
        jobject yuvBuffer,
        jint yuvWidth,
        jint destHeight,
        jint yuvStride);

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
        jint outputHeight);

void convertRgbToYuv(const uint8_t* rgbData, int rgbWidth, int rgbHeight,
                     uint8_t* yuvData, int yuvWidth, int yuvHeight);

#ifdef __cplusplus
}
#endif

#endif // COLOR_CONVERTER_H