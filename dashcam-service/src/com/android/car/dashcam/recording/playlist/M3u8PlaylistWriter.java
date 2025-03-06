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
import com.android.car.dashcam.m3u8lib.elements.MetaData;
import com.android.car.dashcam.m3u8lib.elements.ProgramDateTime;
import com.android.car.dashcam.m3u8lib.elements.StreamInfo;
import com.android.car.dashcam.recording.Recording;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.TimeZone;

/** Writes m3u8 playlists */
public class M3u8PlaylistWriter {
    private static final String TAG = M3u8PlaylistWriter.class.getSimpleName();
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    private final M3u8Playlist mM3u8PlayList;
    private boolean mStreamInfoWritten = false;
    private final Object fileLock = new Object();
    private final File mOutputFile;


    /**
     * Creates an M3U8 playlist writer with initial metadata and file descriptors.
     *
     * @param outputFile File where the M3U8 playlist will be written.
     */
    public M3u8PlaylistWriter(File outputFile) {
        this.mOutputFile = outputFile;
        this.mM3u8PlayList = new M3u8Playlist();
    }

    public boolean hasHeader() {
        return mM3u8PlayList.containsElement(Header.class);
    }

    /**
     * Writes the initial elements including resolution, thumbnail, preroll segments.
     */
    public void addHeader(Recording recording) {
        synchronized (fileLock) {
            // Only need 1, call remove to remove if want to overwrite.
            if (hasHeader()) return;
            try (PrintWriter writer = createWriter(true)) {
                writeHeader(recording, writer);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
    }

    private void writeHeader(Recording recording, PrintWriter writer) throws IOException {
        Log.d(TAG, "writeHeader: Attempting to write this metadata: " + recording);

        if (!mStreamInfoWritten) {
            String thumbnail = (recording.getThumbnailUri() != null)
                    ? recording.getThumbnailUri() : "";
            String resolution = recording.getResolution();

            Element header = new Header(null);
            mM3u8PlayList.addAndWriteElement(header, writer);

            LinkedHashMap<String, String> encodingMap = new LinkedHashMap<>();
            encodingMap.put(Encoding.KEY_REQUIRED_ENCODING, "utf-8");
            Element encoding = new Encoding(encodingMap);
            mM3u8PlayList.addAndWriteElement(encoding, writer);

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
            mM3u8PlayList.addAndWriteElement(streamInfo, writer);


            String startTime =
                    timeStampMsToFormattedString(recording.getStartTimestampMs());
            LinkedHashMap<String, String> programDateMap = new LinkedHashMap<>();
            programDateMap.put(ProgramDateTime.KEY_REQUIRED_DATE_TIME, startTime);
            Element programDateTime = new ProgramDateTime(programDateMap);
            mM3u8PlayList.addAndWriteElement(programDateTime, writer);

            LinkedHashMap<String, String> snapShotMap = new LinkedHashMap<>();
            snapShotMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-SNAPSHOT-URI");
            snapShotMap.put(Custom.KEY_ELEMENT_VALUE, thumbnail);
            Element snapShot = new Custom(snapShotMap);
            mM3u8PlayList.addAndWriteElement(snapShot, writer);

            LinkedHashMap<String, String> cameraMap = new LinkedHashMap<>();
            cameraMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-CAMERA-TYPE");
            cameraMap.put(Custom.KEY_ELEMENT_VALUE, String.valueOf(recording.getSensorId()));
            Element cameraType = new Custom(cameraMap);
            mM3u8PlayList.addAndWriteElement(cameraType, writer);

            LinkedHashMap<String, String> sessionMap = new LinkedHashMap<>();
            sessionMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-SESSION-ID");
            sessionMap.put(Custom.KEY_ELEMENT_VALUE, String.valueOf(recording.getSessionId()));
            Element sessionType = new Custom(sessionMap);
            mM3u8PlayList.addAndWriteElement(sessionType, writer);

            LinkedHashMap<String, String> groupIdMap = new LinkedHashMap<>();
            groupIdMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-GROUP-ID");
            groupIdMap.put(Custom.KEY_ELEMENT_VALUE, String.valueOf(recording.getGroupId()));
            Element groupIdType = new Custom(groupIdMap);
            mM3u8PlayList.addAndWriteElement(groupIdType, writer);

            LinkedHashMap<String, String> clientIdMap = new LinkedHashMap<>();
            clientIdMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-CLIENT-ID");
            clientIdMap.put(Custom.KEY_ELEMENT_VALUE, recording.getClientId());
            Element clientIdType = new Custom(clientIdMap);
            mM3u8PlayList.addAndWriteElement(clientIdType, writer);

            mStreamInfoWritten = true;
        }
    }

    /** Adds event to playlist metadata */
    public void addPlaylistMetaDataElement(String name, long timestampMs) {
        synchronized (fileLock) {
            try (PrintWriter writer = createWriter(true)) {
                LinkedHashMap<String, String> playListMap = new LinkedHashMap<>();
                playListMap.put(MetaData.KEY_REQUIRED_META_DATA_NAME, name);
                playListMap.put(MetaData.KEY_REQUIRED_TIME_STAMP,
                        timeStampMsToFormattedString(timestampMs));
                Element metaData = new MetaData(playListMap);
                mM3u8PlayList.addAndWriteElement(metaData, writer);
            } catch (IOException e) {
                Log.e(TAG, "Error adding metadata element", e);
            }
        }
    }

    /**
     * Adds a new media segment to the M3U8 playlist.
     *
     * @param file     File for the media segment.
     * @param recording Metadata for the file.
     */
    public void addSegment(File file, long timestampMs, Recording recording) {
        synchronized (fileLock) {
            try (PrintWriter writer = createWriter(true)) {
                writeSegment(file, timestampMs, recording, writer);
            } catch (IOException e) {
                Log.e(TAG, "Error adding segment", e);
            }
        }
    }

    private void writeSegment(File file, long timestamp, Recording recording, PrintWriter writer)
            throws IOException {
        long duration = recording.getSegmentLengthMs();
        String startTime = timeStampMsToFormattedString(timestamp);

        LinkedHashMap<String, String> map = new LinkedHashMap<>();
        map.put(ExtInf.KEY_ELEMENT_VALUE, String.valueOf(duration / 1000.0));
        map.put("START-TIME", startTime);
        Location location = recording.getLocation();
        if (location != null) {
            map.put("LOCATION", String.format(Locale.getDefault(), "%s:%s",
                    location.getLatitude(), location.getLongitude()));
        }
        map.put(ExtInf.KEY_REQUIRED_PATH, file.getAbsolutePath());
        Element element = new ExtInf(map);
        mM3u8PlayList.addAndWriteElement(element, writer);
    }

    /** Removes a segment from the specified file if present. */
    public void removeSegment(File segmentFile, Recording recording) {
        synchronized (fileLock) {
            boolean append = false; // Just rewrite, don't deal with file editing.
            try (PrintWriter writer = createWriter(append)) {
                mM3u8PlayList.removeSegment(segmentFile.getAbsolutePath());
                mM3u8PlayList.writePlaylist(writer);
            } catch (IOException e) {
                Log.e(TAG, "Error removing segment from playlist", e);
            }
        }
    }

    /** Checks if has duration element */
    public boolean hasDuration() {
        return mM3u8PlayList.containsElementByName("EXT-X-DURATION");
    }

    /** Adds duration elements to playlist */
    public void setDuration(long durationMs) {
        synchronized (fileLock) {
            // Only need 1, call remove to remove if want to overwrite.
            if (hasDuration()) return;
            try (PrintWriter writer = createWriter(true)) {
                LinkedHashMap<String, String> durationMap = new LinkedHashMap<>();
                durationMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-DURATION");
                durationMap.put(Custom.KEY_ELEMENT_VALUE, String.valueOf(durationMs));
                Element durationType = new Custom(durationMap);
                mM3u8PlayList.addAndWriteElement(durationType, writer);
            } catch (IOException e) {
                Log.e(TAG, "Error setting duration", e);
            }
        }
    }

    /** Checks if has end time element */
    public boolean hasEndTime() {
        return mM3u8PlayList.containsElementByName("EXT-X-ENDTIME");
    }

    /** Set the end time of the playlist */
    public void setEndTime(long endTimestampMs) {
        synchronized (fileLock) {
            // Only need 1, call remove to remove if want to overwrite.
            if(hasEndTime()) return;
            try (PrintWriter writer = createWriter(true)) {
                String endTime = timeStampMsToFormattedString(endTimestampMs);
                LinkedHashMap<String, String> endMap = new LinkedHashMap<>();
                endMap.put(Custom.KEY_REQUIRED_ELEMENT_TYPE, "EXT-X-ENDTIME");
                endMap.put(Custom.KEY_ELEMENT_VALUE, endTime);
                Element endType = new Custom(endMap);
                mM3u8PlayList.addAndWriteElement(endType, writer);
            } catch (IOException e) {
                Log.e(TAG, "Error setting end time", e);
            }
        }
    }

    /** Close session, write endlist */
    public void close() {
        synchronized (fileLock) {
            try (PrintWriter writer = createWriter(true)) {
                mM3u8PlayList.addAndWriteElement(new EndList(), writer);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
    }

    private PrintWriter createWriter(boolean append) throws IOException {
        return new PrintWriter(new OutputStreamWriter(new FileOutputStream(mOutputFile, append),
                StandardCharsets.UTF_8), true);
    }

    private String timeStampMsToFormattedString(long timeStampMs) {
        return Instant.ofEpochMilli(timeStampMs)
                .atZone(TimeZone.getDefault().toZoneId())
                .format(FORMATTER);
    }
}
