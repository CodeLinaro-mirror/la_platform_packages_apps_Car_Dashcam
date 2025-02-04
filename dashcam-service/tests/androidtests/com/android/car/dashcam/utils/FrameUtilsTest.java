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

package com.android.car.dashcam.utils;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.hardware.HardwareBuffer;
import android.media.Image;
import android.media.ImageReader;
import android.media.ThumbnailUtils;
import android.os.CancellationSignal;
import android.util.Size;
import android.view.Surface;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

@RunWith(AndroidJUnit4.class)
public class FrameUtilsTest {

    private static final int WIDTH = 100;
    private static final int HEIGHT = 100;
    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();
    @Mock
    private Surface mMockSurface;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
    }

    @Test
    public void testBufferToSurface() {
        ByteBuffer rgbaBuffer = FrameUtils.createRgbaBuffer(WIDTH, HEIGHT, 255, 0, 0, 255); // Red
        HardwareBuffer hardwareBuffer = FrameUtils.createHardwareBufferFromByteBuffer(rgbaBuffer,
                WIDTH, HEIGHT);
        FrameUtils.bufferToSurface(hardwareBuffer, mMockSurface);
        // We are verifying no exceptions. We would need to grab a frame from the surface or make
        // a mock surface to test what is written.
        hardwareBuffer.close();
    }


    @Test
    public void testCreateHardwareBufferFromHardwareBufferBuffer() {
        ByteBuffer rgbaBuffer = FrameUtils.createRgbaBuffer(WIDTH, HEIGHT, 0, 255, 0, 255); // Green
        HardwareBuffer originalBuffer = FrameUtils.createHardwareBufferFromByteBuffer(rgbaBuffer,
                WIDTH, HEIGHT);
        HardwareBuffer copiedBuffer = FrameUtils.createHardwareBufferFromHardwareBufferBuffer(
                originalBuffer);

        assertThat(copiedBuffer).isNotNull();
        assertThat(copiedBuffer.getWidth()).isEqualTo(WIDTH);
        assertThat(copiedBuffer.getHeight()).isEqualTo(HEIGHT);

        ByteBuffer copiedByteBuffer = FrameUtils.createByteBufferFromHardwareBuffer(copiedBuffer);
        ByteBuffer originalByteBuffer = FrameUtils.createByteBufferFromHardwareBuffer(
                originalBuffer);

        assertThat(copiedByteBuffer).isNotNull();
        assertThat(originalByteBuffer).isNotNull();

        for (int i = 0; i < 100; i++) {
            assertThat(copiedByteBuffer.get(i)).isEqualTo(originalByteBuffer.get(i));
        }

        originalBuffer.close();
        copiedBuffer.close();
    }

    @Test
    public void testCreateByteBufferFromHardwareBuffer() {
        ByteBuffer rgbaBuffer = FrameUtils.createRgbaBuffer(WIDTH, HEIGHT, 0, 0, 255, 255); // Blue
        HardwareBuffer hardwareBuffer = FrameUtils.createHardwareBufferFromByteBuffer(rgbaBuffer,
                WIDTH, HEIGHT);
        ByteBuffer byteBuffer = FrameUtils.createByteBufferFromHardwareBuffer(hardwareBuffer);

        assertThat(byteBuffer).isNotNull();
        assertThat(byteBuffer.capacity()).isEqualTo(WIDTH * HEIGHT * 4);

        hardwareBuffer.close();
    }

    @Test
    public void testCreateHardwareBufferFromByteBuffer() {
        ByteBuffer rgbaBuffer = FrameUtils.createRgbaBuffer(WIDTH, HEIGHT, 255, 255, 0,
                255); // Yellow
        HardwareBuffer hardwareBuffer = FrameUtils.createHardwareBufferFromByteBuffer(rgbaBuffer,
                WIDTH, HEIGHT);

        assertThat(hardwareBuffer).isNotNull();
        assertThat(hardwareBuffer.getWidth()).isEqualTo(WIDTH);
        assertThat(hardwareBuffer.getHeight()).isEqualTo(HEIGHT);

        hardwareBuffer.close();
    }

    @Test
    public void testConvertRgbToYuv_HardwareBuffer() {
        ByteBuffer rgbBuffer = FrameUtils.createRgbaBuffer(WIDTH, HEIGHT, 0, 255, 0, 255); // Green
        HardwareBuffer hardwareBuffer = FrameUtils.createHardwareBufferFromByteBuffer(rgbBuffer,
                WIDTH, HEIGHT);

        int yuvWidth = WIDTH;
        int yuvHeight = HEIGHT;
        int yuvSize = yuvWidth * yuvHeight * 3 / 2; // YUV420 format
        ByteBuffer yuvBuffer = ByteBuffer.allocateDirect(yuvSize);

        FrameUtils.convertRgbToYuv(hardwareBuffer, WIDTH, HEIGHT, yuvBuffer, yuvWidth, yuvHeight,
                yuvWidth);

        assertThat(yuvBuffer.capacity()).isEqualTo(yuvSize); // Basic check

        hardwareBuffer.close();
    }


    public void testConvertImageToRGBA() {
        int srcWidth = WIDTH;
        int srcHeight = HEIGHT;
        int rgbaWidth = WIDTH;
        int rgbaHeight = HEIGHT;

        try (ImageReader imageReader = ImageReader.newInstance(srcWidth, srcHeight,
                ImageFormat.YUV_420_888, 1)) {
            Image image = imageReader.acquireLatestImage();
            if (image == null) {
                image = mock(Image.class);
                HardwareBuffer srcBuffer = mock(HardwareBuffer.class);
                when(image.getHardwareBuffer()).thenReturn(srcBuffer);
                when(srcBuffer.getWidth()).thenReturn(srcWidth);
                when(srcBuffer.getHeight()).thenReturn(srcHeight);
            }

            HardwareBuffer rgbaBuffer = HardwareBuffer.create(rgbaWidth, rgbaHeight,
                    HardwareBuffer.RGBA_8888, 1,
                    HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_CPU_READ_OFTEN);

            FrameUtils.convertImageToRGBA(image.getHardwareBuffer(), ImageFormat.YUV_420_888,
                    srcWidth, srcHeight, rgbaBuffer, rgbaWidth, rgbaHeight);

            ByteBuffer rgbaByteBuffer = FrameUtils.createByteBufferFromHardwareBuffer(rgbaBuffer);

            assertThat(rgbaByteBuffer).isNotNull();

            assertThat(rgbaByteBuffer.capacity()).isEqualTo(rgbaWidth * rgbaHeight * 4);

            image.close(); // Close even if mocked.
            rgbaBuffer.close();
        }
    }

    @Test
    public void testGenerateBitmapFromFile() throws IOException {
        Bitmap mockBitmap = mock(Bitmap.class);

        ArgumentCaptor<File> fileCaptor = ArgumentCaptor.forClass(File.class);

        when(ThumbnailUtils.createVideoThumbnail(
                fileCaptor.capture(),
                Mockito.any(Size.class),
                Mockito.any(CancellationSignal.class)))
                .thenReturn(mockBitmap);

        File tempFile = tempFolder.newFile("test_video.mp4");
        File thumbnailFile = tempFolder.newFile("thumbnail.jpg");
        Size size = new Size(100, 100);

        FrameUtils frameUtils = new FrameUtils();
        boolean success = frameUtils.generateBitmapFromFile(tempFile, thumbnailFile, size);

        assertThat(success).isTrue();

        verify(mockBitmap).compress(Bitmap.CompressFormat.JPEG, 90,
                new FileOutputStream(thumbnailFile));

        File capturedFile = fileCaptor.getValue();
        assertThat(capturedFile.exists()).isTrue();
        assertThat(capturedFile.length()).isEqualTo(0);

    }
}
