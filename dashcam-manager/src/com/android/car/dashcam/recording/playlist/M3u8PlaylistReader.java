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

package com.android.car.dashcam.recording.playlist;

import android.location.Location;
import android.location.LocationManager;
import android.util.Log;

import com.android.car.dashcam.m3u8lib.M3u8Playlist;
import com.android.car.dashcam.m3u8lib.elements.Custom;
import com.android.car.dashcam.m3u8lib.elements.Element;
import com.android.car.dashcam.m3u8lib.elements.MetaData;
import com.android.car.dashcam.m3u8lib.elements.ProgramDateTime;
import com.android.car.dashcam.m3u8lib.elements.StreamInfo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** reads m3u8 playlists */
public class M3u8PlaylistReader {
    private static final String TAG = M3u8PlaylistReader.class.getSimpleName();
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    /**
     * Builds {@link PlaylistMetaData} from the supplied m3u8 file.
     *
     * @param m3u8File playlist file
     */
    public static PlaylistMetaData extractPlaylistMetadata(String m3u8File) {
        List<SegmentMetaData> metadataList = new ArrayList<>();

        try (FileInputStream fis = new FileInputStream(m3u8File)) {
            M3u8Playlist playlist = M3u8Playlist.read(fis);

            List<Element> segments = playlist.getSegments();

            for (Element segment : segments) {

                String segmentFilePath = segment.getAttributes().get(Element.KEY_PATH);
                String startTimestampString = segment.getAttributes().get("START-TIME");
                LocalDateTime startDateTime = LocalDateTime.parse(startTimestampString,
                        DateTimeFormatter.ISO_DATE_TIME);
                long segmentStartTime =
                        startDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                float duration = Float.parseFloat(
                        segment.getAttributes().get(Element.KEY_ELEMENT_VALUE));

                Location location = null;
                String locationString = segment.getAttributes().get("LOCATION");
                if (locationString != null) {
                    location = new Location(LocationManager.GPS_PROVIDER);
                    location.setLatitude(Float.parseFloat(locationString.split(":")[0]));
                    location.setLongitude(Float.parseFloat(locationString.split(":")[1]));
                }

                metadataList.add(new SegmentMetaData(segmentFilePath, segmentStartTime,
                        (long) (duration * 1000), location));
            }


            Custom snapshotElement = playlist.getCustomElement("EXT-X-SNAPSHOT-URI");
            String thumbnailUri = null;
            if (snapshotElement != null) {
                thumbnailUri = snapshotElement.getAttributes().get(Custom.KEY_ELEMENT_VALUE);
            }

            ProgramDateTime programDateTime = playlist.getElement(ProgramDateTime.class);
            String startTimestampString = null;
            if (programDateTime != null) {
                startTimestampString =
                        programDateTime.getAttributes().get(ProgramDateTime.KEY_REQUIRED_DATE_TIME);
            }
            LocalDateTime ldtStartTime = LocalDateTime.parse(
                    startTimestampString, DateTimeFormatter.ISO_DATE_TIME);
            long startTime = ldtStartTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

            Custom sessionElement = playlist.getCustomElement("EXT-X-SESSION-ID");
            long sessionId = 0;
            if (sessionElement != null) {
                sessionId = Long.parseLong(
                        sessionElement.getAttributes().get(Custom.KEY_ELEMENT_VALUE));
            }

            Custom groupElement = playlist.getCustomElement("EXT-X-GROUP-ID");
            long groupId = 0;
            if (groupElement != null) {
                groupId = Long.parseLong(
                        groupElement.getAttributes().get(Custom.KEY_ELEMENT_VALUE));
            }

            StreamInfo streamInfoElement = playlist.getElement(StreamInfo.class);
            Location location = null;
            String locationString = null;
            if (streamInfoElement != null) {
                locationString = streamInfoElement.getAttributes().get("LOCATION");
            }
            if (locationString != null) {
                location = new Location(LocationManager.GPS_PROVIDER);
                location.setLatitude(Float.parseFloat(locationString.split(":")[0]));
                location.setLongitude(Float.parseFloat(locationString.split(":")[1]));
            }

            List<PlaylistMetaDataElement> playlistMetaDataElements = new ArrayList<>();
            List<MetaData> metaDataElements = playlist.getElements(MetaData.class);
            metaDataElements.forEach(it -> {
                long timestamp = Long.parseLong(
                        it.getAttributes().get(MetaData.KEY_REQUIRED_TIME_STAMP));
                String name = it.getAttributes().get(MetaData.KEY_REQUIRED_META_DATA_NAME);
                playlistMetaDataElements.add(new PlaylistMetaDataElement(name, timestamp));
            });

            return new PlaylistMetaData(metadataList, thumbnailUri, startTime, location,
                    sessionId, groupId, playlistMetaDataElements);
        } catch (IOException | IllegalArgumentException e) {
            Log.e(TAG, "Error reading M3U8 playlist", e);
            return null;
        }
    }

    /**
     * Reads supplied m3u8 playlist file and returns a list of files described in the playlist.
     *
     * @param m3u8PlaylistFile playlist file
     * @return a list of files described in the playlist file
     * @throws IOException issue reading file
     */
    public static List<String> parsePlaylistToFiles(File m3u8PlaylistFile) throws IOException {
        List<String> segmentFilePaths = new ArrayList<>();
        try (FileInputStream fis = new FileInputStream(m3u8PlaylistFile)) {
            M3u8Playlist playlist = M3u8Playlist.read(fis);
            List<Element> segments = playlist.getSegments();

            for (Element segment : segments) {
                String path = segment.getAttributes().get(Element.KEY_PATH);
                segmentFilePaths.add(path);
            }

        } catch (IllegalArgumentException e) {
            Log.e(TAG, "Error parsePlaylistToFiles", e);
            return null;
        }

        return segmentFilePaths;
    }
}
