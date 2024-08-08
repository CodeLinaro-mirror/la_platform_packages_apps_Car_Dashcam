#ifndef FRAMEBUFFER_UTILS_H
#define FRAMEBUFFER_UTILS_H

#include <android/log.h>
#include <android/native_window.h>
#include <jni.h>
#include <media/NdkMediaCodec.h>
#include <media/NdkMediaFormat.h>
#include <media/NdkMediaMuxer.h>
#include <atomic>

// Common Frame Handling Constants
#define MAX_FRAME_QUEUE_SIZE 10
#define DROP_OLDEST_POLICY false
#define BYTES_PER_PIXEL_RGBA_8888 4

#define LOG_TAG "DashcamServiceJni"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

constexpr int32_t COLOR_Format_YUV420 = 2135033992; //COLOR_FormatYUV420Flexible 0x7f420888
constexpr int KEY_FRAME = 1; //AMEDIACODEC_BUFFER_FLAG_KEY_FRAME API 34
constexpr int P_FRAME = 8; //AMEDIACODEC_BUFFER_FLAG_KEY_FRAME API 34
constexpr const char* MEDIA_MIMETYPE_VIDEO_AVC = "video/avc";
constexpr const char* MEDIA_MIMETYPE_VIDEO_HEVC = "video/hevc";
constexpr int32_t CONFIGURE_FLAG_ENCODE = AMEDIACODEC_CONFIGURE_FLAG_ENCODE;
constexpr int64_t TIMEOUT_US = 1000000;

struct FrameData {
    AHardwareBuffer* hardwareBuffer;
    int width;
    int height;
    int format;
};

extern "C" {
    int bytesPerPixel(int format);
    FrameData* createFrameData(AHardwareBuffer* hardwareBuffer);
    FrameData* createBlankFrame(int32_t width, int32_t height);
    void renderFrameToSurface(FrameData* frameData, ANativeWindow* nativeWindow);
    long long generateSessionId();
    void logStatus(const char* tag, media_status_t status);
    void logNull(const char* tag, void* ptr);
    void logNegative(const char* tag, int status);

    void renderFrameToSurface(FrameData* frameData, ANativeWindow* nativeWindow);
    JNIEXPORT void JNICALL
    Java_com_android_car_dashcam_utils_FrameUtils_renderHardwareBufferToSurface(JNIEnv* env,
                                    jclass /* this */, jobject hardwareBufferRGB, jobject surface);
}

#endif  // FRAMEBUFFER_UTILS_H