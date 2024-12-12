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

package com.android.car.dashcam.service;

import android.content.Context;

import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.source.SensorGroup;

import java.util.List;

public interface ITriggerModule {
    /**
     * Sets if trigger module is enabled - can only be called by oemClientId otherwise will
     *  throw security exception
     * @param automaticTriggersEnabled boolean value to set automatic recording enable state.
     * @throws SecurityException thrown if non-OEM allow listed client calls method.
     */
    void setEnabled(boolean automaticTriggersEnabled) throws SecurityException;

    /**
     * Returns boolean value indicating is Trigger Module is enabled. OEM client apps can toggle
     * using {@link ITriggerModule#setEnabled(boolean)}
     *
     * @return boolean value indicates if module is enabled.
     */
    boolean isEnabled();
    /**
     * Initializes the trigger module.
     *
     * @param context      The Context to grab the location service.
     * @param recorder     The RecorderModule to send triggered recording requests.
     * @param sensorGroups The sensors to monitor for triggers.
     * @param oemClientId  The client ID associated with OEM triggers, typically the package name.
     */
    int init(Context context, IRecorderModule recorder, List<SensorGroup> sensorGroups,
            String oemClientId);

    /**
     * Creates a new trigger session Id. A trigger session Id is used to map triggers to clients.
     * Adding a removing triggers require this sessionId.
     *
     * @return The session ID.
     */
    long createSession();

    /**
     * Returns a list of available triggers.
     *
     * @return The list of triggers.
     */
    List<TriggerDesc> getTriggers();

    /**
     * Adds a trigger to the trigger module.
     *
     * @param trigger   The trigger to add.
     * @param sessionId The session ID.
     */
    void addTrigger(TriggerDesc trigger, long sessionId);

    /**
     * Removes a trigger from the trigger module.
     *
     * @param trigger   The trigger to remove.
     * @param sessionId The session ID.
     */
    void removeTrigger(TriggerDesc trigger, long sessionId);
}
