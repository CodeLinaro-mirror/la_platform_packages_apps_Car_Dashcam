#ifndef BUFFER_UTILS_H
#define BUFFER_UTILS_H

#include <jni.h>
#include <android/hardware_buffer.h>

#ifdef __cplusplus
extern "C" {
#endif

void scaleBufferCopy(void* destBuffer, int destWidth, int destHeight, int destStride,
                     void* sourceBuffer, int sourceWidth, int sourceHeight, int sourceStride);

void scaleBuffer(uint8_t* buffer, int* width, int* height,
                 int targetWidth, int targetHeight);

// JNI function to render a HardwareBuffer to a Surface
JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_renderHardwareBufferToSurface(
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
        jobject byteBuffer);

// JNI function to copy data from a ByteBuffer to a HardwareBuffer
JNIEXPORT void JNICALL
Java_com_android_car_dashcam_utils_FrameUtils_byteBufferToHardwareBufferNative(
        JNIEnv* env,
        jclass /*thiz*/,
        jobject jHardwareBuffer,
        jobject byteBuffer,
        jint width,
        jint height);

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