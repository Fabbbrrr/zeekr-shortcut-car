/*
 * Zeekr Shortcut - https://github.com/dts88/zeekr-shortcut-car
 * Copyright (C) 2026 dts88
 * Portions Copyright (C) 2026 Fab (Fabbbrrr) - https://github.com/Fabbbrrr
 * SPDX-License-Identifier: GPL-3.0-only
 * Additional terms under GPL-3.0 section 7 apply to dts88's code; see NOTICE.md.
 */

package com.kooo.evcam.companion;

import com.kooo.evcam.companion.readings.CarSensors;
import com.kooo.evcam.telemetry.CarAccess;
import com.kooo.evcam.telemetry.Signal;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Ticket 4 of {@code docs/port/PORT-PLAN.md}: the charging read path — <b>new ids on a getter that already runs</b>.
 *
 * <p>This is not a new read path. {@code getCustomizeFunctionValue(int,int)} is already resolved to field
 * {@code getCustomizeZoned} at {@code telemetry/EcarxSource.java:483}, wired into {@code Access} at
 * {@code :517-519} and invoked as {@code getFloatZoned.invoke(function, id, zone)} inside
 * {@code CarAccess.readFloat(int,int)} at {@code telemetry/EcarxSource.java:1499-1509}, whose only callers today
 * are climate ({@code alarm/climate/ClimateSource.java:567}, {@code ClimateProbe.java:420},
 * {@code ClimateSnapshot.java:290}). All this does is point that getter at nine more ids in the global zone
 * {@code 0x80000000}. The risk that replaces the plumbing risk is unchanged and is recorded here rather than
 * solved: a getter climate already exercises can still answer 255 on the ids we want, for a reason nobody has
 * seen.</p>
 *
 * <p><b>Every value carries a grade.</b> The nine ids and their measured values come from the Zker Hub Link
 * findings corpus, measured on one Singapore-market 7X by a read-only probe ({@code PORT-PLAN.md} §7). None of
 * them has been reproduced on this project's car. A value measured on the other project's car is
 * {@link Grade#SINGLE_SOURCE} here, not confirmed. An id whose value was never recorded, or whose meaning is an
 * inference, is {@link Grade#UNKNOWN}. {@code unknown} is a legal grade; what is banned is an ungraded fact.</p>
 *
 * <p><b>No reading is ever a number when there is none.</b> A refused read, a placeholder (255, 254, 253, -1,
 * -65535, NaN, or the 1.4E-45 the car writes when it has nothing) and a door this app does not have all come back
 * as a named {@link Unavailable}. The placeholder rule is not written here a second time: it is the project's own,
 * {@code Signal.floatOrNull} and {@code Signal.intOrNull} ({@code telemetry/Signal.java:435} and {@code :427},
 * documented at {@code Signal.java:27-28}), reached by name because both are package-private in
 * {@code com.kooo.evcam.telemetry} and {@code PORT-DECISIONS.md} D2 keeps the ported code in its own package.
 * {@code isMinifyEnabled = false} ({@code app/build.gradle.kts:61}), so nothing renames them, and
 * {@link #sentinelRuleResolved()} says whether the reach worked; a test pins it. If the reach ever fails every
 * value reads {@link Unavailable#NO_SENTINEL_RULE} rather than 0.</p>
 *
 * <p><b>Three traps, encoded in {@link Trap}.</b> {@code 0x24100100} reads 1 while parked and the car marks it
 * {@code notactive}: it is not a charging flag (findings CH-06). {@code 0x00100A00} answers 255 or 1.4E-45: no
 * value at all (CH-23). The battery percentage is unsettled — {@code 0x24120400} and {@code 0x20240C00} disagree on
 * the same day — so nothing here prints one ({@code PORT-DECISIONS.md} D6, findings CH-21 and CH-22). Note that
 * this project already publishes a battery figure elsewhere, {@code 0x00404000} at
 * {@code telemetry/Signal.java:131} graded {@code Trust.CONFIRMED}; it is deliberately not read here, because
 * D6 withholds a percentage the charging tracker cannot prove, and because the two datasets disagree about which
 * id means what ({@code KNOWLEDGE-DIFF.md} §4.1).</p>
 *
 * <p>Pure Java: no Android type appears in this file, so the tests run it on the JVM with a fake car. The two
 * doors are adapters over what already exists — {@link #over(CarAccess)}, the app's own accessor, and
 * {@link #overCarSensors()}, the readings door the ported charging code already uses. Two of the five accessors
 * have no door on {@link CarAccess} at all: a sensor <i>event</i> and a {@code setting_zeekr} car property. Those
 * come back {@link Unavailable#NO_DOOR} through it, never 0.</p>
 */
public final class ChargingReads {

    /**
     * The zone the charging floats live in, and the area the trip computer is read in. The plain function read
     * returns 255 even while charging; the global zone does not ({@code PORT-PLAN.md} §4). Written as
     * {@code Integer.MIN_VALUE} because an eight-digit hex literal reads as a colour to the source project's check
     * ({@code ChargeReader.java:7-8}, {@code CarFeed.java:18-19}).
     */
    public static final int ZONE_GLOBAL = Integer.MIN_VALUE;

    private static int id(int high, int low) {
        return high << 24 | low;
    }

    /**
     * How a value reaches the app, and which ECARX method it comes from. {@code onCarAccess} says whether
     * {@link CarAccess} has a door for it today: it has three of the five.
     */
    public enum Accessor {
        /** {@code getCustomizeFunctionValue(int,int)} in a zone. Already exercised by climate. */
        CUSTOMIZE_FLOAT("getCustomizeFunctionValue(int, int)", "CarAccess.readFloat(int, int)", true,
                "telemetry/EcarxSource.java:1499-1509; resolved at :483, wired at :517-519"),
        /** {@code getFunctionValue(int)}. The plain read; it answers 255 on the charging floats. */
        FUNCTION("getFunctionValue(int)", "CarAccess.read(int)", true, "telemetry/EcarxSource.java:1479-1481"),
        /** {@code getSensorEvent(int)}: a discrete sensor, pushed as an event. CarAccess exposes no sensor event. */
        SENSOR_EVENT("getSensorEvent(int)", "none", false, "no door on CarAccess; readings/CarSensors.java:262 reaches it"),
        /** {@code getSensorLatestValue(int)}: a continuous sensor, read on demand. */
        SENSOR_VALUE("getSensorLatestValue(int)", "CarAccess.sensor(int)", true, "telemetry/EcarxSource.java:1536-1547"),
        /** A property on the Zeekr settings service, {@code setting_zeekr}. CarAccess exposes no property manager. */
        SETTING_PROPERTY("CarPropertyManager on setting_zeekr", "none", false,
                "no door on CarAccess; readings/CarSensors.java:287 readTrip reaches it");

        /** The ECARX method that answers it. */
        public final String ecarx;
        /** The method on {@link CarAccess} that reaches it, or {@code "none"}. */
        public final String appAccessor;
        /** False when {@link CarAccess} has no door for this accessor at all. */
        public final boolean onCarAccess;
        /** Where that was read off. */
        public final String where;

        Accessor(String ecarx, String appAccessor, boolean onCarAccess, String where) {
            this.ecarx = ecarx;
            this.appAccessor = appAccessor;
            this.onCarAccess = onCarAccess;
            this.where = where;
        }
    }

    /**
     * How far a reading is trusted <b>on this project's car</b>.
     *
     * <p>{@link #SINGLE_SOURCE}: measured once, on the other project's car, and carried here as a single-source
     * fact. {@link #UNKNOWN}: not even that — the id is named with no value recorded anywhere, or its meaning is
     * an inference from its name.</p>
     */
    public enum Grade {
        SINGLE_SOURCE,
        UNKNOWN
    }

    /**
     * Why a reading has no number. Named, never a number: a missing reading is not zero watts.
     *
     * <p>{@link #PLACEHOLDER}: the car answered and the answer was a placeholder — 255, 254, 253, -1, -65535,
     * NaN, or a non-zero value below 1e-6 such as 1.4E-45. {@link #CAR_REFUSED}: the read came back null — no
     * method on this head unit, not connected, or an error. {@link #NO_DOOR}: this app has no door for that kind
     * of read at all, which is a fact about the app, not about the car. {@link #NOT_A_CHARGING_FLAG}: the id is
     * known to lie. {@link #NEVER_RECORDED}: nothing here proves what the id means. {@link #PERCENTAGE_WITHHELD}:
     * withheld on purpose, by D6. {@link #NO_SENTINEL_RULE}: the project's placeholder rule could not be reached,
     * so no value can be trusted; every reading comes back this way rather than as 0.</p>
     */
    public enum Unavailable {
        PLACEHOLDER,
        CAR_REFUSED,
        NO_DOOR,
        NOT_A_CHARGING_FLAG,
        NEVER_RECORDED,
        PERCENTAGE_WITHHELD,
        NO_SENTINEL_RULE
    }

    /**
     * The nine ids, in one table: what each one is, how it is read, what unit it arrives in, how far it is
     * trusted, and where the claim comes from. Adding a charging reading means adding a row here.
     *
     * <p>{@code zone} is the second argument of the zoned getter and the area of a car property; it is 0 where the
     * accessor does not take one.</p>
     */
    public enum Reading {
        /** 246.0 V measured on AC ({@code 0x24140100}). The plain function read of this id answers 255. */
        VOLTS(0x24, 0x140100, "Charging voltage", "V", Accessor.CUSTOMIZE_FLOAT, ZONE_GLOBAL, Grade.SINGLE_SOURCE,
                "findings CH-10, measured 246.0 V on AC; not reproduced on this car"),
        /** 29.2 A measured on a 32 A wallbox ({@code 0x24140200}). */
        AMPS(0x24, 0x140200, "Charging current", "A", Accessor.CUSTOMIZE_FLOAT, ZONE_GLOBAL, Grade.SINGLE_SOURCE,
                "findings CH-11, measured 29.2 A on a 32 A wallbox; not reproduced on this car"),
        /** 7.1 kW measured on AC ({@code 0x2420C000}). */
        KW(0x24, 0x20C000, "Charging power", "kW", Accessor.CUSTOMIZE_FLOAT, ZONE_GLOBAL, Grade.SINGLE_SOURCE,
                "findings CH-12, measured 7.1 kW on AC; not reproduced on this car"),
        /** The plug: {@code 0x2413020A} disconnected, {@code 0x24130209} connected. The mapping is {@link ChargeReader#plugOf}. */
        PLUG_STATE(0x24, 0x130200, "Plug state", "code", Accessor.FUNCTION, 0, Grade.SINGLE_SOURCE,
                "findings CH-01, measured 0x2413020A and 0x24130209; not reproduced on this car"),
        /** The battery state as a discrete sensor event: {@code 0x201502} is charging. The mapping is {@link ChargeReader#batteryOf}. */
        BATTERY_STATE(0x00, 0x201500, "Battery state", "code", Accessor.SENSOR_EVENT, 0, Grade.SINGLE_SOURCE,
                "findings CH-04, measured 0x201502 while charging; not reproduced on this car"),
        /** The charge and discharge status. <b>No value was ever recorded for it</b>, and 2 = active is an
         * inference from the name ({@code ChargeReader.java:145-152}). */
        CHARGE_STATUS(0x24, 0x205000, "Charge and discharge status", "code", Accessor.FUNCTION, 0, Grade.UNKNOWN,
                "findings CH-05 records the id with no value; 2 = active is an inference, unverified"),
        /** Trip 2 distance on the Zeekr settings service: a whole number in 0.1 km, 519 for the screen's 51.9 km.
         * The findings corpus has no row for it; the dated measurement is the ported readings note. */
        TRIP_DISTANCE(0x00, 0x7040, "Trip 2 distance", "0.1 km", Accessor.SETTING_PROPERTY, ZONE_GLOBAL, Grade.SINGLE_SOURCE,
                "readings/CarSensors.java:63, measured 519 = 51.9 km on 17 Dec 2026; no findings row (KNOWLEDGE-DIFF.md §2)"),
        /** The second trip-computer id. <b>Nothing is recorded for it here at all</b>: not its value, not its
         * unit, not whether it is a float. The area is an assumption taken from {@code 0x7040}'s. */
        TRIP_SECOND(0x00, 0x7009, "Trip computer, second id", "unknown", Accessor.SETTING_PROPERTY, ZONE_GLOBAL, Grade.UNKNOWN,
                "named in KNOWLEDGE-DIFF.md §2 with no findings row; absent from every file in this tree"),
        /** The second vehicle speed. <b>No value was recorded</b> ({@code DM-05}), and its unit is not known:
         * the id sits in the {@code 0x20} function family, so it is read as a function, not as a sensor. */
        SECOND_SPEED(0x20, 0x220600, "Second vehicle speed", "unknown", Accessor.FUNCTION, 0, Grade.UNKNOWN,
                "findings DM-05 names the id with no value recorded; readings/CarSensors.java:253 refuses it, off its allowlist");

        /** The id as the car knows it. */
        public final int id;
        /** What the reading is. */
        public final String label;
        /** The unit the value arrives in, or {@code "unknown"} when nothing here records it. */
        public final String unit;
        /** How it is read. */
        public final Accessor accessor;
        /** The zone of a zoned getter, or the area of a car property; 0 where the accessor takes neither. */
        public final int zone;
        /** How far it is trusted on this project's car. */
        public final Grade grade;
        /** Where the claim comes from, with the grade that goes with it. */
        public final String evidence;

        Reading(int high, int low, String label, String unit, Accessor accessor, int zone, Grade grade, String evidence) {
            this.id = id(high, low);
            this.label = label;
            this.unit = unit;
            this.accessor = accessor;
            this.zone = zone;
            this.grade = grade;
            this.evidence = evidence;
        }

        /** The nine, in table order. */
        public static Reading[] all() {
            return values();
        }
    }

    /**
     * The ids that look like a charging reading and are not. Each carries the named reason it produces no number,
     * and {@link #refuses(int)} keeps the read path off them.
     */
    public enum Trap {
        /** {@code 0x24100100} reads 1 while parked and the car marks it {@code notactive}. It is not a charging
         * flag; the car's own availability says so ({@code CarAccess.status(int,int)}). */
        CHARGING_FLAG(0x24, 0x100100, Accessor.FUNCTION, Unavailable.NOT_A_CHARGING_FLAG,
                "findings CH-06: reads 1 while parked, car marks it notactive"),
        /** {@code 0x00100A00}, SENSOR_TYPE_EV_BATTERY_LEVEL: 255 or 1.4E-45. No value at all. */
        EV_BATTERY_LEVEL(0x00, 0x100A00, Accessor.SENSOR_VALUE, Unavailable.PLACEHOLDER,
                "findings CH-23: answers 255 or 1.4E-45, never a percentage"),
        /** {@code 0x24120400}: a live percentage at 0.1 % resolution in one capture, a discharge limit on others.
         * It is also what the ported tracker calls LIVE_SOC ({@code ChargeReader.java:37}). Note the conflict this
         * leaves open: D6 says the tracker prints no battery percentage, and it does not print one, but the
         * already-ported code stores this id and draws a time-to-limit from it
         * ({@code ChargeLog.java:319,327}, {@code ChargeFace.java:145-183}). Withheld here; the conflict is kept,
         * not resolved. */
        PERCENT_LIVE_SOC(0x24, 0x120400, Accessor.CUSTOMIZE_FLOAT, Unavailable.PERCENTAGE_WITHHELD,
                "findings CH-21: 0.1 % resolution in one capture, a discharge limit on others"),
        /** {@code 0x20240C00}: the only whole-percent reading, and its identity is an inference. It disagrees with
         * {@code 0x24120400} on the same day. It is what the ported tracker calls SOC_RAW ({@code ChargeReader.java:30}). */
        PERCENT_SOC_RAW(0x20, 0x240C00, Accessor.FUNCTION, Unavailable.PERCENTAGE_WITHHELD,
                "findings CH-22: whole percent, identity inferred; disagrees with 0x24120400 the same day");

        /** The id as the car knows it. */
        public final int id;
        /** How it would be read if it were trusted. */
        public final Accessor accessor;
        /** The named reason this id produces no number. */
        public final Unavailable verdict;
        /** Where the claim comes from. */
        public final String evidence;

        Trap(int high, int low, Accessor accessor, Unavailable verdict, String evidence) {
            this.id = id(high, low);
            this.accessor = accessor;
            this.verdict = verdict;
            this.evidence = evidence;
        }
    }

    /** One reading of one id: the value, or the named reason there is none, always with its grade. */
    public static final class Value {
        /** The id this reading is of, or null for a trap. */
        public final Reading reading;
        /** The float reading, or null. Never 0 when the car gave nothing. */
        public final Float number;
        /** The code reading, or null. Never 0 when the car gave nothing. */
        public final Integer code;
        /** Why there is no value, or null when {@link #number} or {@link #code} is one. */
        public final Unavailable why;
        /** How far this reading is trusted. */
        public final Grade grade;

        private Value(Reading reading, Float number, Integer code, Unavailable why, Grade grade) {
            this.reading = reading;
            this.number = number;
            this.code = code;
            this.why = why;
            this.grade = grade;
        }

        /** True only when the car gave a value for this id. */
        public boolean hasValue() {
            return why == null;
        }

        /** The float reading as a {@code Double}, or null. */
        public Double asDouble() {
            return number == null ? null : Double.valueOf(number.floatValue());
        }
    }

    /**
     * One poll of the nine. There is no battery percentage in here and there never will be while D6 stands: the
     * two candidates disagree on the same day, so the tracker prints none of them.
     */
    public static final class Snapshot {
        public final Value volts;
        public final Value amps;
        public final Value kw;
        public final Value plug;
        public final Value battery;
        public final Value chargeStatus;
        public final Value tripDistance;
        public final Value tripSecond;
        public final Value secondSpeed;

        Snapshot(Value volts, Value amps, Value kw, Value plug, Value battery, Value chargeStatus, Value tripDistance,
                Value tripSecond, Value secondSpeed) {
            this.volts = volts;
            this.amps = amps;
            this.kw = kw;
            this.plug = plug;
            this.battery = battery;
            this.chargeStatus = chargeStatus;
            this.tripDistance = tripDistance;
            this.tripSecond = tripSecond;
            this.secondSpeed = secondSpeed;
        }

        /** Nine readings in table order. */
        public Value[] values() {
            return new Value[] {volts, amps, kw, plug, battery, chargeStatus, tripDistance, tripSecond, secondSpeed};
        }

        /** Every number in this snapshot, in table order, skipping the ones with no value. A missing reading is
         * skipped, never reported as 0. */
        public List<Double> numbers() {
            List<Double> out = new ArrayList<>();
            for (Value v : values()) {
                Double d = v.asDouble();
                if (d != null) {
                    out.add(d);
                }
                if (v.code != null) {
                    out.add(Double.valueOf(v.code.intValue()));
                }
            }
            return out;
        }

        /** Connected, disconnected or unknown, from {@link ChargeReader#plugOf} — the ported tracker's own mapping. */
        public ChargeRules.Plug plugState() {
            return ChargeReader.plugOf(text(plug));
        }

        /** Charging, some other state, or unknown, from {@link ChargeReader#batteryOf}. */
        public ChargeRules.Battery batteryState() {
            return ChargeReader.batteryOf(text(battery));
        }

        /** Active, idle or unknown, from {@link ChargeReader#statusOf}. */
        public ChargeRules.Status chargeStatusState() {
            return ChargeReader.statusOf(text(chargeStatus));
        }

        private static String text(Value v) {
            if (v == null) {
                return null;
            }
            if (v.code != null) {
                return v.code.toString();
            }
            return v.number == null ? null : v.number.toString();
        }
    }

    /**
     * Where the numbers come from. No Android type: the tests run it on the JVM with a fake car. A method that
     * returns null means the read answered nothing.
     */
    public interface Car {
        /** False when this car object has no door for that kind of read at all, which is a fact about the app. */
        boolean hasDoor(Accessor accessor);

        /** {@code getCustomizeFunctionValue(id, zone)}. */
        Float floatZoned(int id, int zone);

        /** {@code getFunctionValue(id)}. */
        Integer function(int id);

        /** {@code getSensorEvent(type)}. */
        Integer sensorEvent(int type);

        /** {@code getSensorLatestValue(type)}. */
        Float sensorValue(int type);

        /** A property on the Zeekr settings service, in {@code area}. */
        Float propertyFloat(int id, int area);
    }

    // ================================================================= the project's placeholder rule, reused

    private static final Method FLOAT_OR_NULL;
    private static final Method INT_OR_NULL;

    static {
        Method f = null;
        Method i = null;
        try {
            f = Signal.class.getDeclaredMethod("floatOrNull", float.class);
            f.setAccessible(true);
        } catch (Throwable ignored) {
            f = null;
        }
        try {
            i = Signal.class.getDeclaredMethod("intOrNull", int.class);
            i.setAccessible(true);
        } catch (Throwable ignored) {
            i = null;
        }
        FLOAT_OR_NULL = f;
        INT_OR_NULL = i;
    }

    /** True when {@code Signal.floatOrNull} and {@code Signal.intOrNull} were both reached. A test pins it. */
    public static boolean sentinelRuleResolved() {
        return FLOAT_OR_NULL != null && INT_OR_NULL != null;
    }

    private static Float noPlaceholder(float v) {
        if (FLOAT_OR_NULL == null) {
            return null;
        }
        try {
            return (Float) FLOAT_OR_NULL.invoke(null, Float.valueOf(v));
        } catch (Throwable t) {
            return null;
        }
    }

    private static Integer noPlaceholder(int v) {
        if (INT_OR_NULL == null) {
            return null;
        }
        try {
            return (Integer) INT_OR_NULL.invoke(null, Integer.valueOf(v));
        } catch (Throwable t) {
            return null;
        }
    }

    // ================================================================= the doors

    /**
     * The app's own accessor. {@link CarAccess#readFloat(int, int)} already applies the project's float placeholder
     * rule ({@code EcarxSource.java:1505}), so a 255 arrives as null here; the rule is applied again in
     * {@link #value(Car, Reading)} because this class cannot promise what a future accessor will do.
     *
     * <p>Two accessors have no door on {@link CarAccess}: a sensor <i>event</i> and a {@code setting_zeekr} car
     * property. {@link #hasDoor} says so, and the read comes back {@link Unavailable#NO_DOOR}.</p>
     */
    public static Car over(final CarAccess access) {
        return new Car() {
            @Override
            public boolean hasDoor(Accessor accessor) {
                return accessor.onCarAccess;
            }

            @Override
            public Float floatZoned(int id, int zone) {
                return access.readFloat(id, zone);
            }

            @Override
            public Integer function(int id) {
                return access.read(id);
            }

            @Override
            public Integer sensorEvent(int type) {
                return null;
            }

            @Override
            public Float sensorValue(int type) {
                return access.sensor(type);
            }

            @Override
            public Float propertyFloat(int id, int area) {
                return null;
            }
        };
    }

    /**
     * The readings door the ported charging code already uses, {@link CarSensors#read(int)} and
     * {@link CarSensors#readFloat(int)}. Its text answers are parsed here, and an id off its allowlist — which
     * includes {@code 0x20220600} and {@code 0x7009} — is caught and read as no value rather than as a crash.
     */
    public static Car overCarSensors() {
        return new Car() {
            @Override
            public boolean hasDoor(Accessor accessor) {
                return true;
            }

            @Override
            public Float floatZoned(int id, int zone) {
                return asFloat(askFloat(id));
            }

            @Override
            public Integer function(int id) {
                return asCode(askInt(id));
            }

            @Override
            public Integer sensorEvent(int type) {
                return asCode(askInt(type));
            }

            @Override
            public Float sensorValue(int type) {
                return asFloat(askInt(type));
            }

            @Override
            public Float propertyFloat(int id, int area) {
                return asFloat(askInt(id));
            }
        };
    }

    /** One text read of the readings door. An id off its allowlist throws {@code ReflectGate.Refusal}; that is no value. */
    private static String askInt(int id) {
        try {
            return CarSensors.read(id);
        } catch (Throwable t) {
            return null;
        }
    }

    /** One float read of the readings door, likewise. */
    private static String askFloat(int id) {
        try {
            return CarSensors.readFloat(id);
        } catch (Throwable t) {
            return null;
        }
    }

    /** A text answer to a number, or null: the failure texts ({@code !error}, {@code !gate}, {@code !absent}) are no value. */
    private static Float asFloat(String value) {
        Double d = parse(value);
        return d == null ? null : noPlaceholder(d.floatValue());
    }

    /** A text answer to a code, or null. The car's code text may be decimal or {@code 0x} form; both are accepted. */
    private static Integer asCode(String value) {
        if (value == null) {
            return null;
        }
        String t = value.trim();
        if (t.isEmpty()) {
            return null;
        }
        try {
            return noPlaceholder(Long.decode(t).intValue());
        } catch (RuntimeException e) {
            Double d = parse(t);
            return d == null ? null : noPlaceholder(d.intValue());
        }
    }

    private static Double parse(String value) {
        if (value == null) {
            return null;
        }
        try {
            double v = Double.parseDouble(value.trim());
            return Double.isNaN(v) || Double.isInfinite(v) ? null : Double.valueOf(v);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ================================================================= reading

    /** True when {@link #refuses} keeps this id off the read path: it is one of the {@link Trap} ids. */
    public static boolean refuses(int id) {
        for (Trap t : Trap.values()) {
            if (t.id == id) {
                return true;
            }
        }
        return false;
    }

    /** The named reason a {@link Trap} id produces no number. */
    public static Unavailable trap(Trap t) {
        return t.verdict;
    }

    /** One id, read once. Never throws: every failure is a named {@link Unavailable}. */
    public static Value value(Car car, Reading r) {
        if (!sentinelRuleResolved()) {
            return none(r, Unavailable.NO_SENTINEL_RULE);
        }
        if (!car.hasDoor(r.accessor)) {
            return none(r, Unavailable.NO_DOOR);
        }
        switch (r.accessor) {
            case CUSTOMIZE_FLOAT: {
                Float raw = car.floatZoned(r.id, r.zone);
                if (raw == null) {
                    return none(r, Unavailable.CAR_REFUSED);
                }
                Float v = noPlaceholder(raw.floatValue());
                return v == null ? none(r, Unavailable.PLACEHOLDER) : new Value(r, v, null, null, r.grade);
            }
            case SENSOR_VALUE: {
                Float raw = car.sensorValue(r.id);
                if (raw == null) {
                    return none(r, Unavailable.CAR_REFUSED);
                }
                Float v = noPlaceholder(raw.floatValue());
                return v == null ? none(r, Unavailable.PLACEHOLDER) : new Value(r, v, null, null, r.grade);
            }
            case FUNCTION: {
                Integer raw = car.function(r.id);
                if (raw == null) {
                    return none(r, Unavailable.CAR_REFUSED);
                }
                Integer v = noPlaceholder(raw.intValue());
                return v == null ? none(r, Unavailable.PLACEHOLDER) : new Value(r, null, v, null, r.grade);
            }
            case SENSOR_EVENT: {
                Integer raw = car.sensorEvent(r.id);
                if (raw == null) {
                    return none(r, Unavailable.CAR_REFUSED);
                }
                Integer v = noPlaceholder(raw.intValue());
                return v == null ? none(r, Unavailable.PLACEHOLDER) : new Value(r, null, v, null, r.grade);
            }
            case SETTING_PROPERTY:
            default: {
                Float raw = car.propertyFloat(r.id, r.zone);
                if (raw == null) {
                    return none(r, Unavailable.CAR_REFUSED);
                }
                Float v = noPlaceholder(raw.floatValue());
                return v == null ? none(r, Unavailable.PLACEHOLDER) : new Value(r, v, null, null, r.grade);
            }
        }
    }

    /** The nine, read once each. */
    public static Snapshot read(Car car) {
        Value[] v = new Value[Reading.all().length];
        Reading[] all = Reading.all();
        for (int i = 0; i < all.length; i++) {
            v[i] = value(car, all[i]);
        }
        return new Snapshot(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8]);
    }

    private static Value none(Reading r, Unavailable why) {
        return new Value(r, null, null, why, r.grade);
    }

    private ChargingReads() {
    }
}
