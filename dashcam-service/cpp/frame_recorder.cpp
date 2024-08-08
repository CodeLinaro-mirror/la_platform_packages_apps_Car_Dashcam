#include "frame_recorder.h"
#include "frame_utils.h"
#include "color_converter.h"

#include <unistd.h>
#include <algorithm>
#include <cstdint>
#include <cstdlib>
#include <ctime>
#include <iostream>
#include <thread>

#include <android/file_descriptor_jni.h>
#include <android/hardware_buffer.h>
#include <android/hardware_buffer_jni.h>
#include <android/log.h>
#include <android/native_window.h>
#include <jni.h>
#include <media/NdkMediaCodec.h>
#include <media/NdkMediaFormat.h>
#include <media/NdkMediaMuxer.h>
#include <string.h>

long long frameCount = 0;

AMediaCodecOnAsyncNotifyCallback onAsyncNotifyCallback = {
        inputBufferCallback,
        outputBufferCallback,
        formatChangedCallback,
        errorCallback,
};

static void inputBufferCallback(AMediaCodec* codec, void* userData, int32_t inputBufferIndex) {
    LOGD("inputBufferCallback");

    auto* context = (FrameRecorderContext*) userData;

    pthread_mutex_lock(&context->frameQueueMutex);

    // Ensure recording is enabled, maybe add checks for codec and muxer?
    if (!context->shouldRecord) {
        pthread_mutex_unlock(&context->frameQueueMutex);
        return;
    }

    // Dequeue FrameData
    FrameData* frameData = nullptr;

    if (!context->frameQueue.empty()) {
        frameData = context->frameQueue.front();
        context->frameQueue.pop();
    } else if (context->previousFrame != nullptr) {
        frameData = context->previousFrame;
    } else {
        frameData = context->blankFrame;
    }

    AHardwareBuffer* buffer = frameData->hardwareBuffer;
    void* sourceBuffer = nullptr;
    int lockResult = AHardwareBuffer_lock(buffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, nullptr,
                                          &sourceBuffer);

    logNegative("inputBufferCallback -> AHardwareBuffer_lock", lockResult);

    if (lockResult != 0) {
        AHardwareBuffer_unlock(buffer, nullptr);
        releaseFrameBuffer(frameData);
        return;
    }

    AHardwareBuffer_Desc* buffDesc = nullptr;
    AHardwareBuffer_describe(buffer, buffDesc);
    uint32_t srcWidth = buffDesc->width;
    uint32_t srcHeight = buffDesc->height;

    int32_t offset = 0;
    uint64_t time = 0;
    frameCount++;
    uint32_t flags;
    // Send keyframe every 60 frames.
    if (frameCount % 60 == 0) {
        flags = KEY_FRAME;
    } else {
        flags = P_FRAME;
    }

    flags = 0; // We set interval of keyframes in the codec configuration.

    size_t bufferSize = 0;
    uint8_t* inputBuffer = AMediaCodec_getInputBuffer(codec, inputBufferIndex, &bufferSize);


        // Get the input format
    AMediaFormat* inputFormat = AMediaCodec_getInputFormat(codec);
    if (!inputFormat) {
        LOGE("inputBufferCallback: Failed to get input format!");
        return;
    }

    // Extract dimensions from the input format
    int32_t destWidth = 0, destHeight = 0;
    AMediaFormat_getInt32(inputFormat, AMEDIAFORMAT_KEY_WIDTH, &destWidth);
    AMediaFormat_getInt32(inputFormat, AMEDIAFORMAT_KEY_HEIGHT, &destHeight);

    //Color space conversion - source is RGBA always, dest is YUV420 always, scales as well.
    // YUV420Flex has 4 byte boundaries, so it seems we don't need stride.
    convertRgbToYuv((const uint8_t*) sourceBuffer, srcWidth, srcHeight,
                    inputBuffer, destWidth, destHeight);

    // Enqueue for Encoding
    media_status_t status =
            AMediaCodec_queueInputBuffer(codec, inputBufferIndex, offset, bufferSize, time, flags);

    logStatus("inputBufferCallback -> AMediaCodec_queueInputBuffer", status);

    AHardwareBuffer_unlock(buffer, nullptr);
    releaseFrameBuffer(frameData);

    pthread_mutex_unlock(&context->frameQueueMutex);
}

static void outputBufferCallback(AMediaCodec* codec, void* userData, int32_t outputBufferIndex,
                                 AMediaCodecBufferInfo* bufferInfo) {
    LOGE("inputBufferCallback");

    auto* context = (FrameRecorderContext*)userData;

    if (bufferInfo->flags & AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM) {
        if (context->muxer != nullptr) {
            AMediaMuxer_stop(context->muxer);
        }

        if (context->codec != nullptr) {
            AMediaCodec_stop(context->codec);
        }
    } else {
        size_t* out_size = nullptr;
        uint8_t* outputBuffer = AMediaCodec_getOutputBuffer(codec, outputBufferIndex, out_size);
        media_status_t status = AMediaMuxer_writeSampleData(context->muxer, context->trackIndex,
                                                            outputBuffer, bufferInfo);
        logStatus("outputBufferCallback -> AMediaMuxer_writeSampleData", status);
        status = AMediaCodec_releaseOutputBuffer(codec, outputBufferIndex, true);
        logStatus("outputBufferCallback -> AMediaCodec_releaseOutputBuffer", status);
    }
}

static void errorCallback(AMediaCodec* codec, void* userdata, media_status_t error,
                          int32_t actionCode, const char* details) {
    (void)codec;
    (void)userdata;
    (void)error;
    (void)actionCode;
    (void)details;
    LOGE("errorCallback: %d isRecoverable: %b isTransient: %b",
                        error, AMediaCodecActionCode_isRecoverable(error),
                        AMediaCodecActionCode_isTransient(error));
}

static void formatChangedCallback(AMediaCodec* codec, void* userdata, AMediaFormat* format) {
    (void)codec;
    (void)userdata;
    (void)format;
    LOGD("formatChangedCallback: format: %s", AMediaFormat_toString(format));
}

JNIEXPORT jlong JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRecorderNative_setupRecorderNative(
        JNIEnv* env, jobject /*thiz*/, jstring encoder, jobject outputFile) {

    // generate Session ID
    jlong sessionId = generateSessionId();

    auto* context = new FrameRecorderContext();
    context->env = env;

    // Get File Descriptor for Recording
    int outputFd = AFileDescriptor_getFd(env, outputFile);
    logNegative("setupRecorderNative -> AFileDescriptor_getFd", outputFd);
    if (outputFd < 0) {
        return -1;
    }
    env->DeleteLocalRef(outputFile);

    context->outputFd = outputFd;  // Store FileDescriptor

    // Get the encoder name
    const char* encoderName = env->GetStringUTFChars(encoder, nullptr);
    env->ReleaseStringUTFChars(encoder, encoderName);

    AMediaFormat* format = AMediaFormat_new();
    AMediaFormat_setString(format, AMEDIAFORMAT_KEY_MIME, MEDIA_MIMETYPE_VIDEO_AVC);
    AMediaFormat_setInt32(format, AMEDIAFORMAT_KEY_COLOR_FORMAT, COLOR_Format_YUV420);
    AMediaFormat_setInt32(format, AMEDIAFORMAT_KEY_BITRATE_MODE, 1);
    AMediaFormat_setInt32(format, AMEDIAFORMAT_KEY_BIT_RATE, 4000000);
    AMediaFormat_setInt32(format, AMEDIAFORMAT_KEY_FRAME_RATE, 30);
    AMediaFormat_setInt32(format, AMEDIAFORMAT_KEY_I_FRAME_INTERVAL, 1);
    context->format = format;

    LOGE("AMediaFormat_new: format: %s", AMediaFormat_toString(format));

    // MediaCodec creation and configuration
    AMediaCodec* codec = AMediaCodec_createEncoderByType(MEDIA_MIMETYPE_VIDEO_AVC);
    context->codec = codec;
    logNull("setupRecorderNative -> AMediaCodec_createEncoderByType", &codec);

    media_status_t status = AMediaCodec_setAsyncNotifyCallback(codec, onAsyncNotifyCallback,
                                                               &context);
    logStatus("setupRecorderNative -> AMediaCodec_setAsyncNotifyCallback ", status);

    status = AMediaCodec_configure(codec, context->format, nullptr, nullptr, CONFIGURE_FLAG_ENCODE);
    logStatus("setupRecorderNative -> AMediaCodec_configure ", status);

    context->format = AMediaCodec_getInputFormat(codec);

    status = AMediaCodec_start(context->codec);
    logStatus("setupRecorderNative -> AMediaCodec_start", status);

    // BlankFrame
    context->blankFrame = createBlankFrame(1920, 1080); //TODO get size as param

    // Muxer setup
    context->muxer = AMediaMuxer_new(context->outputFd, AMEDIAMUXER_OUTPUT_FORMAT_MPEG_4);
    logNull("setupRecorderNative -> AMediaMuxer_new", &context->muxer);

    int trackIndex = AMediaMuxer_addTrack(context->muxer, context->format);
    context->trackIndex = trackIndex;
    logNegative("setupRecorderNative -> AMediaMuxer_addTrack", trackIndex);

    status = AMediaMuxer_start(context->muxer);
    logStatus("setupRecorderNative -> AMediaMuxer_start", status);

    // Mutex
    pthread_mutex_init(&context->frameQueueMutex, nullptr);

    recorderSessionContexts[sessionId] = context;
    return (jlong) sessionId;
}

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRecorderNative_onNewFrameBufferNative(
        jobject javaHardwareBuffer, jlong sessionId) {
    FrameRecorderContext* context = recorderSessionContexts[sessionId];
    if (context == nullptr) return;

    pthread_mutex_lock(&context->frameQueueMutex);

    // Grab reference to the hardware buffer
    AHardwareBuffer* hardwareBufferRGB =
            AHardwareBuffer_fromHardwareBuffer(context->env, javaHardwareBuffer);

    // Construct FrameData, copies hardware buffer in constructor
    FrameData* frameData = createFrameData(hardwareBufferRGB);

    if (context->frameQueue.size() >= MAX_FRAME_QUEUE_SIZE) {
        if (DROP_OLDEST_POLICY) {
            context->frameQueue.pop();  // Remove oldest
            context->frameQueue.push(frameData);
            context->previousFrame = frameData;
        } else {
            // DROP_NEWEST_POLICY - simply don't enqueue, free new
            releaseFrameBuffer(frameData);
        }
    } else {
        context->frameQueue.push(frameData);
        context->previousFrame = frameData;
    }

    pthread_mutex_unlock(&context->frameQueueMutex);
}

static void releaseFrameBuffer(FrameData* frameData) {
    if (frameData == nullptr) return;
    AHardwareBuffer_release(frameData->hardwareBuffer);
    delete frameData;
}

static void cleanupRecorder(int sessionId) {
    FrameRecorderContext* context = recorderSessionContexts[sessionId];
    if (context == nullptr) return;  // Handle potential errors

    pthread_mutex_lock(&context->frameQueueMutex);

    if (context->codec != nullptr) {
        AMediaCodec_flush(context->codec);
        AMediaCodec_stop(context->codec);
        AMediaCodec_delete(context->codec);
    }

    if (context->format != nullptr) {
        AMediaFormat_delete(context->format);
    }

    if (context->muxer != nullptr) {
        AMediaMuxer_stop(context->muxer);
        AMediaMuxer_delete(context->muxer);
    }

    // Release FrameData in queue
    while (!context->frameQueue.empty()) {
        FrameData* frameData = context->frameQueue.front();
        context->frameQueue.pop();
        releaseFrameBuffer(frameData);
    }

    if (context->previousFrame != nullptr) {
        releaseFrameBuffer(context->previousFrame);
    }

    if (context->blankFrame != nullptr) {
        releaseFrameBuffer(context->blankFrame);
    }

    pthread_mutex_unlock(&context->frameQueueMutex);
    pthread_mutex_destroy(&context->frameQueueMutex);

    delete context;
    recorderSessionContexts.erase(sessionId);
}

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRecorderNative_stopRecordingNative(jlong sessionId) {
    FrameRecorderContext* context = recorderSessionContexts[sessionId];
    if (context == nullptr) return;

    pthread_mutex_lock(&context->frameQueueMutex);

    if (!context->shouldRecord) {
        return;
    }

    context->shouldRecord = false;

    int inputBufferIndex = AMediaCodec_dequeueInputBuffer(context->codec, -1);
    if (inputBufferIndex >= 0) {
        size_t bufferSize;
        uint8_t* inputBuffer = AMediaCodec_getInputBuffer(context->codec, inputBufferIndex,
                                                          &bufferSize);
        if (inputBuffer) {
            AMediaCodec_queueInputBuffer(context->codec, inputBufferIndex, 0, 0, 0,
                                         AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM);
        } else {
            LOGE("stopRecordingNative: Failed to get input buffer");
        }
    } else {
        LOGE("stopRecordingNative: Failed to dequeue input buffer");
    }

    AMediaCodec_flush(context->codec);
    AMediaCodec_stop(context->codec);

    pthread_mutex_unlock(&context->frameQueueMutex);
}

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRecorderNative_resumeRecordingNative(jlong sessionId) {
    FrameRecorderContext* context = recorderSessionContexts[sessionId];
    if (context == nullptr) return;

    pthread_mutex_lock(&context->frameQueueMutex);

    if (context->shouldRecord) {
        return;
    }

    context->shouldRecord = true;

    if (context->muxer != nullptr) {
        AMediaMuxer_start(context->muxer);
    }

    if (context->codec != nullptr) {
        AMediaCodec_start(context->codec);
    }

    pthread_mutex_unlock(&context->frameQueueMutex);
}

JNIEXPORT void JNICALL
Java_com_android_car_dashcam_sink_frame_FrameRecorderNative_cleanupRecorderNative(jlong sessionId) {
    cleanupRecorder(sessionId);
}
