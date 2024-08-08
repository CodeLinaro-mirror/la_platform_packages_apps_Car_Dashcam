#ifndef RENDER_UTILS_H
#define RENDER_UTILS_H

#include <jni.h>
#include <android/hardware_buffer.h>
#include <android/native_window_jni.h>

#ifdef __cplusplus
extern "C" {
#endif

#define BYTES_PER_PIXEL_RGBA_8888 4
#define LOG_TAG "DashcamManagerJni"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

void scaleBufferCopy(void* destBuffer, int destWidth, int destHeight, int destStride,
                     void* sourceBuffer, int sourceWidth, int sourceHeight, int sourceStride);

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_BufferUtils_renderHardwareBufferToSurfaceNative(
        JNIEnv* env,
        jclass /* this */,
        jobject hardwareBufferRGB,
        jobject surface);


extern "C" JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_BufferUtils_hardwareBufferToHardwareBufferNative(
        JNIEnv *env,
        jclass /*thiz*/,
        jobject srcHardwareBuffer,
        jobject dstHardwareBuffer);

#ifdef __cplusplus
}
#endif

#endif // RENDER_UTILS_H