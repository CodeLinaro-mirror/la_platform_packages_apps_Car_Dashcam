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
import com.android.car.dashcam.m3u8lib.elements.Encoding;
import com.android.car.dashcam.m3u8lib.elements.ProgramDateTime;
import com.android.car.dashcam.m3u8lib.elements.StreamInfo;
import com.android.car.dashcam.recording.Recording;
import com.android.car.dashcam.recording.RecordingLength;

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
    public static PlaylistMetaData extractSegmentMetadata(String m3u8File) {
        List<SegmentMetaData> metadataList = new ArrayList<>();

        try (FileInputStream fis = new FileInputStream(m3u8File)) {
            M3u8Playlist playlist = M3u8Playlist.read(fis);

            List<Element> segments = playlist.getSegments();

            for (Element segment : segments) {

                String segmentFilePath = segment.getAttributes().get(Element.KEY_PATH);
                String triggerName = segment.getAttributes().get("TRIGGER");
                String triggerTimeString = segment.getAttributes().get("TRIGGER-TIME");
                LocalDateTime triggerDateTime = LocalDateTime.parse(triggerTimeString, FORMATTER);
                long triggerTime =
                        triggerDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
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

                metadataList.add(new SegmentMetaData(segmentFilePath, triggerName, triggerTime,
                        segmentStartTime, (long) (duration * 1000), location));
            }


            Custom snapshotElement = playlist.getCustomElement("EXT-X-SNAPSHOT-URI");
            String thumbnailUri = snapshotElement.getAttributes().get(Custom.KEY_ELEMENT_VALUE);

            ProgramDateTime programDateTime = playlist.getElement(ProgramDateTime.class);
            String startTimestampString =
                    programDateTime.getAttributes().get(ProgramDateTime.KEY_REQUIRED_DATE_TIME);
            LocalDateTime ldtStartTime = LocalDateTime.parse(
                    startTimestampString, DateTimeFormatter.ISO_DATE_TIME);
            long startTime = ldtStartTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

            Custom sessionElement = playlist.getCustomElement("EXT-X-SESSION-ID");
            long sessionId = Long.parseLong(
                    sessionElement.getAttributes().get(Custom.KEY_ELEMENT_VALUE));

            Custom groupElement = playlist.getCustomElement("EXT-X-GROUP-ID");
            long groupId = Long.parseLong(
                    groupElement.getAttributes().get(Custom.KEY_ELEMENT_VALUE));

            StreamInfo streamInfoElement = playlist.getElement(StreamInfo.class);
            Location location = null;
            String locationString = streamInfoElement.getAttributes().get("LOCATION");
            if (locationString != null) {
                location = new Location(LocationManager.GPS_PROVIDER);
                location.setLatitude(Float.parseFloat(locationString.split(":")[0]));
                location.setLongitude(Float.parseFloat(locationString.split(":")[1]));
            }

            return new PlaylistMetaData(metadataList, thumbnailUri, startTime, location,
                    sessionId, groupId);
        } catch (IOException | IllegalArgumentException e) {
            Log.e(TAG, "Error reading M3U8 playlist", e);
            return null;
        }
    }

    /**
     * Extracts metadata from an M3U8 playlist file and creates a Recording object.
     *
     * @param m3u8File The File object representing the M3U8 playlist.
     * @return A RecordingMetaData object containing the extracted metadata, or null if an error
     * occurs.
     */
    public static Recording extractRecordingMetadata(File m3u8File) {

        try (FileInputStream fis = new FileInputStream(m3u8File)) {
            M3u8Playlist playlist = M3u8Playlist.read(fis);

            Custom sessionElement = playlist.getCustomElement("EXT-X-SESSION-ID");
            long sessionId = Long.parseLong(
                    sessionElement.getAttributes().get(Custom.KEY_ELEMENT_VALUE));

            Custom groupElement = playlist.getCustomElement("EXT-X-GROUP-ID");
            long groupId = Long.parseLong(
                    groupElement.getAttributes().get(Custom.KEY_ELEMENT_VALUE));

            Custom cameraElement = playlist.getCustomElement("EXT-X-CAMERA-TYPE");
            int cameraType = Integer.parseInt(
                    cameraElement.getAttributes().get(Custom.KEY_ELEMENT_VALUE));

            Custom snapshotElement = playlist.getCustomElement("EXT-X-SNAPSHOT-URI");
            String thumbnailUri = snapshotElement.getAttributes().get(Custom.KEY_ELEMENT_VALUE);

            Custom durationElement = playlist.getCustomElement("EXT-X-DURATION");
            long duration = Long.parseLong(
                    durationElement.getAttributes().get(Custom.KEY_ELEMENT_VALUE));

            StreamInfo streamInfo = playlist.getElement(StreamInfo.class);
            int bitrate = Integer.parseInt(
                    streamInfo.getAttributes().get(StreamInfo.KEY_REQUIRED_BITRATE));
            String resolution = streamInfo.getAttributes().get(StreamInfo.KEY_REQUIRED_RESOLUTION);
            Location location = null;
            String locationString = streamInfo.getAttributes().get("LOCATION");
            if (locationString != null) {
                location = new Location(LocationManager.GPS_PROVIDER);
                location.setLatitude(Float.parseFloat(locationString.split(":")[0]));
                location.setLongitude(Float.parseFloat(locationString.split(":")[1]));
            }

            ProgramDateTime programDateTime = playlist.getElement(ProgramDateTime.class);
            String startTimestampString =
                    programDateTime.getAttributes().get(ProgramDateTime.KEY_REQUIRED_DATE_TIME);
            LocalDateTime triggerDateTime = LocalDateTime.parse(
                    startTimestampString, DateTimeFormatter.ISO_DATE_TIME);
            long startTime = triggerDateTime.atZone(
                    ZoneId.systemDefault()).toInstant().toEpochMilli();

            Encoding encoding = playlist.getElement(Encoding.class);
            String encodingString = encoding.getAttributes().get(Encoding.KEY_REQUIRED_ENCODING);

            long lengthSeconds = duration * playlist.getSegments().size();
            RecordingLength recordingLength = new RecordingLength(RecordingLength.DEFINITE,
                    lengthSeconds * 1000);

            List<String> segments = parsePlaylistToFiles(m3u8File);

            return new Recording(cameraType, "", thumbnailUri, m3u8File.getAbsolutePath(),
                    startTime, resolution, duration, recordingLength, encodingString, bitrate,
                    null, location, sessionId, groupId, segments);

        } catch (IOException | IllegalArgumentException e) {
            Log.e(TAG, "Error reading RecordingMetaData", e);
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
