/*
 * Zeekr Shortcut - https://github.com/dts88/zeekr-shortcut-car
 * Copyright (C) 2026 dts88
 * SPDX-License-Identifier: GPL-3.0-only
 * Additional terms under GPL-3.0 section 7 apply to dts88's code; see NOTICE.md.
 */

package com.kooo.evcam.telemetry;

/**
 * 后视镜上那盏灯此刻亮没亮（项目所有者 2026-11-03：盲区画面、信息条转向灯那一格的边框、「车辆信号」页）：盲区指示灯（开车时旁边有车）、
 * 停车后的开门预警（同一盏灯，Lab 11-02 车上对过），左右各一份。不可变，{@link MirrorLampSource} 每变一次给一份新的。
 *
 * <p>读不到的是 null：没连上、这台车没有这个号、这一侧还没读到过。车上那盏灯是三档（{@link Level}）：0 灭、
 * 1 常亮、2 快闪；3 及以上意思不知道（开门预警 Lab 11-02 看到 1 → 3 → 0），记成 {@link Level#ON_UNKNOWN} ——
 * 亮着，闪不闪说不清，不折进上面三档，也不当成读不到。要闪不闪用 {@link #getLevel}；{@code get(Lamp)} /
 * {@code get(Signal)} 和下面四个 Boolean 字段是同一份读数的旧视图（不是 0 都算亮 —— 多显示一次画面，好过该显示时不显示）。</p>
 *
 * <p>纯 Java，见 {@code MirrorLampsTest}、{@code MirrorLampLevelTest}。</p>
 */
public final class MirrorLamps {

    /** 哪一盏。 */
    public enum Lamp {
        BLIND_SPOT_LEFT,
        BLIND_SPOT_RIGHT,
        DOOR_WARNING_LEFT,
        DOOR_WARNING_RIGHT
    }

    /**
     * 车给的那盏灯此刻是什么状态；{@link #getLevel} 返回 null 是读不到，不是灭。
     *
     * <p>车上三档：0 → {@link #OFF}、1 → {@link #STEADY}、2 → {@link #FAST_BLINKING}。3 及以上意思不知道
     * （开门预警见过 3），是 {@link #ON_UNKNOWN}：亮着，闪不闪说不清 —— 不折进上面三档，也不当成读不到。
     * 负数、255 也一样（都是 unknown，没在这条路上量过）：照旧规矩算亮，好过把亮着的当成灭。
     * 255 在另两条路上是「没读到」（{@code Signal.intOrNull} 的占位值：255 未知、254 无、253 错误；
     * {@code companion.HudBsm} 也是 255 算没读到）—— 这三个号走的是车机设置服务，不是那两条路，
     * 要不要把 255 当成读不到得车上量一次才能定。</p>
     */
    public enum Level {
        /** 0：灭。 */
        OFF,
        /** 1：常亮。 */
        STEADY,
        /** 2：快闪（旁边有车时车上那盏灯闪；司机往那一侧打灯也闪）。 */
        FAST_BLINKING,
        /** 亮着，闪不闪不知道：车给 3（开门预警 Lab 11-02 见过），或者给的是布尔值（布尔里没有闪的信息）。 */
        ON_UNKNOWN
    }

    /** 全都读不到（没连上、没人要）。 */
    public static final MirrorLamps UNKNOWN = new MirrorLamps(null, null, null, null);

    private final Level blindSpotLeftLevel;
    private final Level blindSpotRightLevel;
    private final Level doorWarningLeftLevel;
    private final Level doorWarningRightLevel;

    /** 亮 / 灭那一档的旧视图：读不到是 null，{@link Level#OFF} 以外都算亮。 */
    public final Boolean blindSpotLeft;
    public final Boolean blindSpotRight;
    public final Boolean doorWarningLeft;
    public final Boolean doorWarningRight;

    MirrorLamps(Level blindSpotLeft, Level blindSpotRight, Level doorWarningLeft, Level doorWarningRight) {
        this.blindSpotLeftLevel = blindSpotLeft;
        this.blindSpotRightLevel = blindSpotRight;
        this.doorWarningLeftLevel = doorWarningLeft;
        this.doorWarningRightLevel = doorWarningRight;
        this.blindSpotLeft = lit(blindSpotLeft);
        this.blindSpotRight = lit(blindSpotRight);
        this.doorWarningLeft = lit(doorWarningLeft);
        this.doorWarningRight = lit(doorWarningRight);
    }

    /** 车给的值：0 灭、1 常亮、2 快闪、其余的（3 及以上、负数）亮着但档位不知道；null、不是数的算读不到。 */
    static Level levelOf(Object value) {
        if (value instanceof Number) {
            int v = ((Number) value).intValue();
            if (v == 0) {
                return Level.OFF;
            }
            if (v == 1) {
                return Level.STEADY;
            }
            return v == 2 ? Level.FAST_BLINKING : Level.ON_UNKNOWN;
        }
        if (value instanceof Boolean) {
            // 布尔里没有闪的信息：亮着，档位不知道（不硬说它是常亮）
            return (Boolean) value ? Level.ON_UNKNOWN : Level.OFF;
        }
        return null;
    }

    /** 这一档是不是亮着；读不到不算亮。 */
    static boolean litNow(Level level) {
        return level != null && level != Level.OFF;
    }

    /** 这一档的亮 / 灭：读不到是 null，{@link Level#OFF} 以外都算亮（旧规矩）。 */
    static Boolean lit(Level level) {
        return level == null ? null : litNow(level);
    }

    /** 车给的值：数，不是 0 就是亮；null、不是数的算读不到。档位用 {@link #levelOf}。 */
    static Boolean on(Object value) {
        return lit(levelOf(value));
    }

    /** 这一盏此刻是什么状态；读不到（没连上、这台车没有这个号、这一侧还没读到过）是 null。 */
    public Level getLevel(Lamp lamp) {
        switch (lamp) {
            case BLIND_SPOT_LEFT:
                return blindSpotLeftLevel;
            case BLIND_SPOT_RIGHT:
                return blindSpotRightLevel;
            case DOOR_WARNING_LEFT:
                return doorWarningLeftLevel;
            default:
                return doorWarningRightLevel;
        }
    }

    /** 信号表里的那一行（{@link Signal#BLIND_SPOT_LEFT} …）此刻是什么状态；读不到的、不是这四盏的是 null。 */
    public Level getLevel(Signal signal) {
        switch (signal) {
            case BLIND_SPOT_LEFT:
                return blindSpotLeftLevel;
            case BLIND_SPOT_RIGHT:
                return blindSpotRightLevel;
            case DOOR_WARNING_LEFT:
                return doorWarningLeftLevel;
            case DOOR_WARNING_RIGHT:
                return doorWarningRightLevel;
            default:
                return null;
        }
    }

    public Boolean get(Lamp lamp) {
        switch (lamp) {
            case BLIND_SPOT_LEFT:
                return blindSpotLeft;
            case BLIND_SPOT_RIGHT:
                return blindSpotRight;
            case DOOR_WARNING_LEFT:
                return doorWarningLeft;
            default:
                return doorWarningRight;
        }
    }

    /** 信号表里的那一行（{@link Signal#BLIND_SPOT_LEFT} …）此刻亮没亮；读不到的、不是这四盏的是 null。 */
    public Boolean get(Signal signal) {
        switch (signal) {
            case BLIND_SPOT_LEFT:
                return blindSpotLeft;
            case BLIND_SPOT_RIGHT:
                return blindSpotRight;
            case DOOR_WARNING_LEFT:
                return doorWarningLeft;
            case DOOR_WARNING_RIGHT:
                return doorWarningRight;
            default:
                return null;
        }
    }

    /** 读得到的有几盏（「车辆信号」页的状态行）。 */
    public int knownCount() {
        int known = 0;
        for (Lamp lamp : Lamp.values()) {
            if (get(lamp) != null) {
                known++;
            }
        }
        return known;
    }

    /** 换掉一盏的档位；没变就是自己。（不叫 {@code with}：和 {@code with(Lamp, Boolean)} 重载，写 null 就分不出来了。） */
    MirrorLamps withLevel(Lamp lamp, Level level) {
        if (same(getLevel(lamp), level)) {
            return this;
        }
        return new MirrorLamps(
                lamp == Lamp.BLIND_SPOT_LEFT ? level : blindSpotLeftLevel,
                lamp == Lamp.BLIND_SPOT_RIGHT ? level : blindSpotRightLevel,
                lamp == Lamp.DOOR_WARNING_LEFT ? level : doorWarningLeftLevel,
                lamp == Lamp.DOOR_WARNING_RIGHT ? level : doorWarningRightLevel);
    }

    /** 换掉一盏的亮 / 灭（旧视图的调用方）：true 记成 {@link Level#ON_UNKNOWN}，布尔里没有闪的信息。档位用 {@link #withLevel}。 */
    MirrorLamps with(Lamp lamp, Boolean value) {
        return withLevel(lamp, value == null ? null : value ? Level.ON_UNKNOWN : Level.OFF);
    }

    /** 有一盏亮着（对账只在这时做，{@link MirrorLampSource}）。 */
    boolean anyOn() {
        return litNow(blindSpotLeftLevel) || litNow(blindSpotRightLevel)
                || litNow(doorWarningLeftLevel) || litNow(doorWarningRightLevel);
    }

    private static boolean same(Level a, Level b) {
        return a == null ? b == null : a.equals(b);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof MirrorLamps)) {
            return false;
        }
        MirrorLamps other = (MirrorLamps) o;
        return same(blindSpotLeftLevel, other.blindSpotLeftLevel) && same(blindSpotRightLevel, other.blindSpotRightLevel)
                && same(doorWarningLeftLevel, other.doorWarningLeftLevel) && same(doorWarningRightLevel, other.doorWarningRightLevel);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(blindSpotLeftLevel, blindSpotRightLevel, doorWarningLeftLevel, doorWarningRightLevel);
    }

    /**
     * 日志、诊断用（英文）：2 快闪、1 亮、0 灭、? 读不到。{@link Level#ON_UNKNOWN}（车给 3 或给了布尔值）也写 1：
     * 日志里没有「亮着、闪不闪不知道」的记号，这一档的准确值只有 {@link #getLevel} 说得清。
     */
    @Override
    public String toString() {
        return "blindSpot L" + mark(getLevel(Lamp.BLIND_SPOT_LEFT)) + " R" + mark(getLevel(Lamp.BLIND_SPOT_RIGHT))
                + ", doorWarning L" + mark(getLevel(Lamp.DOOR_WARNING_LEFT)) + " R" + mark(getLevel(Lamp.DOOR_WARNING_RIGHT));
    }

    private static String mark(Level level) {
        if (level == null) {
            return "?";
        }
        switch (level) {
            case OFF:
                return "0";
            case FAST_BLINKING:
                return "2";
            default:
                // STEADY 和 ON_UNKNOWN 都写 1，照旧只说亮
                return "1";
        }
    }
}
