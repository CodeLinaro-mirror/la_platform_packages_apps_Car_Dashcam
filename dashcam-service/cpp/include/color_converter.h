#ifndef COLOR_CONVERTER_H
#define COLOR_CONVERTER_H

#include <jni.h>
#include <android/hardware_buffer.h>

#ifdef __cplusplus
extern "C" {
#endif

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_convertRGBAToYuvNative(
        JNIEnv* env,
        jclass /* clazz */,
        jobject hardwareBufferRGBA,
        jobject yuvBuffer,
        jint yuvWidth,
        jint yuvHeight,
        jint yuvStride);

extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_convertYUVToRGBANative(
        JNIEnv* env,
        jclass /* clazz */,
        jobject inputBuffer,
        jint inputFormat,
        jint inputHeight,
        jobject outputBuffer,
        jint outputWidth,
        jint outputHeight);

#ifdef __cplusplus
}
#endif

#endif // COLOR_CONVERTER_H