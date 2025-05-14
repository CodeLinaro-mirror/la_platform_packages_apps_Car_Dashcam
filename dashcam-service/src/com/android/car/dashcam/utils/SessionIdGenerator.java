/*
 * Copyright 2024 The Android Open Source Project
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

import java.time.ZonedDateTime;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

/** Utility for generating unique session Ids */
public class SessionIdGenerator {

    private static final AtomicLong sSessionIdCounter = new AtomicLong(System.currentTimeMillis());

    /**
     * Session ID returned by this method is guaranteed to be unique.
     *
     * @return unique session ID.
     */
    public static synchronized long generateUniqueSessionId() {
        long currentTimestamp = ZonedDateTime.now().toInstant().toEpochMilli();
        Random random = new Random(currentTimestamp + sSessionIdCounter.getAndIncrement());
        int randomValue = random.nextInt(9000000);
        return Math.abs(randomValue);
    }
}
