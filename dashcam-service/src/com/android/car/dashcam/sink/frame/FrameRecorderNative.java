/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.car.dashcam.sink.frame;

import android.hardware.HardwareBuffer;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.ParcelFileDescriptor;

import com.android.car.dashcam.source.frame.SensorFrameDescriptor;
import com.android.car.dashcam.utils.VideoEncoderUtils;

import java.io.File;
import java.io.FileDescriptor;
import java.io.IOException;

/** Frame recorder that uses native NDK APIs */
public class FrameRecorderNative implements IFrameRecorder {

    static {
        System.loadLibrary("dashcam");
    }

    native long setupRecorderNative(String encoderName, FileDescriptor outputFile);

    native void onNewFrameBufferNative(HardwareBuffer hardwareBuffer, long sessionId);

    native void stopRecordingNative(long sessionId);

    native void resumeRecordingNative(long sessionId);

    native void cleanupRecorderNative(long sessionId);

    private final File mVideoFile;
    private long mSessionId;

    public FrameRecorderNative(File videoFile) {
        this.mVideoFile = videoFile;
    }

    @Override
    public void onNewFrame(SensorFrameDescriptor buffer) {
        onNewFrameBufferNative(buffer.getHardwareBuffer(), mSessionId);
    }

    @Override
    public void start() {
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(mVideoFile,
                ParcelFileDescriptor.MODE_READ_WRITE)) {
            FileDescriptor fd = pfd.getFileDescriptor();
            MediaFormat format = VideoEncoderUtils.getMediaFormat(MediaFormat.MIMETYPE_VIDEO_AVC,
                    1080, 640, MediaCodecInfo.CodecCapabilities.COLOR_FormatRGBAFlexible, BIT_RATE,
                    I_FRAME_S, FRAME_RATE);
            String codecName = VideoEncoderUtils.getPreferredCodec(MediaFormat.MIMETYPE_VIDEO_AVC,
                    format);
            mSessionId = setupRecorderNative(codecName, fd);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void stop() {
        stopRecordingNative(mSessionId);
    }

    @Override
    public void resume() {
        resumeRecordingNative(mSessionId);
    }

    @Override
    public void cleanup() {
        cleanupRecorderNative(mSessionId);
    }

    @Override
    public boolean isRunning() {
        return true; // TODO(): Make native method that checks if we are recording
    }

    @Override
    public void captureThumbnail(ThumbnailCallback thumbnailCallback) {
        //TODO(): Implement
    }
}
