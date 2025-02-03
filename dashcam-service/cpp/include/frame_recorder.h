#ifndef FRAME_RECORDER_H
#define FRAME_RECORDER_H

#include "frame_utils.h"

#include <unistd.h>
#include <algorithm>
#include <cstdint>
#include <cstdlib>
#include <ctime>
#include <iostream>
#include <queue>
#include <thread>
#include <unordered_map>

#include <android/hardware_buffer_jni.h>
#include <android/native_window.h>
#include <jni.h>
#include <media/NdkMediaCodec.h>
#include <media/NdkMediaFormat.h>
#include <media/NdkMediaMuxer.h>

struct FrameRecorderContext {
    JNIEnv* env;
    jlong sessionId;
    AMediaCodec* codec;
    AMediaMuxer* muxer;
    AMediaFormat* format;
    std::queue<FrameData*> frameQueue;
    FrameData* previousFrame;
    FrameData* blankFrame;
    size_t trackIndex;
    int outputFd;
    bool shouldRecord = true;
    bool signalEOS = false;
    pthread_mutex_t frameQueueMutex;
    long long frameCount = 0;
};

std::unordered_map<jlong, FrameRecorderContext*> recorderSessionContexts;

extern "C" {

static constexpr int32_t kFrameRate = 30;

static void inputBufferCallback(AMediaCodec* codec, void* userData, int32_t inputBufferIndex);
static void outputBufferCallback(AMediaCodec* codec, void* userData, int32_t outputBufferIndex,
                                 AMediaCodecBufferInfo* bufferInfo);
static void formatChangedCallback(AMediaCodec* codec, void* userdata, AMediaFormat* format);
static void errorCallback(AMediaCodec* codec, void* userdata, media_status_t error,
                          int32_t actionCode, const char* details);
static void releaseFrameBuffer(FrameData* frameData);
static void cleanupRecorder(int sessionId);

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRecorderNative_setupRecorderNative(JNIEnv* env,
                                                                                jobject thiz,
                                                                                jstring encoderName,
                                                                                jobject outputFile,
                                                                                jlong sessionId);

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRecorderNative_onNewFrameBufferNative(
        jobject hardwareBufferRGB, jlong sessionId);

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRecorderNative_stopRecordingNative(jlong sessionId);

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRecorderNative_resumeRecordingNative(jlong sessionId);

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRecorderNative_cleanupRecorderNative(jlong sessionId);
}

#endif  // FRAME_RECORDER_H