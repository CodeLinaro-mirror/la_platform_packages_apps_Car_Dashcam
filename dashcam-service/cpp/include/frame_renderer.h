#ifndef FRAME_RENDERER_H
#define FRAME_RENDERER_H

#include "frame_utils.h"

#include <pthread.h>
#include <queue>
#include <unordered_map>

#include <android/choreographer.h>
#include <android/hardware_buffer_jni.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <jni.h>

struct FrameBufferRendererContext {
    ANativeWindow* nativeWindow;
    int32_t surfaceWidth;
    int32_t surfaceHeight;
    bool shouldRender = true;
};

std::unordered_map<jlong, FrameBufferRendererContext*> rendererSessionContexts;

extern "C" {

static void renderFrame(FrameData* frameData, FrameBufferRendererContext* context);
static void releaseFrameBuffer(FrameData* frameData);
static void cleanupSurface(jlong sessionId);

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRendererNative_setupSurfaceNative(
        JNIEnv* env, jobject thiz, jobject surface, jlong sessionID);

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRendererNative_onNewFrameBufferNative(
        JNIEnv* env, jobject thiz, jobject hardwareBufferRGB, jlong sessionId);

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRendererNative_cleanupSurfaceNative(jlong sessionId);

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRendererNative_stopRenderingNative(jlong sessionId);

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRendererNative_resumeRenderingNative(jlong sessionId);

}

#endif  // FRAME_RENDERER_H