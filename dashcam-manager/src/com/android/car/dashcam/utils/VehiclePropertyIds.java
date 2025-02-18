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

/**
 * A copy of android.car.VehiclePropertyIds.
 * Useful development tool for debugging purposes.
 */
final class VehiclePropertyIds {
    // 0 off, 1 enabled, 2 activated, 3 override.
    static final int AUTOMATIC_EMERGENCY_BRAKING_STATE = 289411073;
    static final int INVALID = 0;
    static final int INFO_VIN = 286261504;
    static final int INFO_MAKE = 286261505;
    static final int INFO_MODEL = 286261506;
    static final int INFO_MODEL_YEAR = 289407235;
    static final int INFO_FUEL_CAPACITY = 291504388;
    static final int INFO_FUEL_TYPE = 289472773;
    static final int INFO_EV_BATTERY_CAPACITY = 291504390;
    static final int INFO_EV_CONNECTOR_TYPE = 289472775;
    static final int INFO_FUEL_DOOR_LOCATION = 289407240;
    static final int INFO_EV_PORT_LOCATION = 289407241;
    static final int INFO_MULTI_EV_PORT_LOCATIONS = 289472780;
    static final int INFO_DRIVER_SEAT = 356516106;
    static final int INFO_EXTERIOR_DIMENSIONS = 289472779;
    static final int PERF_ODOMETER = 291504644;
    // Car#PERMISSION_SPEED dangerous - in meteres per second.
    static final int PERF_VEHICLE_SPEED = 291504647;
    static final int PERF_VEHICLE_SPEED_DISPLAY = 291504648;
    static final int PERF_STEERING_ANGLE = 291504649;
    static final int PERF_REAR_STEERING_ANGLE = 291504656;
    static final int ENGINE_COOLANT_TEMP = 291504897;
    static final int ENGINE_OIL_LEVEL = 289407747;
    static final int ENGINE_OIL_TEMP = 291504900;
    static final int ENGINE_RPM = 291504901;
    static final int WHEEL_TICK = 290521862;
    static final int FUEL_LEVEL = 291504903;
    static final int FUEL_DOOR_OPEN = 287310600;
    static final int EV_BATTERY_LEVEL = 291504905;
    static final int EV_CHARGE_PORT_OPEN = 287310602;
    static final int EV_CHARGE_PORT_CONNECTED = 287310603;
    static final int EV_BATTERY_INSTANTANEOUS_CHARGE_RATE = 291504908;
    static final int RANGE_REMAINING = 291504904;
    static final int TIRE_PRESSURE = 392168201;
    static final int CRITICALLY_LOW_TIRE_PRESSURE = 392168202;
    static final int GEAR_SELECTION = 289408000;
    static final int CURRENT_GEAR = 289408001;
    static final int PARKING_BRAKE_ON = 287310850;
    static final int PARKING_BRAKE_AUTO_APPLY = 287310851;
    static final int FUEL_LEVEL_LOW = 287310853;
    static final int NIGHT_MODE = 287310855;
    static final int TURN_SIGNAL_STATE = 289408008;
    static final int IGNITION_STATE = 289408009;
    static final int ABS_ACTIVE = 287310858;
    static final int TRACTION_CONTROL_ACTIVE = 287310859;
    static final int HVAC_FAN_SPEED = 356517120;
    static final int HVAC_FAN_DIRECTION = 356517121;
    static final int HVAC_TEMPERATURE_CURRENT = 358614274;
    static final int HVAC_TEMPERATURE_SET = 358614275;
    static final int HVAC_TEMPERATURE_VALUE_SUGGESTION = 291570965;
    static final int HVAC_DEFROSTER = 320865540;
    static final int HVAC_AC_ON = 354419973;
    static final int HVAC_MAX_AC_ON = 354419974;
    static final int HVAC_MAX_DEFROST_ON = 354419975;
    static final int HVAC_RECIRC_ON = 354419976;
    static final int HVAC_DUAL_ON = 354419977;
    static final int HVAC_AUTO_ON = 354419978;
    static final int HVAC_SEAT_TEMPERATURE = 356517131;
    static final int HVAC_SIDE_MIRROR_HEAT = 339739916;
    static final int HVAC_STEERING_WHEEL_HEAT = 289408269;
    static final int HVAC_TEMPERATURE_DISPLAY_UNITS = 289408270;
    static final int HVAC_ACTUAL_FAN_SPEED_RPM = 356517135;
    static final int HVAC_POWER_ON = 354419984;
    static final int HVAC_FAN_DIRECTION_AVAILABLE = 356582673;
    static final int HVAC_AUTO_RECIRC_ON = 354419986;
    static final int HVAC_SEAT_VENTILATION = 356517139;
    static final int HVAC_ELECTRIC_DEFROSTER_ON = 320865556;
    static final int DISTANCE_DISPLAY_UNITS = 289408512;
    static final int FUEL_VOLUME_DISPLAY_UNITS = 289408513;
    static final int TIRE_PRESSURE_DISPLAY_UNITS = 289408514;
    static final int EV_BATTERY_DISPLAY_UNITS = 289408515;
    static final int VEHICLE_SPEED_DISPLAY_UNITS = 289408516;
    static final int FUEL_CONSUMPTION_UNITS_DISTANCE_OVER_VOLUME = 287311364;
    static final int ENV_OUTSIDE_TEMPERATURE = 291505923;
    static final int AP_POWER_STATE_REQ = 289475072;
    static final int AP_POWER_STATE_REPORT = 289475073;
    static final int AP_POWER_BOOTUP_REASON = 289409538;
    static final int DISPLAY_BRIGHTNESS = 289409539;
    static final int HW_KEY_INPUT = 289475088;
    static final int DOOR_POS = 373295872;
    static final int DOOR_MOVE = 373295873;
    static final int DOOR_LOCK = 371198722;
    static final int MIRROR_Z_POS = 339741504;
    static final int MIRROR_Z_MOVE = 339741505;
    static final int MIRROR_Y_POS = 339741506;
    static final int MIRROR_Y_MOVE = 339741507;
    static final int MIRROR_LOCK = 287312708;
    static final int MIRROR_FOLD = 287312709;
    static final int SEAT_MEMORY_SELECT = 356518784;
    static final int SEAT_MEMORY_SET = 356518785;
    static final int SEAT_BELT_BUCKLED = 354421634;
    static final int SEAT_BELT_HEIGHT_POS = 356518787;
    static final int SEAT_BELT_HEIGHT_MOVE = 356518788;
    static final int SEAT_FORE_AFT_POS = 356518789;
    static final int SEAT_FORE_AFT_MOVE = 356518790;
    static final int SEAT_BACKREST_ANGLE_1_POS = 356518791;
    static final int SEAT_BACKREST_ANGLE_1_MOVE = 356518792;
    static final int SEAT_BACKREST_ANGLE_2_POS = 356518793;
    static final int SEAT_BACKREST_ANGLE_2_MOVE = 356518794;
    static final int SEAT_HEIGHT_POS = 356518795;
    static final int SEAT_HEIGHT_MOVE = 356518796;
    static final int SEAT_DEPTH_POS = 356518797;
    static final int SEAT_DEPTH_MOVE = 356518798;
    static final int SEAT_TILT_POS = 356518799;
    static final int SEAT_TILT_MOVE = 356518800;
    static final int SEAT_LUMBAR_FORE_AFT_POS = 356518801;
    static final int SEAT_LUMBAR_FORE_AFT_MOVE = 356518802;
    static final int SEAT_LUMBAR_SIDE_SUPPORT_POS = 356518803;
    static final int SEAT_LUMBAR_SIDE_SUPPORT_MOVE = 356518804;
    static final int SEAT_HEADREST_HEIGHT_POS = 289409941;
    static final int SEAT_HEADREST_HEIGHT_MOVE = 356518806;
    static final int SEAT_HEADREST_ANGLE_POS = 356518807;
    static final int SEAT_HEADREST_ANGLE_MOVE = 356518808;
    static final int SEAT_HEADREST_FORE_AFT_POS = 356518809;
    static final int SEAT_HEADREST_FORE_AFT_MOVE = 356518810;
    static final int SEAT_OCCUPANCY = 356518832;
    static final int WINDOW_POS = 322964416;
    static final int WINDOW_MOVE = 322964417;
    static final int WINDOW_LOCK = 320867268;
    static final int VEHICLE_MAP_SERVICE = 299895808;
    static final int OBD2_LIVE_FRAME = 299896064;
    static final int OBD2_FREEZE_FRAME = 299896065;
    static final int OBD2_FREEZE_FRAME_INFO = 299896066;
    static final int OBD2_FREEZE_FRAME_CLEAR = 299896067;
    static final int HEADLIGHTS_STATE = 289410560;
    static final int HIGH_BEAM_LIGHTS_STATE = 289410561;
    static final int FOG_LIGHTS_STATE = 289410562;
    static final int HAZARD_LIGHTS_STATE = 289410563;
    static final int HEADLIGHTS_SWITCH = 289410576;
    static final int HIGH_BEAM_LIGHTS_SWITCH = 289410577;
    static final int FOG_LIGHTS_SWITCH = 289410578;
    static final int HAZARD_LIGHTS_SWITCH = 289410579;
    static final int CABIN_LIGHTS_STATE = 289410817;
    static final int CABIN_LIGHTS_SWITCH = 289410818;
    static final int READING_LIGHTS_STATE = 356519683;
    static final int READING_LIGHTS_SWITCH = 356519684;
    static final int INITIAL_USER_INFO = 299896583;
    static final int SWITCH_USER = 299896584;
    static final int CREATE_USER = 299896585;
    static final int REMOVE_USER = 299896586;
    static final int USER_IDENTIFICATION_ASSOCIATION = 299896587;
    static final int POWER_POLICY_REQ = 286265121;
    static final int POWER_POLICY_GROUP_REQ = 286265122;
    static final int CURRENT_POWER_POLICY = 286265123;
    static final int WATCHDOG_ALIVE = 290459441;
    static final int WATCHDOG_TERMINATED_PROCESS = 299896626;
    static final int VHAL_HEARTBEAT = 290459443;
    static final int CLUSTER_SWITCH_UI = 289410868;
    static final int CLUSTER_DISPLAY_STATE = 289476405;
    static final int CLUSTER_REPORT_STATE = 299896630;
    static final int CLUSTER_REQUEST_DISPLAY = 289410871;
    static final int CLUSTER_NAVIGATION_STATE = 292556600;
    static final int EPOCH_TIME = 290457094;
    static final int STORAGE_ENCRYPTION_BINDING_SEED = 292554247;
    static final int ELECTRONIC_TOLL_COLLECTION_CARD_TYPE = 289410873;
    static final int ELECTRONIC_TOLL_COLLECTION_CARD_STATUS = 289410874;
    static final int FRONT_FOG_LIGHTS_STATE = 289410875;
    static final int FRONT_FOG_LIGHTS_SWITCH = 289410876;
    static final int REAR_FOG_LIGHTS_STATE = 289410877;
    static final int REAR_FOG_LIGHTS_SWITCH = 289410878;
    static final int EV_CHARGE_CURRENT_DRAW_LIMIT = 291508031;
    static final int EV_CHARGE_PERCENT_LIMIT = 291508032;
    static final int EV_CHARGE_STATE = 289410881;
    static final int EV_CHARGE_SWITCH = 287313730;
    static final int EV_CHARGE_TIME_REMAINING = 289410883;
    static final int EV_REGENERATIVE_BRAKING_STATE = 289410884;
    static final int VEHICLE_CURB_WEIGHT = 289410886;
    static final int TRAILER_PRESENT = 289410885;
    // 1 no warning, 2 warning
    public final int FORWARD_COLLISION_WARNING_STATE = 289411075;

    private VehiclePropertyIds() {
    }

    static String toString(int property) {
        switch (property) {
            case INVALID:
                return "INVALID";
            case INFO_VIN:
                return "INFO_VIN";
            case INFO_MAKE:
                return "INFO_MAKE";
            case INFO_MODEL:
                return "INFO_MODEL";
            case INFO_MODEL_YEAR:
                return "INFO_MODEL_YEAR";
            case INFO_FUEL_CAPACITY:
                return "INFO_FUEL_CAPACITY";
            case INFO_FUEL_TYPE:
                return "INFO_FUEL_TYPE";
            case INFO_EV_BATTERY_CAPACITY:
                return "INFO_EV_BATTERY_CAPACITY";
            case INFO_MULTI_EV_PORT_LOCATIONS:
                return "INFO_MULTI_EV_PORT_LOCATIONS";
            case INFO_EV_CONNECTOR_TYPE:
                return "INFO_EV_CONNECTOR_TYPE";
            case INFO_FUEL_DOOR_LOCATION:
                return "INFO_FUEL_DOOR_LOCATION";
            case INFO_EV_PORT_LOCATION:
                return "INFO_EV_PORT_LOCATION";
            case INFO_DRIVER_SEAT:
                return "INFO_DRIVER_SEAT";
            case INFO_EXTERIOR_DIMENSIONS:
                return "INFO_EXTERIOR_DIMENSIONS";
            case PERF_ODOMETER:
                return "PERF_ODOMETER";
            case PERF_VEHICLE_SPEED:
                return "PERF_VEHICLE_SPEED";
            case PERF_VEHICLE_SPEED_DISPLAY:
                return "PERF_VEHICLE_SPEED_DISPLAY";
            case PERF_STEERING_ANGLE:
                return "PERF_STEERING_ANGLE";
            case PERF_REAR_STEERING_ANGLE:
                return "PERF_REAR_STEERING_ANGLE";
            case ENGINE_COOLANT_TEMP:
                return "ENGINE_COOLANT_TEMP";
            case ENGINE_OIL_LEVEL:
                return "ENGINE_OIL_LEVEL";
            case ENGINE_OIL_TEMP:
                return "ENGINE_OIL_TEMP";
            case ENGINE_RPM:
                return "ENGINE_RPM";
            case WHEEL_TICK:
                return "WHEEL_TICK";
            case FUEL_LEVEL:
                return "FUEL_LEVEL";
            case FUEL_DOOR_OPEN:
                return "FUEL_DOOR_OPEN";
            case EV_BATTERY_LEVEL:
                return "EV_BATTERY_LEVEL";
            case EV_CHARGE_PORT_OPEN:
                return "EV_CHARGE_PORT_OPEN";
            case EV_CHARGE_PORT_CONNECTED:
                return "EV_CHARGE_PORT_CONNECTED";
            case EV_BATTERY_INSTANTANEOUS_CHARGE_RATE:
                return "EV_BATTERY_INSTANTANEOUS_CHARGE_RATE";
            case RANGE_REMAINING:
                return "RANGE_REMAINING";
            case TIRE_PRESSURE:
                return "TIRE_PRESSURE";
            case CRITICALLY_LOW_TIRE_PRESSURE:
                return "CRITICALLY_LOW_TIRE_PRESSURE";
            case GEAR_SELECTION:
                return "GEAR_SELECTION";
            case CURRENT_GEAR:
                return "CURRENT_GEAR";
            case PARKING_BRAKE_ON:
                return "PARKING_BRAKE_ON";
            case PARKING_BRAKE_AUTO_APPLY:
                return "PARKING_BRAKE_AUTO_APPLY";
            case FUEL_LEVEL_LOW:
                return "FUEL_LEVEL_LOW";
            case NIGHT_MODE:
                return "NIGHT_MODE";
            case TURN_SIGNAL_STATE:
                return "TURN_SIGNAL_STATE";
            case IGNITION_STATE:
                return "IGNITION_STATE";
            case ABS_ACTIVE:
                return "ABS_ACTIVE";
            case TRACTION_CONTROL_ACTIVE:
                return "TRACTION_CONTROL_ACTIVE";
            case HVAC_FAN_SPEED:
                return "HVAC_FAN_SPEED";
            case HVAC_FAN_DIRECTION:
                return "HVAC_FAN_DIRECTION";
            case HVAC_TEMPERATURE_CURRENT:
                return "HVAC_TEMPERATURE_CURRENT";
            case HVAC_TEMPERATURE_SET:
                return "HVAC_TEMPERATURE_SET";
            case HVAC_TEMPERATURE_VALUE_SUGGESTION:
                return "HVAC_TEMPERATURE_VALUE_SUGGESTION";
            case HVAC_DEFROSTER:
                return "HVAC_DEFROSTER";
            case HVAC_AC_ON:
                return "HVAC_AC_ON";
            case HVAC_MAX_AC_ON:
                return "HVAC_MAX_AC_ON";
            case HVAC_MAX_DEFROST_ON:
                return "HVAC_MAX_DEFROST_ON";
            case HVAC_RECIRC_ON:
                return "HVAC_RECIRC_ON";
            case HVAC_DUAL_ON:
                return "HVAC_DUAL_ON";
            case HVAC_AUTO_ON:
                return "HVAC_AUTO_ON";
            case HVAC_SEAT_TEMPERATURE:
                return "HVAC_SEAT_TEMPERATURE";
            case HVAC_SIDE_MIRROR_HEAT:
                return "HVAC_SIDE_MIRROR_HEAT";
            case HVAC_STEERING_WHEEL_HEAT:
                return "HVAC_STEERING_WHEEL_HEAT";
            case HVAC_TEMPERATURE_DISPLAY_UNITS:
                return "HVAC_TEMPERATURE_DISPLAY_UNITS";
            case HVAC_ACTUAL_FAN_SPEED_RPM:
                return "HVAC_ACTUAL_FAN_SPEED_RPM";
            case HVAC_POWER_ON:
                return "HVAC_POWER_ON";
            case HVAC_FAN_DIRECTION_AVAILABLE:
                return "HVAC_FAN_DIRECTION_AVAILABLE";
            case HVAC_AUTO_RECIRC_ON:
                return "HVAC_AUTO_RECIRC_ON";
            case HVAC_SEAT_VENTILATION:
                return "HVAC_SEAT_VENTILATION";
            case HVAC_ELECTRIC_DEFROSTER_ON:
                return "HVAC_ELECTRIC_DEFROSTER_ON";
            case DISTANCE_DISPLAY_UNITS:
                return "DISTANCE_DISPLAY_UNITS";
            case FUEL_VOLUME_DISPLAY_UNITS:
                return "FUEL_VOLUME_DISPLAY_UNITS";
            case TIRE_PRESSURE_DISPLAY_UNITS:
                return "TIRE_PRESSURE_DISPLAY_UNITS";
            case EV_BATTERY_DISPLAY_UNITS:
                return "EV_BATTERY_DISPLAY_UNITS";
            case FUEL_CONSUMPTION_UNITS_DISTANCE_OVER_VOLUME:
                return "FUEL_CONSUMPTION_UNITS_DISTANCE_OVER_VOLUME";
            case ENV_OUTSIDE_TEMPERATURE:
                return "ENV_OUTSIDE_TEMPERATURE";
            case AP_POWER_STATE_REQ:
                return "AP_POWER_STATE_REQ";
            case AP_POWER_STATE_REPORT:
                return "AP_POWER_STATE_REPORT";
            case AP_POWER_BOOTUP_REASON:
                return "AP_POWER_BOOTUP_REASON";
            case DISPLAY_BRIGHTNESS:
                return "DISPLAY_BRIGHTNESS";
            case HW_KEY_INPUT:
                return "HW_KEY_INPUT";
            case DOOR_POS:
                return "DOOR_POS";
            case DOOR_MOVE:
                return "DOOR_MOVE";
            case DOOR_LOCK:
                return "DOOR_LOCK";
            case MIRROR_Z_POS:
                return "MIRROR_Z_POS";
            case MIRROR_Z_MOVE:
                return "MIRROR_Z_MOVE";
            case MIRROR_Y_POS:
                return "MIRROR_Y_POS";
            case MIRROR_Y_MOVE:
                return "MIRROR_Y_MOVE";
            case MIRROR_LOCK:
                return "MIRROR_LOCK";
            case MIRROR_FOLD:
                return "MIRROR_FOLD";
            case SEAT_MEMORY_SELECT:
                return "SEAT_MEMORY_SELECT";
            case SEAT_MEMORY_SET:
                return "SEAT_MEMORY_SET";
            case SEAT_BELT_BUCKLED:
                return "SEAT_BELT_BUCKLED";
            case SEAT_BELT_HEIGHT_POS:
                return "SEAT_BELT_HEIGHT_POS";
            case SEAT_BELT_HEIGHT_MOVE:
                return "SEAT_BELT_HEIGHT_MOVE";
            case SEAT_FORE_AFT_POS:
                return "SEAT_FORE_AFT_POS";
            case SEAT_FORE_AFT_MOVE:
                return "SEAT_FORE_AFT_MOVE";
            case SEAT_BACKREST_ANGLE_1_POS:
                return "SEAT_BACKREST_ANGLE_1_POS";
            case SEAT_BACKREST_ANGLE_1_MOVE:
                return "SEAT_BACKREST_ANGLE_1_MOVE";
            case SEAT_BACKREST_ANGLE_2_POS:
                return "SEAT_BACKREST_ANGLE_2_POS";
            case SEAT_BACKREST_ANGLE_2_MOVE:
                return "SEAT_BACKREST_ANGLE_2_MOVE";
            case SEAT_HEIGHT_POS:
                return "SEAT_HEIGHT_POS";
            case SEAT_HEIGHT_MOVE:
                return "SEAT_HEIGHT_MOVE";
            case SEAT_DEPTH_POS:
                return "SEAT_DEPTH_POS";
            case SEAT_DEPTH_MOVE:
                return "SEAT_DEPTH_MOVE";
            case SEAT_TILT_POS:
                return "SEAT_TILT_POS";
            case SEAT_TILT_MOVE:
                return "SEAT_TILT_MOVE";
            case SEAT_LUMBAR_FORE_AFT_POS:
                return "SEAT_LUMBAR_FORE_AFT_POS";
            case SEAT_LUMBAR_FORE_AFT_MOVE:
                return "SEAT_LUMBAR_FORE_AFT_MOVE";
            case SEAT_LUMBAR_SIDE_SUPPORT_POS:
                return "SEAT_LUMBAR_SIDE_SUPPORT_POS";
            case SEAT_LUMBAR_SIDE_SUPPORT_MOVE:
                return "SEAT_LUMBAR_SIDE_SUPPORT_MOVE";
            case SEAT_HEADREST_HEIGHT_POS:
                return "SEAT_HEADREST_HEIGHT_POS";
            case SEAT_HEADREST_HEIGHT_MOVE:
                return "SEAT_HEADREST_HEIGHT_MOVE";
            case SEAT_HEADREST_ANGLE_POS:
                return "SEAT_HEADREST_ANGLE_POS";
            case SEAT_HEADREST_ANGLE_MOVE:
                return "SEAT_HEADREST_ANGLE_MOVE";
            case SEAT_HEADREST_FORE_AFT_POS:
                return "SEAT_HEADREST_FORE_AFT_POS";
            case SEAT_HEADREST_FORE_AFT_MOVE:
                return "SEAT_HEADREST_FORE_AFT_MOVE";
            case SEAT_OCCUPANCY:
                return "SEAT_OCCUPANCY";
            case WINDOW_POS:
                return "WINDOW_POS";
            case WINDOW_MOVE:
                return "WINDOW_MOVE";
            case WINDOW_LOCK:
                return "WINDOW_LOCK";
            case VEHICLE_MAP_SERVICE:
                return "VEHICLE_MAP_SERVICE";
            case OBD2_LIVE_FRAME:
                return "OBD2_LIVE_FRAME";
            case OBD2_FREEZE_FRAME:
                return "OBD2_FREEZE_FRAME";
            case OBD2_FREEZE_FRAME_INFO:
                return "OBD2_FREEZE_FRAME_INFO";
            case OBD2_FREEZE_FRAME_CLEAR:
                return "OBD2_FREEZE_FRAME_CLEAR";
            case HEADLIGHTS_STATE:
                return "HEADLIGHTS_STATE";
            case HIGH_BEAM_LIGHTS_STATE:
                return "HIGH_BEAM_LIGHTS_STATE";
            case FOG_LIGHTS_STATE:
                return "FOG_LIGHTS_STATE";
            case HAZARD_LIGHTS_STATE:
                return "HAZARD_LIGHTS_STATE";
            case HEADLIGHTS_SWITCH:
                return "HEADLIGHTS_SWITCH";
            case HIGH_BEAM_LIGHTS_SWITCH:
                return "HIGH_BEAM_LIGHTS_SWITCH";
            case FOG_LIGHTS_SWITCH:
                return "FOG_LIGHTS_SWITCH";
            case HAZARD_LIGHTS_SWITCH:
                return "HAZARD_LIGHTS_SWITCH";
            case CABIN_LIGHTS_STATE:
                return "CABIN_LIGHTS_STATE";
            case CABIN_LIGHTS_SWITCH:
                return "CABIN_LIGHTS_SWITCH";
            case READING_LIGHTS_STATE:
                return "READING_LIGHTS_STATE";
            case READING_LIGHTS_SWITCH:
                return "READING_LIGHTS_SWITCH";
            case VEHICLE_SPEED_DISPLAY_UNITS:
                return "VEHICLE_SPEED_DISPLAY_UNITS";
            case INITIAL_USER_INFO:
                return "INITIAL_USER_INFO";
            case SWITCH_USER:
                return "SWITCH_USER";
            case CREATE_USER:
                return "CREATE_USER";
            case REMOVE_USER:
                return "REMOVE_USER";
            case USER_IDENTIFICATION_ASSOCIATION:
                return "USER_IDENTIFICATION_ASSOCIATION";
            case POWER_POLICY_REQ:
                return "POWER_POLICY_REQ";
            case POWER_POLICY_GROUP_REQ:
                return "POWER_POLICY_GROUP_REQ";
            case CURRENT_POWER_POLICY:
                return "CURRENT_POWER_POLICY";
            case WATCHDOG_ALIVE:
                return "WATCHDOG_ALIVE";
            case WATCHDOG_TERMINATED_PROCESS:
                return "WATCHDOG_TERMINATED_PROCESS";
            case VHAL_HEARTBEAT:
                return "VHAL_HEARTBEAT";
            case CLUSTER_SWITCH_UI:
                return "CLUSTER_SWITCH_UI";
            case CLUSTER_DISPLAY_STATE:
                return "CLUSTER_DISPLAY_STATE";
            case CLUSTER_REPORT_STATE:
                return "CLUSTER_REPORT_STATE";
            case CLUSTER_REQUEST_DISPLAY:
                return "CLUSTER_REQUEST_DISPLAY";
            case CLUSTER_NAVIGATION_STATE:
                return "CLUSTER_NAVIGATION_STATE";
            case EPOCH_TIME:
                return "EPOCH_TIME";
            case STORAGE_ENCRYPTION_BINDING_SEED:
                return "STORAGE_ENCRYPTION_BINDING_SEED";
            case ELECTRONIC_TOLL_COLLECTION_CARD_STATUS:
                return "ELECTRONIC_TOLL_COLLECTION_CARD_STATUS";
            case ELECTRONIC_TOLL_COLLECTION_CARD_TYPE:
                return "ELECTRONIC_TOLL_COLLECTION_CARD_TYPE";
            case FRONT_FOG_LIGHTS_STATE:
                return "FRONT_FOG_LIGHTS_STATE";
            case FRONT_FOG_LIGHTS_SWITCH:
                return "FRONT_FOG_LIGHTS_SWITCH";
            case REAR_FOG_LIGHTS_STATE:
                return "REAR_FOG_LIGHTS_STATE";
            case REAR_FOG_LIGHTS_SWITCH:
                return "REAR_FOG_LIGHTS_SWITCH";
            case EV_CHARGE_CURRENT_DRAW_LIMIT:
                return "EV_CHARGE_CURRENT_DRAW_LIMIT";
            case EV_CHARGE_PERCENT_LIMIT:
                return "EV_CHARGE_PERCENT_LIMIT";
            case EV_CHARGE_STATE:
                return "EV_CHARGE_STATE";
            case EV_CHARGE_SWITCH:
                return "EV_CHARGE_SWITCH";
            case EV_CHARGE_TIME_REMAINING:
                return "EV_CHARGE_TIME_REMAINING";
            case EV_REGENERATIVE_BRAKING_STATE:
                return "EV_REGENERATIVE_BRAKING_STATE";
            case VEHICLE_CURB_WEIGHT:
                return "VEHICLE_CURB_WEIGHT";
            case TRAILER_PRESENT:
                return "TRAILER_PRESENT";
            default:
                return "0x" + Integer.toHexString(property);
        }
    }
}
