/*
 * Zeekr Shortcut - https://github.com/dts88/zeekr-shortcut-car
 * Copyright (C) 2026 dts88
 * SPDX-License-Identifier: GPL-3.0-only
 * Additional terms under GPL-3.0 section 7 apply to dts88's code; see NOTICE.md.
 */

package com.kooo.evcam.telemetry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * {@link MirrorLamps} 的档位：车上那盏灯是三档，三档都留着，3 不折进任何一档，读不到不等于灭；
 * 亮 / 灭那一档的旧视图（{@code blindSpotLeft} 等、{@link MirrorLamps#on}）一个字没改。
 *
 * <p>纯 Java。{@code MirrorLampsTest} 管旧视图，这个管档位。</p>
 */
public class MirrorLampLevelTest {

    /** 0 灭、1 常亮、2 快闪：车上那三档一档对一档。 */
    @Test
    public void theThreeCarLevelsSurvive() {
        assertEquals("0 灭", MirrorLamps.Level.OFF, MirrorLamps.levelOf(0));
        assertEquals("1 常亮", MirrorLamps.Level.STEADY, MirrorLamps.levelOf(1));
        assertEquals("2 快闪", MirrorLamps.Level.FAST_BLINKING, MirrorLamps.levelOf(2));
        assertEquals(MirrorLamps.Level.STEADY, MirrorLamps.levelOf(Integer.valueOf(1)));
        assertEquals(MirrorLamps.Level.FAST_BLINKING, MirrorLamps.levelOf(Long.valueOf(2L)));
    }

    /**
     * 3 意思不知道（开门预警 Lab 11-02 见过 1 → 3 → 0）：记成 {@link MirrorLamps.Level#ON_UNKNOWN}，
     * 不折进 0、1、2 里的任何一个，也不当成读不到。3 以上的、负数一样（负数没实测过，unknown）。
     */
    @Test
    public void threeIsUnknownAndIsNotFoldedIntoZeroOneOrTwo() {
        MirrorLamps.Level level = MirrorLamps.levelOf(3);
        assertEquals(MirrorLamps.Level.ON_UNKNOWN, level);
        assertNotEquals("不是灭", MirrorLamps.Level.OFF, level);
        assertNotEquals("不是常亮", MirrorLamps.Level.STEADY, level);
        assertNotEquals("不是快闪", MirrorLamps.Level.FAST_BLINKING, level);
        assertNotEquals("不是读不到", null, level);
        for (int v : new int[]{3, 4, 7, 100, 254, 255, -1, Integer.MIN_VALUE}) {
            assertEquals("亮着但档位不知道：" + v, MirrorLamps.Level.ON_UNKNOWN, MirrorLamps.levelOf(v));
        }
        // 旧视图照旧：不是 0 都算亮
        assertEquals(Boolean.TRUE, MirrorLamps.on(3));
        assertEquals(Boolean.TRUE, MirrorLamps.on(255));
        assertEquals(Boolean.TRUE, MirrorLamps.on(-1));
    }

    /** 亮 / 灭那一档的旧视图：每一个不是 0 的都为 true，0 为 false，读不到为 null。 */
    @Test
    public void theBooleanViewIsStillTrueForEveryNonZero() {
        for (int v : new int[]{1, 2, 3, 4, 5, 9, 42, 254, 255, -1, -255}) {
            assertEquals("旧视图：" + v, Boolean.TRUE, MirrorLamps.on(v));
            assertTrue("旧视图：" + v,
                    MirrorLamps.UNKNOWN.with(MirrorLamps.Lamp.BLIND_SPOT_LEFT, Boolean.valueOf(v != 0)).blindSpotLeft);
            assertTrue("档位不是灭：" + v, MirrorLamps.litNow(MirrorLamps.levelOf(v)));
        }
        assertEquals(Boolean.FALSE, MirrorLamps.on(0));
        assertFalse(MirrorLamps.litNow(MirrorLamps.Level.OFF));
        assertNull("读不到", MirrorLamps.on(null));
        assertNull("不是数", MirrorLamps.on("1"));
        assertNull("不是数、不是布尔", MirrorLamps.levelOf("1"));
        assertNull(MirrorLamps.levelOf(new Object()));
        // 布尔值里没有闪的信息：亮着，档位不知道，旧视图照旧 true
        assertEquals(Boolean.TRUE, MirrorLamps.on(Boolean.TRUE));
        assertEquals(Boolean.FALSE, MirrorLamps.on(Boolean.FALSE));
        assertEquals(MirrorLamps.Level.ON_UNKNOWN, MirrorLamps.levelOf(Boolean.TRUE));
        assertEquals(MirrorLamps.Level.OFF, MirrorLamps.levelOf(Boolean.FALSE));
    }

    /**
     * 读不到不是灭：没连上、这台车没有这个号、这一侧还没读到过都是 null（{@link MirrorLamps.Level} 里没这一项），
     * 和 {@link MirrorLamps.Level#OFF} 分得开；一份里读不到的那一盏和读到 0 的那一盏也不一样。
     */
    @Test
    public void missingIsNotTheSameAsOff() {
        assertNull(MirrorLamps.UNKNOWN.getLevel(MirrorLamps.Lamp.BLIND_SPOT_LEFT));
        assertNull(MirrorLamps.UNKNOWN.getLevel(MirrorLamps.Lamp.DOOR_WARNING_RIGHT));
        assertNull(MirrorLamps.UNKNOWN.get(Signal.BLIND_SPOT_LEFT));
        assertEquals(0, MirrorLamps.UNKNOWN.knownCount());

        MirrorLamps read = MirrorLamps.UNKNOWN
                .withLevel(MirrorLamps.Lamp.BLIND_SPOT_LEFT, MirrorLamps.levelOf(0))
                .withLevel(MirrorLamps.Lamp.BLIND_SPOT_RIGHT, MirrorLamps.levelOf(2));
        assertEquals(MirrorLamps.Level.OFF, read.getLevel(MirrorLamps.Lamp.BLIND_SPOT_LEFT));
        assertNotEquals("读到 0 和读不到不是一回事",
                MirrorLamps.Level.OFF, read.getLevel(MirrorLamps.Lamp.DOOR_WARNING_LEFT));
        assertNull(read.getLevel(MirrorLamps.Lamp.DOOR_WARNING_LEFT));
        assertEquals(Boolean.FALSE, read.blindSpotLeft);
        assertNull("读不到的那一盏旧视图是 null，不是 false", read.doorWarningLeft);
        assertEquals(2, read.knownCount());
        assertTrue("有一盏亮着才对账", read.anyOn());
    }

    /** 档位进出：换一盏不动别的三盏，档位变了旧的 Boolean 跟着变；档位一样就是自己。 */
    @Test
    public void withKeepsTheOtherLampsAndMovesTheBooleanViewWithIt() {
        MirrorLamps lamps = MirrorLamps.UNKNOWN
                .withLevel(MirrorLamps.Lamp.DOOR_WARNING_RIGHT, MirrorLamps.levelOf(1));
        MirrorLamps blinking = lamps.withLevel(MirrorLamps.Lamp.BLIND_SPOT_LEFT, MirrorLamps.levelOf(2));
        assertEquals(MirrorLamps.Level.FAST_BLINKING, blinking.getLevel(MirrorLamps.Lamp.BLIND_SPOT_LEFT));
        assertEquals(MirrorLamps.Level.STEADY, blinking.getLevel(MirrorLamps.Lamp.DOOR_WARNING_RIGHT));
        assertEquals(Boolean.TRUE, blinking.blindSpotLeft);
        assertEquals(Boolean.TRUE, blinking.get(MirrorLamps.Lamp.BLIND_SPOT_LEFT));
        assertEquals(MirrorLamps.Level.STEADY, blinking.getLevel(Signal.DOOR_WARNING_RIGHT));
        assertEquals(Boolean.TRUE, blinking.get(Signal.DOOR_WARNING_RIGHT));
        assertSame(blinking, blinking.withLevel(MirrorLamps.Lamp.BLIND_SPOT_LEFT, MirrorLamps.levelOf(2)));

        MirrorLamps off = blinking.withLevel(MirrorLamps.Lamp.BLIND_SPOT_LEFT, MirrorLamps.levelOf(0));
        assertEquals(MirrorLamps.Level.OFF, off.getLevel(MirrorLamps.Lamp.BLIND_SPOT_LEFT));
        assertEquals(Boolean.FALSE, off.blindSpotLeft);
        assertEquals("那一盏灭了，另一盏还亮着", Boolean.TRUE, off.doorWarningRight);
        assertTrue(off.anyOn());
        MirrorLamps all = off.withLevel(MirrorLamps.Lamp.DOOR_WARNING_RIGHT, MirrorLamps.levelOf(0));
        assertFalse("全灭了对账停", all.anyOn());
        assertEquals("blindSpot L0 R?, doorWarning L? R0", all.toString());
        assertEquals("2 进日志、1 进日志", "blindSpot L2 R?, doorWarning L? R1", blinking.toString());
    }

    /**
     * 常亮和「亮着但档位不知道」的旧视图都是 true：只有档位分得开它们，所以相等也得看档位 ——
     * {@link MirrorLampSource} 靠相等决定要不要发出去、要不要记一行黑匣子，折了就看不见 3 的变化。
     */
    @Test
    public void equalComparesTheLevelNotTheBoolean() {
        MirrorLamps steady = MirrorLamps.UNKNOWN.withLevel(MirrorLamps.Lamp.DOOR_WARNING_LEFT, MirrorLamps.levelOf(1));
        MirrorLamps unknown = MirrorLamps.UNKNOWN.withLevel(MirrorLamps.Lamp.DOOR_WARNING_LEFT, MirrorLamps.levelOf(3));
        assertEquals("旧视图两个都是 true", Boolean.TRUE, steady.doorWarningLeft);
        assertEquals(Boolean.TRUE, unknown.doorWarningLeft);
        assertNotEquals("常亮和档位不知道不是一份", steady, unknown);
        assertNotEquals(steady.hashCode(), unknown.hashCode());
        assertEquals("1 和 3 在日志里都写 1（日志没有第三个记号）", steady.toString(), unknown.toString());

        MirrorLamps off = MirrorLamps.UNKNOWN.withLevel(MirrorLamps.Lamp.DOOR_WARNING_LEFT, MirrorLamps.levelOf(0));
        MirrorLamps missing = MirrorLamps.UNKNOWN;
        assertNotEquals("灭和读不到不是一份", off, missing);
        assertEquals(MirrorLamps.UNKNOWN, MirrorLamps.UNKNOWN.withLevel(MirrorLamps.Lamp.BLIND_SPOT_LEFT, null));
        assertEquals("旧视图的换法记成档位不知道", MirrorLamps.Level.ON_UNKNOWN,
                MirrorLamps.UNKNOWN.with(MirrorLamps.Lamp.BLIND_SPOT_LEFT, true)
                        .getLevel(MirrorLamps.Lamp.BLIND_SPOT_LEFT));
    }

    /** 四盏灯每一盏都存得住档位、每一盏的旧视图都对得上（有一盏漏了这里就红）。 */
    @Test
    public void everyLampCarriesItsLevel() {
        for (MirrorLamps.Lamp lamp : MirrorLamps.Lamp.values()) {
            for (int v : new int[]{0, 1, 2, 3}) {
                MirrorLamps one = MirrorLamps.UNKNOWN.withLevel(lamp, MirrorLamps.levelOf(v));
                MirrorLamps.Level level = one.getLevel(lamp);
                assertEquals(lamp + " " + v, level, MirrorLamps.levelOf(v));
                assertEquals(lamp + " " + v, Boolean.valueOf(v != 0), one.get(lamp));
                assertEquals(lamp + " " + v, MirrorLamps.litNow(level), one.anyOn());
                assertEquals(lamp + " " + v, 1, one.knownCount());
            }
        }
    }
}
