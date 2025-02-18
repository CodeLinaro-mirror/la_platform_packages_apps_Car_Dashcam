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

package com.android.car.dashcam;

import static com.google.common.truth.Truth.assertThat;

import com.android.car.dashcam.utils.FrameUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.nio.ByteBuffer;

@RunWith(JUnit4.class)
public class FrameUtilsUnitTest {

    private static final int WIDTH = 100;
    private static final int HEIGHT = 100;

    @Test
    public void testCreateRgbaBuffer() {
        ByteBuffer buffer = FrameUtils.createRgbaBuffer(WIDTH, HEIGHT, 100, 50, 200, 255);
        assertThat(buffer.capacity()).isEqualTo(WIDTH * HEIGHT * 4);

        // Check if all pixels have the specified color
        for (int i = 0; i < buffer.capacity(); i += 4) {
            assertThat(buffer.get(i)).isEqualTo((byte) 100); // Red
            assertThat(buffer.get(i + 1)).isEqualTo((byte) 50);  // Green
            assertThat(buffer.get(i + 2)).isEqualTo((byte) 200); // Blue
            assertThat(buffer.get(i + 3)).isEqualTo((byte) 255); // Alpha
        }
    }

    @Test
    public void testCreateRandomRgbaBuffer() {
        ByteBuffer buffer = FrameUtils.createRandomRgbaBuffer(WIDTH, HEIGHT);
        assertThat(buffer.capacity()).isEqualTo(WIDTH * HEIGHT * 4);

        boolean hasNonTransparentPixel = false;
        for (int i = 3; i < buffer.capacity(); i += 4) {
            if (buffer.get(i) != (byte) 255) {
                hasNonTransparentPixel = true;
                break;
            }
        }
        assertThat(hasNonTransparentPixel).isTrue();
    }

    @Test
    public void testConvertRgbToYuv_ByteBuffer() {
        ByteBuffer rgbBuffer = FrameUtils.createRgbaBuffer(WIDTH, HEIGHT, 255, 0, 0, 255); // Red
        int yuvWidth = WIDTH;
        int yuvHeight = HEIGHT;
        int yuvSize = yuvWidth * yuvHeight * 3 / 2; // YUV420 format
        ByteBuffer yuvBuffer = ByteBuffer.allocateDirect(yuvSize);

        FrameUtils.convertRgbToYuv(rgbBuffer, WIDTH, HEIGHT, yuvBuffer, yuvWidth, yuvHeight);

        assertThat(yuvBuffer.capacity()).isEqualTo(yuvSize); // Basic check
    }
}
