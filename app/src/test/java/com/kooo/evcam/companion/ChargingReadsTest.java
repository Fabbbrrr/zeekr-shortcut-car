/*
 * Zeekr Shortcut - https://github.com/dts88/zeekr-shortcut-car
 * Copyright (C) 2026 dts88
 * Portions Copyright (C) 2026 Fab (Fabbbrrr) - https://github.com/Fabbbrrr
 * SPDX-License-Identifier: GPL-3.0-only
 * Additional terms under GPL-3.0 section 7 apply to dts88's code; see NOTICE.md.
 */

package com.kooo.evcam.companion;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.kooo.evcam.telemetry.CarAccess;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Ticket 4 of {@code docs/port/PORT-PLAN.md}: the nine charging ids, the three traps, and the rule that a
 * reading with no value is never a number.
 *
 * <p>No Android and no mock: the car is a {@link FakeCar} in this file. What is pinned here is the part that
 * fails silently on the car — an id read through the wrong getter, a placeholder reported as 0, a battery
 * percentage printed while D6 withholds it, and a new id added to the table with no unit or no grade.</p>
 *
 * <p>Every value these tests assert is single-source: measured on the other project's car by the Zker Hub Link
 * probe and never reproduced here. The tests prove the decode and the table, not the car.</p>
 */
public class ChargingReadsTest {

    // ---- the nine ids, as the car knows them
    private static final int VOLTS = 0x24140100;
    private static final int AMPS = 0x24140200;
    private static final int KW = 0x2420C000;
    private static final int PLUG_STATE = 0x24130200;
    private static final int BATTERY_STATE = 0x00201500;
    private static final int CHARGE_STATUS = 0x24205000;
    private static final int TRIP_DISTANCE = 0x7040;
    private static final int TRIP_SECOND = 0x7009;
    private static final int SECOND_SPEED = 0x20220600;

    // ---- the traps
    private static final int CHARGING_FLAG = 0x24100100;
    private static final int EV_BATTERY_LEVEL = 0x00100A00;
    private static final int PERCENT_LIVE = 0x24120400;
    private static final int PERCENT_RAW = 0x20240C00;
    private static final int PROJECT_BATTERY = 0x00404000;

    private static final float NO_DATA_FLOAT = 1.4E-45f;
    private static final int SENTINEL = 255;

    // ================================================================= a fake car, no Android

    /** A car that answers whatever this test puts in it, and records which zone or area each read used. */
    private static final class FakeCar implements ChargingReads.Car {
        final Map<Integer, Object> answers = new HashMap<>();
        final Map<Integer, Integer> zones = new HashMap<>();
        boolean allDoors = true;
        int reads;

        FakeCar say(int id, Object value) {
            answers.put(id, value);
            return this;
        }

        /** The car the ticket describes: the nine ids answering the values that were measured on the other car. */
        static FakeCar measured() {
            FakeCar car = new FakeCar();
            car.say(VOLTS, Float.valueOf(246.0f));
            car.say(AMPS, Float.valueOf(29.2f));
            car.say(KW, Float.valueOf(7.1f));
            car.say(PLUG_STATE, Integer.valueOf(0x24130209));
            car.say(BATTERY_STATE, Integer.valueOf(0x201502));
            car.say(CHARGE_STATUS, Integer.valueOf(2));
            car.say(TRIP_DISTANCE, Float.valueOf(519.0f));
            car.say(TRIP_SECOND, Float.valueOf(12.5f));
            car.say(SECOND_SPEED, Integer.valueOf(3));
            return car;
        }

        @Override
        public boolean hasDoor(ChargingReads.Accessor accessor) {
            return allDoors;
        }

        @Override
        public Float floatZoned(int id, int zone) {
            reads++;
            zones.put(id, zone);
            return asFloat(answers.get(id));
        }

        @Override
        public Integer function(int id) {
            reads++;
            zones.put(id, 0);
            return asInt(answers.get(id));
        }

        @Override
        public Integer sensorEvent(int type) {
            reads++;
            zones.put(type, 0);
            return asInt(answers.get(type));
        }

        @Override
        public Float sensorValue(int type) {
            reads++;
            zones.put(type, 0);
            return asFloat(answers.get(type));
        }

        @Override
        public Float propertyFloat(int id, int area) {
            reads++;
            zones.put(id, area);
            return asFloat(answers.get(id));
        }

        private static Float asFloat(Object o) {
            return o instanceof Number ? Float.valueOf(((Number) o).floatValue()) : null;
        }

        private static Integer asInt(Object o) {
            return o instanceof Number ? Integer.valueOf(((Number) o).intValue()) : null;
        }
    }

    /** The app's own accessor, faked: {@code CarAccess} has no sensor-event door and no car-property door. */
    private static final class FakeAccess implements CarAccess {
        final Map<Integer, Object> answers = new HashMap<>();
        final List<Integer> floatZones = new ArrayList<>();

        @Override
        public Integer read(int id) {
            return asInt(answers.get(id));
        }

        @Override
        public Integer read(int id, int zone) {
            return asInt(answers.get(id));
        }

        @Override
        public boolean write(int id, int value) {
            return false;
        }

        @Override
        public boolean write(int id, int zone, int value) {
            return false;
        }

        @Override
        public Float readFloat(int id, int zone) {
            floatZones.add(zone);
            return asFloat(answers.get(id));
        }

        @Override
        public boolean writeFloat(int id, int zone, float value) {
            return false;
        }

        @Override
        public Integer config(int n) {
            return null;
        }

        @Override
        public String status(int id, int zone) {
            return null;
        }

        @Override
        public Float sensor(int type) {
            return asFloat(answers.get(type));
        }

        private static Float asFloat(Object o) {
            return o instanceof Number ? Float.valueOf(((Number) o).floatValue()) : null;
        }

        private static Integer asInt(Object o) {
            return o instanceof Number ? Integer.valueOf(((Number) o).intValue()) : null;
        }
    }

    private static ChargingReads.Value value(FakeCar car, ChargingReads.Reading r) {
        return ChargingReads.value(car, r);
    }

    // ================================================================= the table

    @Test
    public void theTableHoldsTheNineIdsAndNothingElse() {
        ChargingReads.Reading[] all = ChargingReads.Reading.all();
        assertEquals("the table is nine ids", 9, all.length);
        Set<Integer> ids = new HashSet<>();
        for (ChargingReads.Reading r : all) {
            ids.add(r.id);
        }
        assertEquals(new HashSet<>(Arrays.asList(VOLTS, AMPS, KW, PLUG_STATE, BATTERY_STATE, CHARGE_STATUS, TRIP_DISTANCE,
                TRIP_SECOND, SECOND_SPEED)), ids);
    }

    /** The snapshot is built by position, so the table order is load-bearing and is pinned here. */
    @Test
    public void theTableOrderIsTheSnapshotOrder() {
        ChargingReads.Reading[] all = ChargingReads.Reading.all();
        assertEquals(ChargingReads.Reading.VOLTS, all[0]);
        assertEquals(ChargingReads.Reading.AMPS, all[1]);
        assertEquals(ChargingReads.Reading.KW, all[2]);
        assertEquals(ChargingReads.Reading.PLUG_STATE, all[3]);
        assertEquals(ChargingReads.Reading.BATTERY_STATE, all[4]);
        assertEquals(ChargingReads.Reading.CHARGE_STATUS, all[5]);
        assertEquals(ChargingReads.Reading.TRIP_DISTANCE, all[6]);
        assertEquals(ChargingReads.Reading.TRIP_SECOND, all[7]);
        assertEquals(ChargingReads.Reading.SECOND_SPEED, all[8]);
        ChargingReads.Snapshot s = ChargingReads.read(FakeCar.measured());
        for (int i = 0; i < 9; i++) {
            assertEquals(all[i], s.values()[i].reading);
        }
    }

    /** A row with no unit, no getter or no grade is an ungraded fact, which is what the plan bans. */
    @Test
    public void everyRowCarriesALabelAUnitAGetterAndAGrade() {
        for (ChargingReads.Reading r : ChargingReads.Reading.all()) {
            assertFalse(r.label + " has no label", r.label.isEmpty());
            assertFalse(r.label + " has no unit", r.unit.isEmpty());
            assertNotNull(r.label + " has no getter", r.accessor);
            assertNotNull(r.label + " has no getter name", r.accessor.ecarx);
            assertNotNull(r.label + " has no accessor site", r.accessor.where);
            assertNotNull(r.label + " has no grade", r.grade);
            assertFalse(r.label + " has no evidence", r.evidence.isEmpty());
        }
        for (ChargingReads.Trap t : ChargingReads.Trap.values()) {
            assertNotNull(t.name() + " has no verdict", t.verdict);
            assertFalse(t.name() + " has no evidence", t.evidence.isEmpty());
        }
    }

    /** Six rows were measured on the other project's car; three were not measured at all. */
    @Test
    public void exactlyThreeRowsAreGradedUnknown() {
        Set<ChargingReads.Reading> unknown = new HashSet<>();
        for (ChargingReads.Reading r : ChargingReads.Reading.all()) {
            if (r.grade == ChargingReads.Grade.UNKNOWN) {
                unknown.add(r);
            }
        }
        assertEquals(new HashSet<>(Arrays.asList(ChargingReads.Reading.CHARGE_STATUS, ChargingReads.Reading.TRIP_SECOND,
                ChargingReads.Reading.SECOND_SPEED)), unknown);
        for (ChargingReads.Reading r : ChargingReads.Reading.all()) {
            assertEquals(r.label, r.grade == ChargingReads.Grade.UNKNOWN ? ChargingReads.Grade.UNKNOWN
                    : ChargingReads.Grade.SINGLE_SOURCE, r.grade);
        }
    }

    // ================================================================= the nine readings

    /** 246.0 V on AC, findings CH-10, single-source here. */
    @Test
    public void chargingVoltageDecodes() {
        ChargingReads.Value v = value(FakeCar.measured(), ChargingReads.Reading.VOLTS);
        assertTrue(v.hasValue());
        assertNull("no reason expected", v.why);
        assertEquals("the accessor hands back a float, so 246.0 V is not an exact double", 246.0, v.asDouble().doubleValue(),
                1.0e-3);
        assertEquals("V", ChargingReads.Reading.VOLTS.unit);
        assertEquals(ChargingReads.Grade.SINGLE_SOURCE, v.grade);
    }

    /** The floats are read in the global zone 0x80000000; the plain function read answers 255 there. */
    @Test
    public void theFloatsAreReadInTheGlobalZone() {
        assertEquals(Integer.MIN_VALUE, ChargingReads.ZONE_GLOBAL);
        FakeCar car = FakeCar.measured();
        ChargingReads.read(car);
        for (int id : new int[] {VOLTS, AMPS, KW}) {
            assertEquals("id " + id + " was not read in the global zone", Integer.valueOf(0x80000000), car.zones.get(id));
        }
        assertEquals("the trip pair is read in area 0x80000000 too", Integer.valueOf(0x80000000), car.zones.get(TRIP_DISTANCE));
    }

    /** 29.2 A on a 32 A wallbox, findings CH-11. */
    @Test
    public void chargingCurrentDecodes() {
        ChargingReads.Value v = value(FakeCar.measured(), ChargingReads.Reading.AMPS);
        assertTrue(v.hasValue());
        assertEquals("the accessor hands back a float, so 29.2 A is 29.200000762939453", 29.2, v.asDouble().doubleValue(),
                1.0e-3);
        assertEquals("A", ChargingReads.Reading.AMPS.unit);
    }

    /** 7.1 kW on AC, findings CH-12. */
    @Test
    public void chargingPowerDecodes() {
        ChargingReads.Value v = value(FakeCar.measured(), ChargingReads.Reading.KW);
        assertTrue(v.hasValue());
        assertEquals("the accessor hands back a float, so 7.1 kW is 7.099999904632568", 7.1, v.asDouble().doubleValue(),
                1.0e-3);
        assertEquals("kW", ChargingReads.Reading.KW.unit);
    }

    /** 0x24130209 is connected, findings CH-01. The mapping is the ported tracker's own. */
    @Test
    public void plugStateConnectedIsConnected() {
        FakeCar car = FakeCar.measured();
        assertEquals(ChargeRules.Plug.CONNECTED, ChargingReads.read(car).plugState());
        ChargingReads.Value v = value(car, ChargingReads.Reading.PLUG_STATE);
        assertTrue(v.hasValue());
        assertEquals(Integer.valueOf(0x24130209), v.code);
    }

    /** 0x2413020A is disconnected, findings CH-01. */
    @Test
    public void plugStateDisconnectedIsDisconnected() {
        FakeCar car = new FakeCar().say(PLUG_STATE, Integer.valueOf(0x2413020A));
        assertEquals(ChargeRules.Plug.DISCONNECTED, ChargingReads.read(car).plugState());
        assertEquals(Integer.valueOf(0x2413020A), value(car, ChargingReads.Reading.PLUG_STATE).code);
    }

    /** A code nobody knows is unknown, not connected and not a number. */
    @Test
    public void anUnknownPlugCodeIsUnknown() {
        FakeCar car = new FakeCar().say(PLUG_STATE, Integer.valueOf(0x241302FF));
        assertEquals(ChargeRules.Plug.UNKNOWN, ChargingReads.read(car).plugState());
    }

    /** 0x201502 is charging, findings CH-04. The battery state arrives as a sensor event, not a function. */
    @Test
    public void batteryStateChargingDecodes() {
        FakeCar car = FakeCar.measured();
        assertEquals(ChargeRules.Battery.CHARGING, ChargingReads.read(car).batteryState());
        assertEquals(Integer.valueOf(0x201502), value(car, ChargingReads.Reading.BATTERY_STATE).code);
        assertEquals("getSensorEvent(int)", ChargingReads.Reading.BATTERY_STATE.accessor.ecarx);
    }

    /** 2 is active by inference only, and the id was never recorded with a value: it decodes and stays graded unknown. */
    @Test
    public void chargeStatusDecodesAndStaysGradedUnknown() {
        FakeCar car = FakeCar.measured();
        assertEquals(ChargeRules.Status.ACTIVE, ChargingReads.read(car).chargeStatusState());
        ChargingReads.Value v = value(car, ChargingReads.Reading.CHARGE_STATUS);
        assertTrue(v.hasValue());
        assertEquals(ChargingReads.Grade.UNKNOWN, v.grade);
        assertTrue("the evidence does not say the value was never recorded",
                ChargingReads.Reading.CHARGE_STATUS.evidence.contains("no value"));
    }

    /** Trip 2 distance: 519 for the screen's 51.9 km, a whole number in 0.1 km. */
    @Test
    public void tripDistanceDecodesInTenthsOfAKilometre() {
        FakeCar car = FakeCar.measured();
        ChargingReads.Value v = value(car, ChargingReads.Reading.TRIP_DISTANCE);
        assertTrue(v.hasValue());
        assertEquals(Double.valueOf(519.0), v.asDouble());
        assertEquals("0.1 km", ChargingReads.Reading.TRIP_DISTANCE.unit);
        assertEquals(ChargingReads.Grade.SINGLE_SOURCE, v.grade);
    }

    /** 0x7009: named with no findings row, no value, no unit. It decodes and says so. */
    @Test
    public void theSecondTripIdDecodesGradedUnknown() {
        FakeCar car = FakeCar.measured();
        ChargingReads.Value v = value(car, ChargingReads.Reading.TRIP_SECOND);
        assertTrue(v.hasValue());
        assertEquals(Double.valueOf(12.5), v.asDouble());
        assertEquals(ChargingReads.Grade.UNKNOWN, v.grade);
        assertEquals("unknown", ChargingReads.Reading.TRIP_SECOND.unit);
    }

    /** 0x20220600: the second vehicle speed, in the 0x20 function family, with no value recorded. */
    @Test
    public void theSecondVehicleSpeedDecodesGradedUnknown() {
        FakeCar car = FakeCar.measured();
        ChargingReads.Value v = value(car, ChargingReads.Reading.SECOND_SPEED);
        assertTrue(v.hasValue());
        assertEquals(Integer.valueOf(3), v.code);
        assertEquals(ChargingReads.Grade.UNKNOWN, v.grade);
        assertEquals("unknown", ChargingReads.Reading.SECOND_SPEED.unit);
        assertEquals("getFunctionValue(int)", ChargingReads.Reading.SECOND_SPEED.accessor.ecarx);
    }

    // ================================================================= the three traps

    /** 0x24100100 reads 1 while parked and the car marks it notactive. It is not a charging flag: the read path never asks. */
    @Test
    public void theChargingFlagIsNotAChargingFlag() {
        assertTrue(ChargingReads.refuses(CHARGING_FLAG));
        assertEquals(ChargingReads.Unavailable.NOT_A_CHARGING_FLAG, ChargingReads.trap(ChargingReads.Trap.CHARGING_FLAG));
        FakeCar car = FakeCar.measured();
        car.say(CHARGING_FLAG, Integer.valueOf(1));
        ChargingReads.Snapshot s = ChargingReads.read(car);
        for (ChargingReads.Value v : s.values()) {
            assertTrue("the charging flag leaked into the snapshot as " + v.reading, v.reading.id != CHARGING_FLAG);
        }
        assertFalse("the read path asked for the charging flag", car.zones.containsKey(CHARGING_FLAG));
    }

    /** 0x00100A00 answers 255 or 1.4E-45: no value at all. It is refused, and the read path never asks for it. */
    @Test
    public void theBatteryLevelIdCarriesNoValue() {
        assertTrue(ChargingReads.refuses(EV_BATTERY_LEVEL));
        assertEquals(ChargingReads.Unavailable.PLACEHOLDER, ChargingReads.trap(ChargingReads.Trap.EV_BATTERY_LEVEL));
        assertEquals("getSensorLatestValue(int)", ChargingReads.Trap.EV_BATTERY_LEVEL.accessor.ecarx);
        for (Object answer : new Object[] {Integer.valueOf(SENTINEL), Float.valueOf(NO_DATA_FLOAT)}) {
            FakeCar car = FakeCar.measured();
            car.say(EV_BATTERY_LEVEL, answer);
            ChargingReads.Snapshot s = ChargingReads.read(car);
            for (ChargingReads.Value v : s.values()) {
                assertTrue("0x00100A00 leaked in as " + v, v.reading.id != EV_BATTERY_LEVEL);
            }
            assertFalse("the read path asked for 0x00100A00", car.zones.containsKey(EV_BATTERY_LEVEL));
        }
        // the same two answers on a real float id are placeholders too, which is what the trap is made of
        FakeCar car = new FakeCar().say(VOLTS, Float.valueOf(NO_DATA_FLOAT));
        assertEquals(ChargingReads.Unavailable.PLACEHOLDER, value(car, ChargingReads.Reading.VOLTS).why);
    }

    /** The two percentage candidates disagree on the same day, so both are withheld and neither is read. */
    @Test
    public void theTwoPercentageCandidatesAreWithheld() {
        assertTrue(ChargingReads.refuses(PERCENT_LIVE));
        assertTrue(ChargingReads.refuses(PERCENT_RAW));
        assertEquals(ChargingReads.Unavailable.PERCENTAGE_WITHHELD, ChargingReads.trap(ChargingReads.Trap.PERCENT_LIVE_SOC));
        assertEquals(ChargingReads.Unavailable.PERCENTAGE_WITHHELD, ChargingReads.trap(ChargingReads.Trap.PERCENT_SOC_RAW));
        for (ChargingReads.Reading r : ChargingReads.Reading.all()) {
            assertFalse("a percentage candidate is in the table: " + r, r.id == PERCENT_LIVE || r.id == PERCENT_RAW);
        }
    }

    /**
     * No method returns a battery percentage. Two halves: no public member of the read path is named for one,
     * and a car that answers every percentage candidate produces no snapshot number equal to any of them.
     */
    @Test
    public void noMethodReturnsABatteryPercentage() {
        Pattern named = Pattern.compile("(?i)(percent|pct|soc)");
        for (Method m : ChargingReads.class.getDeclaredMethods()) {
            if (!m.isSynthetic()) {
                assertFalse("a member of the read path is named for a percentage: " + m.getName(),
                        named.matcher(m.getName()).find());
            }
        }
        for (Field f : ChargingReads.Snapshot.class.getDeclaredFields()) {
            assertFalse("a snapshot field is named for a percentage: " + f.getName(), named.matcher(f.getName()).find());
        }
        for (Method m : ChargingReads.Snapshot.class.getDeclaredMethods()) {
            if (!m.isSynthetic()) {
                assertFalse("a snapshot method is named for a percentage: " + m.getName(), named.matcher(m.getName()).find());
            }
        }
        FakeCar car = FakeCar.measured();
        car.say(PERCENT_LIVE, Float.valueOf(63.5f));
        car.say(PERCENT_RAW, Integer.valueOf(64));
        car.say(EV_BATTERY_LEVEL, Float.valueOf(65.0f));
        car.say(PROJECT_BATTERY, Float.valueOf(66.0f));
        List<Double> numbers = ChargingReads.read(car).numbers();
        for (double forbidden : new double[] {63.5, 64.0, 65.0, 66.0}) {
            assertFalse("a battery percentage reached the snapshot: " + forbidden, numbers.contains(Double.valueOf(forbidden)));
        }
        for (int id : new int[] {PERCENT_LIVE, PERCENT_RAW, EV_BATTERY_LEVEL, PROJECT_BATTERY}) {
            assertFalse("the read path asked for 0x" + Integer.toHexString(id), car.zones.containsKey(id));
        }
    }

    // ================================================================= sentinels and refusals

    /** 255 is the car saying "unknown", not zero watts. */
    @Test
    public void aFloatSentinelIsUnavailableNotZero() {
        for (float sentinel : new float[] {255.0f, -65535.0f, Float.NaN}) {
            FakeCar car = new FakeCar().say(VOLTS, Float.valueOf(sentinel));
            ChargingReads.Value v = value(car, ChargingReads.Reading.VOLTS);
            assertFalse("a placeholder was reported as a value: " + sentinel, v.hasValue());
            assertEquals(ChargingReads.Unavailable.PLACEHOLDER, v.why);
            assertNull(v.asDouble());
        }
    }

    /** The float the car writes when it has nothing: 1.4E-45 is no reading, not 0.0. */
    @Test
    public void aOnePointFourEminus45FloatIsUnavailableNotZero() {
        FakeCar car = new FakeCar().say(VOLTS, Float.valueOf(NO_DATA_FLOAT));
        ChargingReads.Value v = value(car, ChargingReads.Reading.VOLTS);
        assertFalse("1.4E-45 was reported as a value", v.hasValue());
        assertEquals(ChargingReads.Unavailable.PLACEHOLDER, v.why);
        assertFalse("a missing reading became zero", Double.valueOf(0.0).equals(v.asDouble()));
        assertEquals(ChargingReads.Grade.SINGLE_SOURCE, v.grade);
    }

    /** The project's rule keeps a real 0.0: a parked car's current is 0 A, and that is a reading. */
    @Test
    public void aRealZeroSurvivesTheSentinelRule() {
        FakeCar car = new FakeCar().say(AMPS, Float.valueOf(0.0f));
        ChargingReads.Value v = value(car, ChargingReads.Reading.AMPS);
        assertTrue(v.hasValue());
        assertEquals(Double.valueOf(0.0), v.asDouble());
    }

    /** 255 on a code id is no code, not code 0. */
    @Test
    public void anIntegerSentinelIsUnavailableNotZero() {
        for (int sentinel : new int[] {SENTINEL, 254, 253, -1, -65535}) {
            FakeCar car = new FakeCar().say(PLUG_STATE, Integer.valueOf(sentinel));
            ChargingReads.Value v = value(car, ChargingReads.Reading.PLUG_STATE);
            assertFalse("a placeholder code was reported: " + sentinel, v.hasValue());
            assertEquals(ChargingReads.Unavailable.PLACEHOLDER, v.why);
            assertNull(v.code);
            assertEquals(ChargeRules.Plug.UNKNOWN, ChargingReads.read(car).plugState());
        }
    }

    /** A car that answers nothing: every one of the nine is named unavailable, and not one of them is 0. */
    @Test
    public void aCarThatAnswersNothingIsUnavailableEverywhere() {
        ChargingReads.Snapshot s = ChargingReads.read(new FakeCar());
        for (ChargingReads.Value v : s.values()) {
            assertFalse(v.reading.label + " reported a value", v.hasValue());
            assertNotNull(v.reading.label + " has no reason", v.why);
            assertEquals(ChargingReads.Unavailable.CAR_REFUSED, v.why);
            assertTrue(v.reading.label + " reported a number", v.asDouble() == null && v.code == null);
        }
        assertEquals("an empty snapshot has no numbers at all", 0, s.numbers().size());
        for (ChargingReads.Value v : s.values()) {
            assertEquals(v.reading.label + " does not carry its table grade", v.reading.grade, v.grade);
        }
        assertEquals(ChargeRules.Plug.UNKNOWN, s.plugState());
        assertEquals(ChargeRules.Battery.UNKNOWN, s.batteryState());
        assertEquals(ChargeRules.Status.UNKNOWN, s.chargeStatusState());
    }

    /** Only the nine ids are asked for: no trap id, no percentage candidate, no neighbour. */
    @Test
    public void theNineIdsAreTheOnlyOnesAskedFor() {
        FakeCar car = FakeCar.measured();
        car.say(CHARGING_FLAG, Integer.valueOf(1));
        car.say(EV_BATTERY_LEVEL, Float.valueOf(65.0f));
        car.say(PERCENT_LIVE, Float.valueOf(63.5f));
        car.say(PERCENT_RAW, Integer.valueOf(64));
        car.say(PROJECT_BATTERY, Float.valueOf(66.0f));
        ChargingReads.read(car);
        assertEquals(9, car.reads);
        assertEquals(new HashSet<>(Arrays.asList(VOLTS, AMPS, KW, PLUG_STATE, BATTERY_STATE, CHARGE_STATUS, TRIP_DISTANCE,
                TRIP_SECOND, SECOND_SPEED)), car.zones.keySet());
    }

    /** The placeholder rule is the project's own, not a copy: a real 0 survives, every placeholder does not. */
    @Test
    public void theProjectsSentinelRuleIsReusedNotCopied() {
        assertTrue("Signal.floatOrNull or Signal.intOrNull could not be reached", ChargingReads.sentinelRuleResolved());
        FakeCar car = new FakeCar();
        car.say(VOLTS, Float.valueOf(0.0f));
        car.say(AMPS, Float.valueOf(NO_DATA_FLOAT));
        car.say(KW, Float.valueOf(-65535.0f));
        ChargingReads.Snapshot s = ChargingReads.read(car);
        assertTrue(s.volts.hasValue());
        assertFalse(s.amps.hasValue());
        assertFalse(s.kw.hasValue());
    }

    // ================================================================= the two doors

    /** CarAccess has three of the five accessors. The other two are named NO_DOOR, never 0. */
    @Test
    public void theTelemetryDoorHasNoDoorForTwoAccessors() {
        ChargingReads.Car car = ChargingReads.over(new FakeAccess());
        assertTrue(car.hasDoor(ChargingReads.Accessor.CUSTOMIZE_FLOAT));
        assertTrue(car.hasDoor(ChargingReads.Accessor.FUNCTION));
        assertTrue(car.hasDoor(ChargingReads.Accessor.SENSOR_VALUE));
        assertFalse("CarAccess exposes no sensor event", car.hasDoor(ChargingReads.Accessor.SENSOR_EVENT));
        assertFalse("CarAccess exposes no car property", car.hasDoor(ChargingReads.Accessor.SETTING_PROPERTY));

        FakeAccess access = new FakeAccess();
        access.answers.put(VOLTS, Float.valueOf(246.0f));
        access.answers.put(AMPS, Float.valueOf(29.2f));
        access.answers.put(KW, Float.valueOf(7.1f));
        access.answers.put(PLUG_STATE, Integer.valueOf(0x24130209));
        access.answers.put(CHARGE_STATUS, Integer.valueOf(2));
        access.answers.put(SECOND_SPEED, Integer.valueOf(3));
        ChargingReads.Snapshot s = ChargingReads.read(ChargingReads.over(access));
        assertEquals("the accessor hands back a float", 246.0, s.volts.asDouble().doubleValue(), 1.0e-3);
        assertEquals(ChargeRules.Plug.CONNECTED, s.plugState());
        assertEquals(Arrays.asList(0x80000000, 0x80000000, 0x80000000), access.floatZones);
        assertEquals(ChargingReads.Unavailable.NO_DOOR, s.battery.why);
        assertEquals(ChargingReads.Unavailable.NO_DOOR, s.tripDistance.why);
        assertEquals(ChargingReads.Unavailable.NO_DOOR, s.tripSecond.why);
        assertTrue(s.volts.hasValue() && s.amps.hasValue() && s.kw.hasValue());
    }

    /** The readings door refuses the ids it does not list; that is no value and not a crash. */
    @Test
    public void theReadingsDoorRefusesWhatItDoesNotListWithoutThrowing() {
        ChargingReads.Car car = ChargingReads.overCarSensors();
        assertTrue(car.hasDoor(ChargingReads.Accessor.SETTING_PROPERTY));
        for (int id : new int[] {VOLTS, AMPS, KW, PLUG_STATE, BATTERY_STATE, CHARGE_STATUS, TRIP_DISTANCE, TRIP_SECOND,
                SECOND_SPEED}) {
            ChargingReads.Value v = ChargingReads.value(car, readingOf(id));
            assertFalse("id 0x" + Integer.toHexString(id) + " reported a value", v.hasValue());
            assertNotNull("id 0x" + Integer.toHexString(id) + " has no reason", v.why);
        }
        assertNull(car.floatZoned(SECOND_SPEED, ChargingReads.ZONE_GLOBAL));
        assertNull(car.function(SECOND_SPEED));
        assertNull(car.propertyFloat(TRIP_SECOND, ChargingReads.ZONE_GLOBAL));
    }

    private static ChargingReads.Reading readingOf(int id) {
        for (ChargingReads.Reading r : ChargingReads.Reading.all()) {
            if (r.id == id) {
                return r;
            }
        }
        throw new AssertionError("no table row for 0x" + Integer.toHexString(id));
    }
}
