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
import android.util.Log;

import com.android.car.dashcam.m3u8lib.M3u8Playlist;
import com.android.car.dashcam.m3u8lib.elements.Custom;
import com.android.car.dashcam.m3u8lib.elements.Element;
import com.android.car.dashcam.m3u8lib.elements.Encoding;
import com.android.car.dashcam.m3u8lib.elements.EndList;
import com.android.car.dashcam.m3u8lib.elements.ExtInf;
import com.android.car.dashcam.m3u8lib.elements.Header;
import com.android.car.dashcam.m3u8lib.elements.ProgramDateTime;
import com.android.car.dashcam.m3u8lib.elements.StreamInfo;
import com.android.car.dashcam.recording.Recording;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/** Writes m3u8 playlists */
public class M3u8PlaylistWriter {
    private static final String TAG = M3u8PlaylistWriter.class.getSimpleName();
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    private PrintWriter mWriter;
    private final M3u8Playlist mM3u8PlayList;
    private boolean mStreamInfoWritten = false;

    /**
     * Creates an M3U8 playlist writer with initial metadata and file descriptors.
     *
     * @param outputFile File where the M3U8 playlist will be written.
     * @throws IOException If an error occurs while writing the playlist.
     */
    public M3u8PlaylistWriter(File outputFile) throws IOException {
        this.mWriter = new PrintWriter(
                new OutputStreamWriter(new FileOutputStream(outputFile), StandardCharsets.UTF_8),
                true);
        this.mM3u8PlayList = new M3u8Playlist();
    }

    /**
     * Writes the initial elements including resolution, thumbnail, preroll segments.
     */
    public void writePreroll(Recording recording, Collection<File> segmentFiles) {
        Log.d(TAG, "M3u8PlaylistWriter Attempting to write this metadata: " + recording
                + " queue has: " + segmentFiles.stream().map(File::getName)
                .collect(Collectors.joining()));

        try {
            writeHeader(recording);

            for (File file : segmentFiles) {
                addSegment(file, recording);
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private void writeHeader(Recording recording) throws IOException {
        Log.d(TAG, "writeHeader: Attempting to write this metadata: " + recording);

        if (!mStreamInfoWritten) {
            String thumbnail = (recording.getThumbnailUri() != null)
                    ? recording.getThumbnailUri() : "";
            String resolution = recording.getResolution();
            String startTime = ZonedDateTime.now(ZoneId.systemDefault()).format(FORMATTER);

            Element header = new Header(null);
            mM3u8PlayList.addAndWriteElement(header, mWriter);

            LinkedHashMap<String, String> encodingMap = new LinkedHashMap<>();
            encodingMap.put(Encoding.KEY_REQUIRED_ENCODING, "utf-8");
            Element encoding = new Encoding(encodingMap);
            mM3u8PlayList.addAndWriteElement(encoding, mWriter);

            LinkedHashMap<String, String> streamInfMap = new LinkedHashMap<>();
            streamInfMap.put(StreamInfo.KEY_REQUIRED_BITRATE,
                    String.valueOf(recording.getVideoBitrate()));
            streamInfMap.put("PROGRAM-ID", String.valueOf(1));
            streamInfMap.put("BANDWIDTH", "AUTO");
            streamInfMap.put(StreamInfo.KEY_REQUIRED_RESOLUTION, String.valueOf(resolution));
            streamInfMap.put("CODECS", "avc1.42E01E,mp4a.40.2");
            Location location = recording.getLocation();
            if (location != null) {
                streamInfMap.put("LOCATION", String.format("%s:%s", location.getLatitude(),
                        location.getLongitude()));
            }
            Element streamInfo = new StreamInfo(streamInfMap);
            mM3u8PlayList.addAndWriteElement(streamInfo, mWriter);

            LinkedHashMap<String, String> programDateMap = new LinkedHashMap<>();
            programDateMap.put(ProgramDateTime.KEY_REQUIRED_DATE_TIME, startTime);
            Element programDateTime = new ProgramDateTime(programDateMap);
            mM3u8PlayList.addAndWriteElement(programDateTime, mWriter);

            LinkedHashMap<String, String> snapShotMap = new LinkedHashMap<>();
            snapShotMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-SNAPSHOT-URI");
            snapShotMap.put(Custom.KEY_ELEMENT_VALUE, thumbnail);
            Element snapShot = new Custom(snapShotMap);
            mM3u8PlayList.addAndWriteElement(snapShot, mWriter);

            LinkedHashMap<String, String> cameraMap = new LinkedHashMap<>();
            cameraMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-CAMERA-TYPE");
            cameraMap.put(Custom.KEY_ELEMENT_VALUE, String.valueOf(recording.getSensorId()));
            Element cameraType = new Custom(cameraMap);
            mM3u8PlayList.addAndWriteElement(cameraType, mWriter);

            LinkedHashMap<String, String> sessionMap = new LinkedHashMap<>();
            sessionMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-SESSION-ID");
            sessionMap.put(Custom.KEY_ELEMENT_VALUE, String.valueOf(recording.getSessionId()));
            Element sessionType = new Custom(sessionMap);
            mM3u8PlayList.addAndWriteElement(sessionType, mWriter);

            LinkedHashMap<String, String> groupIdMap = new LinkedHashMap<>();
            groupIdMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-GROUP-ID");
            groupIdMap.put(Custom.KEY_ELEMENT_VALUE, String.valueOf(recording.getGroupId()));
            Element groupIdType = new Custom(groupIdMap);
            mM3u8PlayList.addAndWriteElement(groupIdType, mWriter);

            LinkedHashMap<String, String> clientIdMap = new LinkedHashMap<>();
            clientIdMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-CLIENT-ID");
            clientIdMap.put(Custom.KEY_ELEMENT_VALUE, recording.getClientId());
            Element clientIdType = new Custom(clientIdMap);
            mM3u8PlayList.addAndWriteElement(clientIdType, mWriter);

            LinkedHashMap<String, String> durationMap = new LinkedHashMap<>();
            durationMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-DURATION");
            durationMap.put(Custom.KEY_ELEMENT_VALUE,
                    String.valueOf(recording.getSegmentLengthMs()));
            Element durationType = new Custom(durationMap);
            mM3u8PlayList.addAndWriteElement(durationType, mWriter);

            mStreamInfoWritten = true;
        }
    }

    /**
     * Adds a new media segment to the M3U8 playlist.
     *
     * @param file     File for the media segment.
     * @param recording Metadata for the file.
     */
    public void addSegment(File file, Recording recording) throws IOException {
        Log.d(TAG, "addSegment: Attempting to write this metadata: " + recording);

        String triggerDesc = recording.getTrigger() != null
                ? recording.getTrigger().getTriggerName()
                : "Unknown";
        String triggerTime = recording.getTrigger() != null
                ? Instant.ofEpochMilli(recording.getRecordingTriggerTimeStamp())
                        .atZone(ZoneOffset.UTC).format(FORMATTER)
                : "Unknown";
        long duration = recording.getSegmentLengthMs();

        // This is when the recording segment was created. We can use this to make a timeline.
        String startTime;
        Path filePath = file.toPath();
        BasicFileAttributes attr;
        try {
            attr = Files.readAttributes(filePath, BasicFileAttributes.class);
            FileTime creationTime = attr.creationTime();
            startTime = timeStampToFormattedString(creationTime.to(TimeUnit.MILLISECONDS));
        } catch (IOException e) {
            Log.w(TAG, "Failed getting file creation timestamp", e);
            startTime = timeStampToFormattedString(System.currentTimeMillis());
        }

        LinkedHashMap<String, String> map = new LinkedHashMap<>();

        map.put(ExtInf.KEY_ELEMENT_VALUE, String.valueOf(duration / 1000.0));
        map.put("TRIGGER", triggerDesc);
        map.put("TRIGGER-TIME", triggerTime); // When trigger happened
        map.put("START-TIME", startTime); // Start of recording segment
        Location location = recording.getLocation();
        if (location != null) {
            map.put("LOCATION", String.format(Locale.getDefault(), "%s:%s",
                    location.getLatitude(), location.getLongitude()));
        }
        map.put(ExtInf.KEY_REQUIRED_PATH, file.getAbsolutePath());
        Element element = new ExtInf(map);
        mM3u8PlayList.addAndWriteElement(element, mWriter);
    }

    /** Removes a segment from the specified file if present. */
    public void removeSegment(File segmentFile, Recording recording) {
        try {
            mM3u8PlayList.removeSegment(segmentFile.getAbsolutePath());

            File m3u8File = new File(recording.getM3u8File());
            mWriter.close();

            mWriter = new PrintWriter(new OutputStreamWriter(
                    new FileOutputStream(m3u8File), StandardCharsets.UTF_8), true);

            mM3u8PlayList.writePlaylist(mWriter);
        } catch (IOException e) {
            Log.e(TAG, "Error removing segment from playlist", e);
        }
    }

    /** Close and flush writer */
    public void close() {
        try {
            mM3u8PlayList.addAndWriteElement(new EndList(), mWriter);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        mWriter.close();
    }

    private String timeStampToFormattedString(long msTimeStamp) {
        return Instant.ofEpochMilli(msTimeStamp).atZone(TimeZone.getDefault().toZoneId()).format(
                FORMATTER);
    }
}
