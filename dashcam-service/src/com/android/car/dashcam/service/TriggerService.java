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
import android.os.RemoteException;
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Default implementation of  {@link ITriggerService}.
 * <p>
 * Builds <@link Trigger> list with all {@link SensorGroup}s.
 * </p>
 *
 * <p>
 * Provides list of active triggers, and allows add and remove of non-OEM triggers.
 * </p>
 */
public class TriggerService extends ITriggerService.Stub implements ICarDashcamServiceBase {
    //Default OEM ID.
    private static final String TAG = TriggerService.class.getSimpleName();
    public static final long OEM_TRIGGER_SESSION_ID = 555;
    private final Context mContext;
    private final Car mCar;
    private final List<SensorGroup> mSensorGroups;
    private final TriggerDispatcher mTriggerDispatcher;
    private final List<TriggerDesc> mConfigTriggerDescs = new ArrayList<>();
    private final List<Trigger<?>> mActiveTriggers = new ArrayList<>();

    /**
     * @param context        used to grab SensorManager
     * @param car            - Connected car reference.
     * @param recorderBinder handle to IRecorderService
     * @param oemSessionId   - SessionID to indicate a trigger is an OEM trigger.
     */
    public TriggerService(Context context, Car car, IRecorderService recorderBinder,
            List<SensorGroup> sensorGroups, long oemSessionId) {
        this.mContext = context;
        this.mCar = car;
        this.mTriggerDispatcher = new TriggerDispatcher(mContext, recorderBinder,
                context.getSystemService(LocationManager.class));
        this.mSensorGroups = sensorGroups;
        init(oemSessionId);
    }

    /**
     * Not implemented, we have a local instance of this service stub API in CarDashcamService
     * which is a foreground service, so this API will not become unreachable. In the case
     * there is a custom ITriggerService Implementation, we need to start the service
     * foregrounded so it does not get collected or shut down by the system. Service is
     * responsible for going foreground.
     */
    @Override
    public void startForeground() throws RemoteException {

    }

    @Override
    public void addTrigger(TriggerDesc trigger, long sessionId) {
        checkPermissions(sessionId);
        buildTrigger(trigger, sessionId);
    }

    @Override
    public void removeTrigger(TriggerDesc trigger, long sessionId) {
        checkPermissions(sessionId);

        //prevent removal of OEM config triggers
        if (mConfigTriggerDescs.contains(trigger)) return;

        List<Trigger<?>> triggers =
                mActiveTriggers
                        .stream()
                        .filter(it -> it.getSessionId() == sessionId)
                        .filter(it -> it.getTriggerDesc().equals(trigger))
                        .collect(Collectors.toCollection(ArrayList::new));

        mActiveTriggers.removeAll(triggers);
    }

    private void init(long sessionId) {

        Log.i(TAG, "SupportedIDs: " + mSensorGroups.stream().map(
                it -> Arrays.toString(it.getSupportedIds())).collect(Collectors.joining()));

        List<EventTrigger> triggers = Objects.requireNonNull(
                ConfigReader.readConfig(mContext)).getEventTriggers().getEventTriggers();

        for (EventTrigger eventTrigger : triggers) {
            mConfigTriggerDescs.add(new TriggerDesc(eventTrigger));
        }

        buildTriggers(sessionId);
    }

    private void buildTriggers(long sessionId) {
        for (TriggerDesc triggerDesc : mConfigTriggerDescs) {
            buildTrigger(triggerDesc, sessionId);
        }
        Log.v(TAG,
                "buildTriggers built: " + mActiveTriggers.stream().map(Objects::toString).collect(
                        Collectors.joining()));
    }

    private void buildTrigger(TriggerDesc triggerDesc, long sessionId) {
        switch (EventTrigger.SensorType.valueOf(triggerDesc.getMonitoringSensorType())) {
            case VHAL:
                buildVHALTrigger(triggerDesc, sessionId);
                break;
            case COMPOSITE:
                buildCompositeTrigger(triggerDesc, sessionId);
                break;
            case PERCEPTION:
                buildPerceptionTrigger(triggerDesc, sessionId);
                break;
            case SENSOR_MANAGER:
                buildSensorManagerTrigger(triggerDesc, sessionId);
                break;
            case MANUAL:
                //Nothing needs to be built
        }
    }

    private void buildVHALTrigger(TriggerDesc triggerDesc, long sessionId) {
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
                Trigger<? extends List<Number>> triggerArray = new VHALTrigger<>(sessionId,
                        triggerDesc, mTriggerDispatcher, sensorDataSource,
                        createEvaluator(triggerDesc), new NumberArrayArithmetic());
                triggerArray.start();
                mActiveTriggers.add(triggerArray);
                break;

            case INT:
            case FLOAT:
                Trigger<Number> triggerNum = new VHALTrigger<>(sessionId, triggerDesc,
                        mTriggerDispatcher, sensorDataSource, createEvaluator(triggerDesc),
                        new NumberArithmetic<>());
                triggerNum.start();
                mActiveTriggers.add(triggerNum);
                break;

            case BOOLEAN:
                Trigger<Boolean> triggerBool = new VHALTrigger<>(sessionId, triggerDesc,
                        mTriggerDispatcher, sensorDataSource, createEvaluator(triggerDesc),
                        new BooleanArithmetic());
                triggerBool.start();
                mActiveTriggers.add(triggerBool);
                break;

            case STRING:
                Trigger<String> triggerString = new VHALTrigger<>(sessionId, triggerDesc,
                        mTriggerDispatcher, sensorDataSource, createEvaluator(triggerDesc),
                        new StringArithmetic());
                triggerString.start();
                mActiveTriggers.add(triggerString);
                break;

        }
    }

    private void buildSensorManagerTrigger(TriggerDesc triggerDesc, long sessionId) {
        SensorDataSource sensorDataSource = (SensorDataSource) getSource(
                triggerDesc.getMonitoringSensorId(), mSensorGroups);
        if (sensorDataSource == null) {
            Log.w(TAG, "SensorManager PropertyID: " + triggerDesc.getMonitoringSensorId() + " not "
                    + "supported.");
            return;
        }
        SensorManagerTrigger<Number> trigger = new SensorManagerTrigger<>(sessionId, triggerDesc,
                mTriggerDispatcher, sensorDataSource, createEvaluator(triggerDesc),
                new NumberArrayArithmetic());
        trigger.start();
        mActiveTriggers.add(trigger);
    }

    private void buildCompositeTrigger(TriggerDesc unusedTriggerDesc, long unusedSessionId) {
        // TODO:
    }

    private void buildPerceptionTrigger(TriggerDesc unusedTriggerDesc, long unusedSessionId) {
        // TODO:
    }

    private <T> Evaluator<T> createEvaluator(TriggerDesc triggerDesc) {
        Evaluator<T> evaluator = null;
        switch (EventTrigger.ThresholdType.valueOf(triggerDesc.getThresholdType())) {
            case AVERAGE:
                evaluator = new Average<>(triggerDesc);
                break;
            case BOOLEAN:
                evaluator = new Binary<>(triggerDesc);
                break;
            case EQUALS:
                evaluator = new Equals<>(triggerDesc);
                break;
            case LEAP:
                evaluator = new Leap<>(triggerDesc);
                break;
            case LEAP_AVERAGE:
                evaluator = new LeapAverage<>(triggerDesc);
                break;
            case LEAP_OVER:
                evaluator = new LeapOver<>(triggerDesc);
                break;
            case PEAK:
                evaluator = new Peak<>(triggerDesc);
                break;
            case PEAK_HOLD:
                evaluator = new PeakHold<>(triggerDesc);
                break;
        }
        return evaluator;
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
        sSessionPackageMap.put(session, callingPackage);
        return session;
    }

    private void checkPermissions(long sessionId) {
        enforcePermissions(mContext, "android.car.permission.USE_DASHCAM_TRIGGER");
        int callingUid = Binder.getCallingUid();
        String callingPackage = mContext.getPackageManager().getNameForUid(callingUid);
        if (!sSessionPackageMap.containsKey(sessionId) || !sSessionPackageMap.get(sessionId).equals(
                callingPackage)) {
            throw new SecurityException("Invalid SessionId");
        }
    }
}
