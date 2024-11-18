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

import android.content.Context;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.util.Log;

import com.android.car.dashcam.service.R;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

/** Reads config file and builds POJOs. */
public class ConfigReader {

    private static final Object sLock = new Object();

    private static final String TAG = ConfigReader.class.getSimpleName();
    private static final String THRESHOLD_EXTRA = "";

    // Default values:
    private static final int TRIGGER_COOLDOWN = 10_000;
    private static Config sDashcamConfig;

    /**
     * Returns the config file pointed to at res/values/config.xml config_file. The config file
     * must be stored in res/assets
     */
    public static String getConfigFile(Context context) {
        Resources resources = context.getResources();
        return resources.getString(R.string.config_file);
    }

    /** Reads config from InputStream and returns a Config object */
    public static Config readConfig(Context context) {
        synchronized (sLock) {

            if (sDashcamConfig != null) {
                return sDashcamConfig;
            }

            AssetManager assetManager = context.getAssets();
            String configFileName = getConfigFile(context);
            try (InputStream xmlStream = assetManager.open(configFileName)) {

                DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
                DocumentBuilder dBuilder = dbFactory.newDocumentBuilder();
                Document doc = dBuilder.parse(xmlStream);
                doc.getDocumentElement().normalize();

                Config config = new Config();

                sDashcamConfig = config;

                // Parse preroll
                Node prerollNode = doc.getElementsByTagName("preroll").item(0);
                config.setPreroll(parsePreroll((Element) prerollNode));

                // Parse record
                Node recordNode = doc.getElementsByTagName("record").item(0);
                config.setRecord(parseRecord((Element) recordNode));

                // Parse event triggers
                Node eventTriggersNode = doc.getElementsByTagName("event_triggers").item(0);
                config.setEventTriggers(parseEventTriggers((Element) eventTriggersNode));

                xmlStream.close();

                return config;
            } catch (Exception e) {
                Log.e(TAG, "Error parsing dashcam config: " + e.getMessage());
                return null;
            }
        }
    }

    private static Preroll parsePreroll(Element prerollElement) {
        Preroll preroll = new Preroll();
        NodeList cameraNodes = prerollElement.getElementsByTagName("camera");
        for (int i = 0; i < cameraNodes.getLength(); i++) {
            preroll.getCameras().add(parseCamera((Element) cameraNodes.item(i)));
        }
        return preroll;
    }

    private static ConfigCamera parseCamera(Element cameraElement) {
        ConfigCamera configCamera = new ConfigCamera();
        configCamera.setCameraType(CameraType.valueOf(cameraElement.getAttribute("name")));
        configCamera.setPrerollLengthMs(
                Long.parseLong(cameraElement.getAttribute("pre_roll_length_ms")));
        return configCamera;
    }

    private static Record parseRecord(Element recordElement) {
        Record record = new Record();
        record.setSaveLocation(recordElement.getAttribute("save_location"));
        record.setRecorderService(recordElement.getAttribute("recorder_service"));

        try {
            record.setSegmentLengthSeconds(
                    Integer.parseInt(recordElement.getAttribute("segment_length_seconds")));
            record.setMaxStorageMb(
                    Integer.parseInt(recordElement.getAttribute("max_storage_mb")));
            record.setMaxAgeDays(
                    Integer.parseInt(recordElement.getAttribute("max_age_days")));
        } catch (NumberFormatException e) {
            Log.e(TAG, "Error parsing integer attributes for <record>", e);
        }

        return record;
    }

    // ... similar methods for parseEventTriggers and parseEventTrigger
    private static EventTriggers parseEventTriggers(Element eventTriggersElement) {
        EventTriggers eventTriggers = new EventTriggers();
        NodeList eventTriggerNodes = eventTriggersElement.getElementsByTagName("event_trigger");
        for (int i = 0; i < eventTriggerNodes.getLength(); i++) {
            eventTriggers.getEventTriggers().add(
                    parseEventTrigger((Element) eventTriggerNodes.item(i)));
        }
        return eventTriggers;
    }

    private static EventTrigger parseEventTrigger(Element eventTriggerElement) {
        EventTrigger eventTrigger = new EventTrigger();

        eventTrigger.setName(eventTriggerElement.getAttribute("name"));
        String[] cameraTypeStrings = eventTriggerElement.getAttribute("camera").split(" ");
        for (String cameraTypeString : cameraTypeStrings) {
            CameraType cameraType = CameraType.valueOf(
                    cameraTypeString.trim());
            eventTrigger.addCameraType(cameraType);
        }
        eventTrigger.setSensorType(
                EventTrigger.SensorType.valueOf(eventTriggerElement.getAttribute("sensor_type")));
        eventTrigger.setSensorValueType(EventTrigger.SensorValueType.valueOf(
                eventTriggerElement.getAttribute("sensor_value_type")));
        eventTrigger.setPropertyID(
                Integer.parseInt(eventTriggerElement.getAttribute("propertyID")));
        eventTrigger.setThresholdType(EventTrigger.ThresholdType.valueOf(
                eventTriggerElement.getAttribute("threshold_type")));
        eventTrigger.setThresholdValue(eventTriggerElement.getAttribute("threshold_value"));

        if (eventTriggerElement.hasAttribute("description")) {
            eventTrigger.setDescription(eventTriggerElement.getAttribute("description"));
        } else {
            eventTrigger.setDescription("");
        }

        if (eventTriggerElement.hasAttribute("threshold_extra")) {
            eventTrigger.setThresholdExtra(eventTriggerElement.getAttribute("threshold_extra"));
        } else {
            eventTrigger.setThresholdExtra(THRESHOLD_EXTRA);
        }

        if (eventTriggerElement.hasAttribute("trigger_cooldown")) {
            eventTrigger.setTriggerCooldown(
                    Integer.parseInt(eventTriggerElement.getAttribute("trigger_cooldown")));
        } else {
            eventTrigger.setTriggerCooldown(TRIGGER_COOLDOWN);
        }

        eventTrigger.setRecordingLength(
                Integer.parseInt(eventTriggerElement.getAttribute("recording_length_ms")));

        return eventTrigger;
    }

    private static void printRawConfigContents(InputStream inputStream) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
            String line;
            while ((line = reader.readLine()) != null) {
                Log.e(TAG, line);
            }
        } catch (IOException e) {
            Log.e(TAG, "Error reading config file: " + e.getMessage());
        }
    }

    private static void printConfigContents(InputStream inputStream) {
        try {
            DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
            DocumentBuilder dBuilder = dbFactory.newDocumentBuilder();
            Document doc = dBuilder.parse(inputStream);
            doc.getDocumentElement().normalize();

            printNode(doc.getDocumentElement(), 0);

        } catch (Exception e) {
            Log.e(TAG, "Error reading or printing config file: " + e.getMessage());
        }
    }

    // Recursive function to print nodes and their children
    private static void printNode(Node node, int indentLevel) {
        String indent = "  ".repeat(indentLevel); // Indentation for readability

        Log.e(TAG, indent + "Node: " + node.getNodeName()); // Print node name

        if (node.getNodeType() == Node.ELEMENT_NODE) { // For elements
            Element element = (Element) node;

            // Print attributes
            NamedNodeMap attributes = element.getAttributes();
            for (int i = 0; i < attributes.getLength(); i++) {
                Node attr = attributes.item(i);
                Log.e(TAG, indent + "  Attr: " + attr.getNodeName() + " = " + attr.getNodeValue());
            }

            // Recursively print child nodes
            NodeList childNodes = element.getChildNodes();
            for (int i = 0; i < childNodes.getLength(); i++) {
                printNode(childNodes.item(i), indentLevel + 1);
            }
        }
    }
}
