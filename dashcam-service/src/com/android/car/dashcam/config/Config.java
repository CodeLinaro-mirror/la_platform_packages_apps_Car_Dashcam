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

package com.android.car.dashcam.config;

/** Top level config class */
public class Config {
    private Preroll mPreroll;
    private Record mRecord;
    private EventTriggers mEventTriggers;

    public Config(Preroll preroll, Record record, EventTriggers eventTriggers) {
        this.mPreroll = preroll;
        this.mRecord = record;
        this.mEventTriggers = eventTriggers;
    }

    public Config() {
    }

    public Preroll getPreroll() {
        return mPreroll;
    }

    public void setPreroll(Preroll preroll) {
        this.mPreroll = preroll;
    }

    public Record getRecord() {
        return mRecord;
    }

    public void setRecord(Record record) {
        this.mRecord = record;
    }

    public EventTriggers getEventTriggers() {
        return mEventTriggers;
    }

    public void setEventTriggers(EventTriggers eventTriggers) {
        this.mEventTriggers = eventTriggers;
    }
}
