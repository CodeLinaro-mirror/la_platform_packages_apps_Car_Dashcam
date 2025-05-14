/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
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

import androidx.annotation.NonNull;

import org.jetbrains.annotations.Nullable;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXParseException;

import java.io.FileNotFoundException;
import java.io.InputStream;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

/** Reads config file and builds POJOs. */
public class ConfigReader {

    private static final Object sLock = new Object();
    private static final String TAG = ConfigReader.class.getSimpleName();
    private static Config sDashcamConfig;

    // Default values for optional attributes
    private static final int TRIGGER_COOLDOWN = 1000;
    private static final String THRESHOLD_EXTRA = "";

    /**
     * Returns the config file name pointed to at res/values/config.xml config_file.
     * The config file must be stored in res/assets
     */
    public static String getConfigFile(Context context) {
        Resources resources = context.getResources();
        return resources.getString(R.string.config_file);
    }

    /** Reads config from assets and returns a Config object, caching the result */
    @Nullable // Indicate that null can be returned on error
    public static Config readConfig(Context context) {
        synchronized (sLock) {
            // Return cached config if available
            if (sDashcamConfig != null) {
                return sDashcamConfig;
            }

            AssetManager assetManager = context.getAssets();
            String configFileName = getConfigFile(context);
            Log.i(TAG, "Reading dashcam config file: " + configFileName);

            try (InputStream xmlStream = assetManager.open(configFileName)) {
                DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
                DocumentBuilder dBuilder = dbFactory.newDocumentBuilder();
                Document doc = dBuilder.parse(xmlStream);
                doc.getDocumentElement().normalize();

                Config config = new Config();

                // Parse storage config
                NodeList storageConfigNodes = doc.getElementsByTagName("StorageConfig");
                if (storageConfigNodes.getLength() > 0) {
                    Node storageConfigNode = storageConfigNodes.item(0);
                    if (storageConfigNode.getNodeType() == Node.ELEMENT_NODE) {
                        // Parse if element found, otherwise keep default StorageConfig from
                        // Config constructor
                        config.setStorageConfig(parseStorageConfig((Element) storageConfigNode));
                    }
                } else {
                    Log.i(TAG, "<StorageConfig> tag not found in " + configFileName
                            + ". Using defaults.");
                    // Keep the default StorageConfig created in Config constructor
                }

                // Parse CameraConfig
                NodeList cameraConfigNodes = doc.getElementsByTagName("CameraConfig");
                if (cameraConfigNodes.getLength() > 0) {
                    Node cameraConfigNode = cameraConfigNodes.item(0);
                    if (cameraConfigNode.getNodeType() == Node.ELEMENT_NODE) {
                        config.setCameraConfig(parseCameraConfig((Element) cameraConfigNode));
                    }
                } else {
                    Log.w(TAG, "<CameraConfig> tag not found in " + configFileName);
                    config.setCameraConfig(new CameraConfig());
                }


                // Parse EventConfig
                NodeList eventConfigNodes = doc.getElementsByTagName("EventConfig");
                if (eventConfigNodes.getLength() > 0) {
                    Node eventConfigNode = eventConfigNodes.item(0);
                    if (eventConfigNode.getNodeType() == Node.ELEMENT_NODE) {
                        config.setEventConfig(parseEventConfig((Element) eventConfigNode));
                    }
                } else {
                    Log.w(TAG, "<EventConfig> tag not found in " + configFileName);
                    config.setEventConfig(new EventConfig());
                }

                sDashcamConfig = config; // Cache the successfully parsed config
                return sDashcamConfig;

            } catch (FileNotFoundException e) {
                Log.e(TAG, "Config file not found in assets: " + configFileName, e);
                return null; // Return null on file not found
            } catch (SAXParseException e) {
                Log.e(TAG,
                        "XML Parsing error in " + configFileName + " at line " + e.getLineNumber()
                                + ", col " + e.getColumnNumber(), e);
                return null; // Return null on parsing error
            } catch (Exception e) { // Catch other potential exceptions (IO, ParserConfig, etc.)
                Log.e(TAG,
                        "Error parsing dashcam config '" + configFileName + "': " + e.getMessage(),
                        e);
                return null; // Return null on generic error
            }
        }
    }

    @NonNull // Return default config object, never null from here
    private static StorageConfig parseStorageConfig(Element storageConfigElement) {
        StorageConfig storageConfig = new StorageConfig(); // Start with defaults

        // Parse maxUsageMegabytes
        if (storageConfigElement.hasAttribute("maxUsageMegabytes")) {
            String sizeStr = storageConfigElement.getAttribute("maxUsageMegabytes");
            try {
                storageConfig.setMaxUsageMegabytes(Long.parseLong(sizeStr));
            } catch (NumberFormatException e) {
                Log.w(TAG, "Invalid maxUsageMegabytes value '" + sizeStr + "'. Using default ("
                        + storageConfig.getMaxUsageMegabytes() + ").", e);
            }
        } else {
            Log.d(TAG, "maxUsageMegabytes attribute missing. Using default ("
                    + storageConfig.getMaxUsageMegabytes() + ").");
        }

        // Parse maxUsagePercentage
        if (storageConfigElement.hasAttribute("maxUsagePercentage")) {
            String percentStr = storageConfigElement.getAttribute("maxUsagePercentage");
            try {
                int percentage = Integer.parseInt(percentStr);
                // Validate range (schema should also enforce this, but good to double-check)
                if (percentage >= 1 && percentage <= 100) {
                    storageConfig.setMaxUsagePercentage(percentage);
                } else {
                    Log.w(TAG, "Invalid maxUsagePercentage value '" + percentStr
                            + "' (must be 1-100). Using default ("
                            + storageConfig.getMaxUsagePercentage() + ").");
                }
            } catch (NumberFormatException e) {
                Log.w(TAG, "Invalid maxUsagePercentage value '" + percentStr + "'. "
                        + "Using default (" + storageConfig.getMaxUsagePercentage() + ").", e);
            }
        } else {
            Log.d(TAG, "maxUsagePercentage attribute missing. Using default ("
                    + storageConfig.getMaxUsagePercentage() + ").");
        }

        // Parse maxAgeHoursBeforePrune
        if (storageConfigElement.hasAttribute("maxAgeHoursBeforePrune")) {
            String ageStr = storageConfigElement.getAttribute("maxAgeHoursBeforePrune");
            try {
                int ageHours = Integer.parseInt(ageStr);
                if (ageHours > 0) { // Age must be positive
                    storageConfig.setMaxAgeHoursBeforePrune(ageHours);
                } else {
                    Log.w(TAG, "Invalid maxAgeHoursBeforePrune value '" + ageStr
                            + "' (must be positive). Using default ("
                            + storageConfig.getMaxAgeHoursBeforePrune() + ").");
                }
            } catch (NumberFormatException e) {
                Log.w(TAG, "Invalid maxAgeHoursBeforePrune value '" + ageStr + "'. Using default ("
                        + storageConfig.getMaxAgeHoursBeforePrune() + ").", e);
            }
        } else {
            Log.d(TAG, "maxAgeHoursBeforePrune attribute missing. Using default ("
                    + storageConfig.getMaxAgeHoursBeforePrune() + ").");
        }

        return storageConfig;
    }

    private static CameraConfig parseCameraConfig(Element cameraConfigElement) {
        CameraConfig cameraConfig = new CameraConfig();
        NodeList cameraNodes = cameraConfigElement.getElementsByTagName("Camera");
        Log.d(TAG, "Found " + cameraNodes.getLength() + " camera configurations.");
        for (int i = 0; i < cameraNodes.getLength(); i++) {
            Node node = cameraNodes.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE) {
                Camera parsedCamera = parseCamera((Element) node);
                if (parsedCamera != null) {
                    cameraConfig.getCameras().add(parsedCamera);
                    Log.d(TAG, "Parsed Camera: " + parsedCamera);
                }
            }
        }
        return cameraConfig;
    }

    @Nullable
    private static Camera parseCamera(Element cameraElement) {
        try {
            Camera camera = new Camera();
            camera.setId(cameraElement.getAttribute("id")); // ID is required

            // Orientation is required
            camera.setOrientation(Integer.parseInt(cameraElement.getAttribute("orientation")));

            // Preroll is required
            camera.setPrerollLengthMs(
                    Long.parseLong(cameraElement.getAttribute("prerollLengthMs")));

            // --- ADDED: Parse Optional Width and Height ---
            if (cameraElement.hasAttribute("width")) {
                String widthStr = cameraElement.getAttribute("width");
                try {
                    camera.setWidth(Integer.parseInt(widthStr));
                } catch (NumberFormatException e) {
                    Log.w(TAG, "Invalid width value '" + widthStr + "' for camera id "
                            + camera.getId());
                    // Leave camera.mWidth as null
                }
            } else {
                // Width attribute is missing, camera.mWidth remains null
                Log.d(TAG, "Width attribute missing for camera id " + camera.getId()
                        + ", will use default.");
            }

            if (cameraElement.hasAttribute("height")) {
                String heightStr = cameraElement.getAttribute("height");
                try {
                    camera.setHeight(Integer.parseInt(heightStr));
                } catch (NumberFormatException e) {
                    Log.w(TAG, "Invalid height value '" + heightStr + "' for camera id "
                            + camera.getId());
                    // Leave camera.mHeight as null
                }
            } else {
                // Height attribute is missing, camera.mHeight remains null
                Log.d(TAG, "Height attribute missing for camera id " + camera.getId()
                        + ", will use default.");
            }

            // Basic validation
            if (camera.getId() == null || camera.getId().isEmpty()) {
                Log.w(TAG, "Camera parsed with missing or empty ID.");
                return null;
            }

            return camera;
        } catch (NumberFormatException e) {
            Log.w(TAG, "Error parsing numeric attribute for camera: " + cameraElement.getAttribute(
                    "id"), e);
            return null; // Return null if required numeric parsing fails
        } catch (Exception e) {
            Log.w(TAG, "Error parsing camera element with id: " + cameraElement.getAttribute("id"),
                    e);
            return null;
        }
    }

    private static EventConfig parseEventConfig(Element eventConfigElement) {
        EventConfig eventConfig = new EventConfig();
        NodeList eventTriggerNodes = eventConfigElement.getElementsByTagName("EventTrigger");
        Log.d(TAG, "Found " + eventTriggerNodes.getLength() + " event triggers.");
        for (int i = 0; i < eventTriggerNodes.getLength(); i++) {
            Node node = eventTriggerNodes.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE) {
                EventTrigger parsedTrigger = parseEventTrigger((Element) node);
                if (parsedTrigger != null) { // Check if parsing succeeded
                    eventConfig.getEventTriggers().add(parsedTrigger);
                    Log.d(TAG, "Parsed EventTrigger: " + parsedTrigger.getName());
                }
            }
        }
        return eventConfig;
    }

    @Nullable
    private static EventTrigger parseEventTrigger(Element eventTriggerElement) {
        try {
            EventTrigger eventTrigger = new EventTrigger();

            eventTrigger.setName(eventTriggerElement.getAttribute("name")); // Required

            // Cameras (Required, Comma-separated)
            String camerasAttr = eventTriggerElement.getAttribute("cameras");
            if (camerasAttr == null || camerasAttr.trim().isEmpty()) {
                Log.w(TAG, "EventTrigger '" + eventTrigger.getName()
                        + "' missing required 'cameras' attribute.");
                return null;
            }
            String[] cameraIdStrings = camerasAttr.split(",");
            if (cameraIdStrings.length == 0) {
                Log.w(TAG, "EventTrigger '" + eventTrigger.getName()
                        + "' has empty 'cameras' attribute.");
                return null;
            }
            for (String cameraIdString : cameraIdStrings) {
                String trimmedId = cameraIdString.trim();
                if (!trimmedId.isEmpty()) {
                    eventTrigger.addCameraId(trimmedId);
                }
            }
            if (eventTrigger.getCameraIds() == null || eventTrigger.getCameraIds().isEmpty()) {
                Log.w(TAG, "EventTrigger '" + eventTrigger.getName()
                        + "' has no valid camera IDs after parsing.");
                return null;
            }


            eventTrigger.setSensorPropertyID(
                    eventTriggerElement.getAttribute("sensorPropertyID")); // Required

            // SensorValueType (Required)
            String valueTypeStr = eventTriggerElement.getAttribute("sensorValueType");
            if (valueTypeStr == null || valueTypeStr.isEmpty()) {
                Log.e(TAG, "EventTrigger '" + eventTrigger.getName()
                        + "' missing required 'sensorValueType' attribute.");
                return null;
            }
            try {
                eventTrigger.setSensorValueType(
                        EventTrigger.SensorValueType.valueOf(valueTypeStr.toUpperCase()));
            } catch (IllegalArgumentException e) {
                Log.w(TAG, "EventTrigger '" + eventTrigger.getName()
                        + "' has invalid 'sensorValueType': " + valueTypeStr);
                return null;
            }


            // ThresholdType (Required)
            String thresholdTypeStr = eventTriggerElement.getAttribute("thresholdType");
            if (thresholdTypeStr == null || thresholdTypeStr.isEmpty()) {
                Log.w(TAG, "EventTrigger '" + eventTrigger.getName()
                        + "' missing required 'thresholdType' attribute.");
                return null;
            }
            try {
                eventTrigger.setThresholdType(
                        EventTrigger.ThresholdType.valueOf(thresholdTypeStr.toUpperCase()));
            } catch (IllegalArgumentException e) {
                Log.w(TAG, "EventTrigger '" + eventTrigger.getName()
                        + "' has invalid 'thresholdType': " + thresholdTypeStr);
                return null;
            }

            eventTrigger.setThresholdValue(
                    eventTriggerElement.getAttribute("thresholdValue")); // Required

            // Description (Optional)
            if (eventTriggerElement.hasAttribute("description")) {
                eventTrigger.setDescription(eventTriggerElement.getAttribute("description"));
            } else {
                // Default handled by schema, but explicit doesn't hurt
                eventTrigger.setDescription("");
            }

            // ThresholdExtra (Optional)
            if (eventTriggerElement.hasAttribute("thresholdExtra")) {
                eventTrigger.setThresholdExtra(eventTriggerElement.getAttribute("thresholdExtra"));
            } else {
                eventTrigger.setThresholdExtra(THRESHOLD_EXTRA); // Use constant default
            }

            // TriggerCooldown (Optional)
            if (eventTriggerElement.hasAttribute("triggerCooldown")) {
                try {
                    eventTrigger.setTriggerCooldown(
                            Integer.parseInt(eventTriggerElement.getAttribute("triggerCooldown")));
                } catch (NumberFormatException e) {
                    Log.w(TAG, "Invalid triggerCooldown value for event " + eventTrigger.getName()
                            + ". Using default.");
                    eventTrigger.setTriggerCooldown(TRIGGER_COOLDOWN);
                }
            } else {
                eventTrigger.setTriggerCooldown(TRIGGER_COOLDOWN); // Use constant default
            }

            // RecordingLengthMs (Required)
            eventTrigger.setRecordingLengthMs(
                    Long.parseLong(eventTriggerElement.getAttribute("recordingLengthMs")));

            // Basic validation
            if (eventTrigger.getName() == null || eventTrigger.getName().isEmpty()
                    || eventTrigger.getSensorPropertyID() == null
                    || eventTrigger.getSensorPropertyID().isEmpty()
                    || eventTrigger.getThresholdValue() == null) {
                Log.w(TAG, "EventTrigger is missing required attributes after parsing: "
                        + eventTrigger.getName());
                return null;
            }

            return eventTrigger;
        } catch (NumberFormatException e) {
            Log.e(TAG, "Error parsing numeric attribute for event trigger: "
                    + eventTriggerElement.getAttribute("name"), e);
            return null;
        } catch (Exception e) {
            Log.e(TAG, "Error parsing event trigger element with name: "
                    + eventTriggerElement.getAttribute("name"), e);
            return null;
        }
    }
}