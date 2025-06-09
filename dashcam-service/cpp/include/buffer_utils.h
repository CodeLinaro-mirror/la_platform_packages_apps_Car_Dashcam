#ifndef BUFFER_UTILS_H
#define BUFFER_UTILS_H

#include <jni.h>
#include <android/hardware_buffer.h>
#include <android/log.h>

#ifdef __cplusplus
extern "C" {
#endif

constexpr int BYTES_PER_PIXEL_RGBA_8888 = 4;
constexpr int BYTES_PER_PIXEL_RGB_888 = 3;
constexpr int BYTES_PER_PIXEL_RGB_565 = 2;

#define LOG_TAG "DashcamServiceJni"
#define ALOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define ALOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define ALOGV(...) __android_log_print(ANDROID_LOG_VERBOSE, LOG_TAG, __VA_ARGS__)
#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define ALOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)


void scaleBufferCopy(void* destBuffer, int destWidth, int destHeight, int destStride,
                     void* sourceBuffer, int sourceWidth, int sourceHeight, int sourceStride,
                     int format);

// JNI function to render a RGBA HardwareBuffer to a Surface
JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_renderRGBAHardwareBufferToSurfaceNative(
        JNIEnv* env,
        jclass /* this */,
        jobject hardwareBufferRGB,
        jobject surface);

// JNI function to copy data from a HardwareBuffer to a ByteBuffer
JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_hardwareBufferToBytebufferNative(
        JNIEnv *env,
        jclass /*thiz*/,
        jobject hardwardBuffer,
        jobject byteBuffer,
        jint codecYStrideBytes);

// JNI function to copy data between two HardwareBuffers
JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_hardwareBufferToHardwareBufferNative(
        JNIEnv* env,
        jclass /*thiz*/,
        jobject srcHardwareBuffer,
        jobject dstHardwareBuffer);

#ifdef __cplusplus
}
#endif

#endif // BUFFER_UTILS_H