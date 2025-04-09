/*
 * Copyright 2024 The Android Open Source Project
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

import android.car.Car;
import android.content.Context;
import android.location.LocationManager;
import android.os.Binder;
import android.provider.Settings;
import android.util.Log;

import com.android.car.dashcam.config.ConfigReader;
import com.android.car.dashcam.config.EventTrigger;
import com.android.car.dashcam.sink.data.SensorManagerTrigger;
import com.android.car.dashcam.sink.data.Trigger;
import com.android.car.dashcam.sink.data.TriggerDesc;
import com.android.car.dashcam.sink.data.TriggerDispatcher;
import com.android.car.dashcam.sink.data.VHALTrigger;
import com.android.car.dashcam.sink.data.evaluator.Average;
import com.android.car.dashcam.sink.data.evaluator.Binary;
import com.android.car.dashcam.sink.data.evaluator.BooleanArithmetic;
import com.android.car.dashcam.sink.data.evaluator.Equals;
import com.android.car.dashcam.sink.data.evaluator.Evaluator;
import com.android.car.dashcam.sink.data.evaluator.Leap;
import com.android.car.dashcam.sink.data.evaluator.LeapAverage;
import com.android.car.dashcam.sink.data.evaluator.LeapOver;
import com.android.car.dashcam.sink.data.evaluator.NumberArithmetic;
import com.android.car.dashcam.sink.data.evaluator.NumberArrayArithmetic;
import com.android.car.dashcam.sink.data.evaluator.Peak;
import com.android.car.dashcam.sink.data.evaluator.PeakHold;
import com.android.car.dashcam.sink.data.evaluator.StringArithmetic;
import com.android.car.dashcam.source.SensorGroup;
import com.android.car.dashcam.source.data.SensorDataSource;
import com.android.car.dashcam.source.data.SensorManagerDataGroup;
import com.android.car.dashcam.source.data.VHALSensorDataGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Default implementation of  {@link ITriggerModule}.
 * <p>
 * Builds <@link Trigger> list with all {@link SensorGroup}s.
 * </p>
 *
 * <p>
 * Provides list of active triggers, and allows add and remove of non-OEM triggers.
 * </p>
 */
public class TriggerModule extends CarDashcamModuleBase implements ITriggerModule {
    private static final String TAG = TriggerModule.class.getSimpleName();
    public static final int NO_INIT_ERROR = 0;
    private static final String TRIGGER_MODULE_ENABLED_SETTING = "dashcam_trigger_module_enabled";
    private static final int TRIGGER_MODULE_ENABLED_DEFAULT = 1;
    private boolean mIsEnabled = true;
    private String mOemClientId;
    private Context mContext;
    private List<SensorGroup> mSensorGroups;
    private TriggerDispatcher mTriggerDispatcher;
    private final List<Trigger<?>> mActiveTriggers = new ArrayList<>();

    @Override
    public int init(Context context, Car car, IRecorderModule recorderBinder, String oemClientId) {
        this.mContext = context;

        mOemClientId = oemClientId;

        this.mTriggerDispatcher = new TriggerDispatcher(mContext, recorderBinder,
                context.getSystemService(LocationManager.class));

        this.mSensorGroups = new ArrayList<>();

        if (context.getResources().getBoolean(R.bool.vhal_enabled)) {
            mSensorGroups.add(new VHALSensorDataGroup(car));
        }
        if (context.getResources().getBoolean(R.bool.sensor_manager_enabled)) {
            mSensorGroups.add(new SensorManagerDataGroup(context));
        }

        mIsEnabled = Settings.Secure.getInt(mContext.getContentResolver(),
                TRIGGER_MODULE_ENABLED_SETTING, TRIGGER_MODULE_ENABLED_DEFAULT) == 1;

        setEnabled(mIsEnabled);

        return NO_INIT_ERROR;
    }

    @Override
    public void setEnabled(boolean enabledTriggerModule) throws SecurityException {
        enforcePermissions(mContext, "android.car.permission.USE_DASHCAM_TRIGGER");
        int callingUid = Binder.getCallingUid();
        String callingPackage = mContext.getPackageManager().getNameForUid(callingUid);

        if (!mOemClientId.equals(callingPackage) && !isServiceCalling(callingUid)) {
            Log.e(TAG, "Only OEM allow listed apps can call setEnabled");
            return;
        }

        mIsEnabled = enabledTriggerModule;
        Settings.Global.putInt(mContext.getContentResolver(), TRIGGER_MODULE_ENABLED_SETTING,
                mIsEnabled ? 1 : 0);

        if (mIsEnabled) {
            enableModule();
        } else {
            disableModule();
        }
    }

    @Override
    public boolean isEnabled() {
        return mIsEnabled;
    }

    private void enableModule() {
        //Clear it out before building again.
        disableModule();

        List<EventTrigger> triggers = Objects.requireNonNull(
                ConfigReader.readConfig(mContext)).getEventConfig().getEventTriggers();

        List<TriggerDesc> oemTriggerDescs = new ArrayList<>();

        for (EventTrigger eventTrigger : triggers) {
            oemTriggerDescs.add(new TriggerDesc(eventTrigger));
        }

        buildTriggers(oemTriggerDescs, mOemClientId);
    }

    private void disableModule() {
        mActiveTriggers.forEach(Trigger::stop);
        mActiveTriggers.clear();
    }

    @Override
    public void addTrigger(TriggerDesc trigger, long sessionId) {
        checkPermissions(sessionId);
        if (!mIsEnabled) {
            Log.w(TAG, "TriggerModule is disabled. Ignoring addTrigger request.");
            return;
        }
        String clientId = mSessionPackageMap.get(sessionId);
        buildTrigger(trigger, clientId);
    }

    @Override
    public void removeTrigger(TriggerDesc trigger, long sessionId) {
        checkPermissions(sessionId);

        if (!mIsEnabled) {
            Log.w(TAG, "TriggerModule is disabled. Ignoring addTrigger request.");
            return;
        }

        String clientId = mSessionPackageMap.get(sessionId);

        //Filter out OEM triggers, match client ID and trigger Descriptions.
        List<Trigger<?>> triggers =
                mActiveTriggers
                        .stream()
                        .filter(it -> !Objects.equals(it.getClientId(), mOemClientId))
                        .filter(it -> Objects.equals(it.getClientId(), clientId))
                        .filter(it -> it.getTriggerDesc().equals(trigger))
                        .collect(Collectors.toCollection(ArrayList::new));

        triggers.forEach(Trigger::stop);
        mActiveTriggers.removeAll(triggers);
    }

    private void buildTriggers(List<TriggerDesc> triggerDescs, String clientId) {
        for (TriggerDesc triggerDesc : triggerDescs) {
            buildTrigger(triggerDesc, clientId);
        }
        Log.v(TAG, "buildTriggers built: " + mActiveTriggers.stream()
                .map(Objects::toString)
                .collect(Collectors.joining()));
    }

    private void buildTrigger(TriggerDesc triggerDesc, String clientId) {
        String sensorSource = triggerDesc.getMonitoringSensorId().split(":")[0];
        switch (sensorSource.toUpperCase(Locale.ROOT)) {
            case "VHAL":
                buildVHALTrigger(triggerDesc, clientId);
                break;
            case "COMPOSITE":
                buildCompositeTrigger(triggerDesc, clientId);
                break;
            case "PERCEPTION":
                buildPerceptionTrigger(triggerDesc, clientId);
                break;
            case "SENSOR_MANAGER":
                buildSensorManagerTrigger(triggerDesc, clientId);
                break;
            case "MANUAL":
            default:
                //Nothing needs to be built
        }
    }

    private void buildVHALTrigger(TriggerDesc triggerDesc, String clientId) {
        SensorDataSource sensorDataSource = (SensorDataSource) getSource(
                triggerDesc.getMonitoringSensorId(), mSensorGroups);

        if (sensorDataSource == null) {
            Log.w(TAG,
                    "VHAL PropertyID: " + triggerDesc.getMonitoringSensorId() + " not supported.");
            return;
        }

        switch (EventTrigger.SensorValueType.valueOf(triggerDesc.getMonitoringSensorValueType())) {
            case INT_ARRAY:
            case FLOAT_ARRAY:
                Trigger<? extends List<Number>> triggerArray = new VHALTrigger<>(clientId,
                        triggerDesc, mTriggerDispatcher, sensorDataSource,
                        createEvaluator(triggerDesc), new NumberArrayArithmetic());
                triggerArray.start();
                mActiveTriggers.add(triggerArray);
                break;

            case INT:
            case FLOAT:
                Trigger<Number> triggerNum = new VHALTrigger<>(clientId, triggerDesc,
                        mTriggerDispatcher, sensorDataSource, createEvaluator(triggerDesc),
                        new NumberArithmetic<>());
                triggerNum.start();
                mActiveTriggers.add(triggerNum);
                break;

            case BOOLEAN:
                Trigger<Boolean> triggerBool = new VHALTrigger<>(clientId, triggerDesc,
                        mTriggerDispatcher, sensorDataSource, createEvaluator(triggerDesc),
                        new BooleanArithmetic());
                triggerBool.start();
                mActiveTriggers.add(triggerBool);
                break;

            case STRING:
                Trigger<String> triggerString = new VHALTrigger<>(clientId, triggerDesc,
                        mTriggerDispatcher, sensorDataSource, createEvaluator(triggerDesc),
                        new StringArithmetic());
                triggerString.start();
                mActiveTriggers.add(triggerString);
                break;

        }
    }

    private void buildSensorManagerTrigger(TriggerDesc triggerDesc, String clientId) {
        SensorDataSource sensorDataSource = (SensorDataSource) getSource(
                triggerDesc.getMonitoringSensorId(), mSensorGroups);

        if (sensorDataSource == null) {
            Log.w(TAG,
                    "SM PropertyID: " + triggerDesc.getMonitoringSensorId() + " not supported.");
            return;
        }
        SensorManagerTrigger<Number> trigger = new SensorManagerTrigger<>(clientId, triggerDesc,
                mTriggerDispatcher, sensorDataSource, createEvaluator(triggerDesc),
                new NumberArrayArithmetic());
        trigger.start();
        mActiveTriggers.add(trigger);
    }

    private void buildCompositeTrigger(TriggerDesc unusedTriggerDesc, String unusedclientId) {
        // TODO:
    }

    private void buildPerceptionTrigger(TriggerDesc unusedTriggerDesc, String unusedclientId) {
        // TODO:
    }

    private <T> Evaluator<T> createEvaluator(TriggerDesc triggerDesc) {
        return switch (EventTrigger.ThresholdType.valueOf(
                triggerDesc.getThresholdType())) {
            case AVERAGE -> new Average<>(triggerDesc);
            case BOOLEAN -> new Binary<>(triggerDesc);
            case EQUALS -> new Equals<>(triggerDesc);
            case LEAP -> new Leap<>(triggerDesc);
            case LEAP_AVERAGE -> new LeapAverage<>(triggerDesc);
            case LEAP_OVER -> new LeapOver<>(triggerDesc);
            case PEAK -> new Peak<>(triggerDesc);
            case PEAK_HOLD -> new PeakHold<>(triggerDesc);
        };
    }

    public List<TriggerDesc> getTriggers() {
        return mActiveTriggers.stream().map(Trigger::getTriggerDesc).collect(Collectors.toList());
    }

    @Override
    public long createSession() {
        return recordSessionId();
    }

    @Override
    public long recordSessionId() {
        enforcePermissions(mContext, "android.car.permission.USE_DASHCAM_TRIGGER");
        int callingUid = Binder.getCallingUid();
        String callingPackage = mContext.getPackageManager().getNameForUid(callingUid);
        long session = generateSessionId();
        mSessionPackageMap.put(session, callingPackage);
        return session;
    }

    private void checkPermissions(long sessionId) {
        enforcePermissions(mContext, "android.car.permission.USE_DASHCAM_TRIGGER");
        int callingUid = Binder.getCallingUid();
        String callingPackage = mContext.getPackageManager().getNameForUid(callingUid);
        if (!mSessionPackageMap.containsKey(sessionId)
                || !mSessionPackageMap.get(sessionId).equals(callingPackage)) {
            throw new SecurityException("Invalid SessionId");
        }
    }

    private boolean isServiceCalling(int callingUid) {
        return callingUid == android.os.Process.myUid();
    }
}
