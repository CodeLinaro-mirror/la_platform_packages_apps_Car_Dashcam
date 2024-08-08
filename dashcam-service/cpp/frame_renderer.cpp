#include "frame_renderer.h"
#include "frame_utils.h"

#include <cinttypes>
#include <queue>
#include <random>

#include <android/choreographer.h>
#include <android/hardware_buffer.h>
#include <android/hardware_buffer_jni.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <jni.h>
#include <media/NdkMediaCodec.h>
#include <media/NdkMediaFormat.h>
#include <media/NdkMediaMuxer.h>

JNIEXPORT jlong JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRendererNative_setupSurfaceNative(
        JNIEnv* env, jobject /*thiz*/, jobject surface) {
    jlong sessionId = generateSessionId();

    // Context
    auto* context = new FrameBufferRendererContext();
    context->nativeWindow = ANativeWindow_fromSurface(env, surface);
    context->surfaceHeight = ANativeWindow_getHeight(context->nativeWindow);
    context->surfaceWidth = ANativeWindow_getWidth(context->nativeWindow);
    ANativeWindow_setBuffersGeometry(context->nativeWindow, context->surfaceWidth,
                                     context->surfaceHeight, WINDOW_FORMAT_RGBA_8888);

    rendererSessionContexts[sessionId] = context;

    return (jlong) sessionId;
}

static void renderFrame(FrameData* frameData, FrameBufferRendererContext* context) {
    if (context == nullptr || frameData == nullptr){
        LOGE("renderFrame: context == null: %d  frameData == null %d", context == nullptr,
             frameData == nullptr);
        return;
    }


    // Ensure rendering is enabled and surface is valid
    if (!context->shouldRender || context->nativeWindow == nullptr) {
        LOGE("renderFrame: shouldRender: %d  nativeWindow == null %d", context->shouldRender,
             context->nativeWindow == nullptr);
        return;
    }

    renderFrameToSurface(frameData, context->nativeWindow);
    releaseFrameBuffer(frameData);
}

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRendererNative_onNewFrameBufferNative(
        JNIEnv* env, jobject /*thiz*/, jobject hardwareBufferRGB, jlong sessionId) {

    FrameBufferRendererContext* context = rendererSessionContexts[sessionId];
    if (context == nullptr) {
        LOGE("onNewFrameBufferNative: context null from session: %lld", (long long) sessionId);
        return;
    }

    if (!context->shouldRender) return;

    // Construct FrameData
    AHardwareBuffer* nativeBuffer = AHardwareBuffer_fromHardwareBuffer(env, hardwareBufferRGB);
    FrameData* frameData = createFrameData(nativeBuffer);

    renderFrame(frameData, context);
}

static void releaseFrameBuffer(FrameData* frameData) {
    if (frameData == nullptr) return;
    AHardwareBuffer_release(frameData->hardwareBuffer);
    delete frameData;
}

static void cleanupSurface(jlong sessionId) {
    FrameBufferRendererContext* context = rendererSessionContexts[sessionId];
    if (context == nullptr) {
        LOGE("cleanupSurface: context null from session: %lld", (long long) sessionId);
        return;
    }

    // Cleanup window
    if (context->nativeWindow != nullptr) {
        ANativeWindow_release(context->nativeWindow);
        context->nativeWindow = nullptr;
    }

    rendererSessionContexts.erase(sessionId);
    delete context;
}

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRendererNative_cleanupSurfaceNative(jlong sessionId) {
    cleanupSurface(sessionId);
}

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRendererNative_stopRenderingNative(jlong sessionId) {
    FrameBufferRendererContext* context = rendererSessionContexts[sessionId];
    if (context == nullptr) {
        LOGE("stopRenderingNative: context null from session: %lld", (long long) sessionId);
        return;
    }

    if (!context->shouldRender) {
        return;
    }

    context->shouldRender = false;
}

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRendererNative_resumeRenderingNative(jlong sessionId) {
    FrameBufferRendererContext* context = rendererSessionContexts[sessionId];
    if (context == nullptr) {
        LOGE("resumeRenderingNative: context null from session: %lld", (long long) sessionId);
        return;
    }

    context->shouldRender = true;
}
