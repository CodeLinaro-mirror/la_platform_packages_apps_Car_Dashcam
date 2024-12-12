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

import android.util.Log;

import androidx.annotation.NonNull;

import com.android.car.dashcam.recording.playlist.PlaylistMetaDataElement;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

public class ShareUtils {
    private static final String TAG = ShareUtils.class.getName();

    /** Converts the m3u8 into human readable JSON. Blocks thread */
    public static String convertM3u8ToJson(List<PlaylistMetaDataElement> metaDataElements) {
        try {
            JSONObject json = getJSONObjectFromM3u8(metaDataElements);
            return json.toString(2);
        } catch (JSONException e) {
            Log.e(TAG, "Error converting M3U8 to JSON", e);
            return null;
        }
    }

    @NonNull
    private static JSONObject getJSONObjectFromM3u8(List<PlaylistMetaDataElement> playlistMetaData)
            throws JSONException {

        JSONObject json = new JSONObject();
        JSONArray timeline = new JSONArray();

        for (PlaylistMetaDataElement element : playlistMetaData) {
            JSONObject elementData = new JSONObject();
            elementData.put("timestamp", element.getEventTimestampMs());
            elementData.put("trigger", element.getEventName());
            timeline.put(elementData);
        }

        json.put("timeline", timeline);
        return json;
    }
}
