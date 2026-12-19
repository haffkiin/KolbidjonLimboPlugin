package com.novisvet.limbo;

/**
 * TDD-тесты для реальных скачанных карт паркура Hielke Maps:
 * - Parkour Spiral 3 (world_parkour_spiral3) + 10 реальных зон левитации/плавного падения
 * - Parkour Town (world_parkour_town) + реальный телепорт-блок и финиш
 * - Полная изоляция от Parkour Pyramid (world_parkour)
 */
public class ExtraParkourCheck {

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAIL: " + msg);
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + msg + " | expected=" + expected + ", actual=" + actual);
        }
    }

    public static void main(String[] args) {
        // 1. World names & spawn coordinates from official Hielke Maps
        assertEquals("world_parkour_spiral3", ExtraParkourManager.ParkourMap.SPIRAL_3.worldName, "Spiral 3 world name");
        assertEquals("world_parkour_town", ExtraParkourManager.ParkourMap.TOWN.worldName, "Town world name");
        assertTrue(!ExtraParkourManager.ParkourMap.SPIRAL_3.worldName.equals("world_parkour"), "Must not collide with Parkour Pyramid");
        assertTrue(!ExtraParkourManager.ParkourMap.TOWN.worldName.equals("world_parkour"), "Must not collide with Parkour Pyramid");

        // 2. Spiral 3 real effect boxes (10 zones)
        assertEquals(10, ExtraParkourManager.SPIRAL3_ZONES.size(), "Spiral 3 must have 10 real effect boxes");
        ExtraParkourManager.EffectZone z1 = ExtraParkourManager.matchSpiral3Zone(27.5, -32.0, 93.5);
        assertTrue(z1 != null && z1.effect() == ExtraParkourManager.ZoneEffect.LEVITATION && z1.amplifier() == 3,
                "First levitation shaft at (27.5,-32,93.5)");
        ExtraParkourManager.EffectZone slow = ExtraParkourManager.matchSpiral3Zone(-18.5, 40.0, 70.5);
        assertTrue(slow != null && slow.effect() == ExtraParkourManager.ZoneEffect.SLOW_FALLING && slow.amplifier() == 1,
                "Slow falling zone at (-18.5,40,70.5)");
        ExtraParkourManager.EffectZone top = ExtraParkourManager.matchSpiral3Zone(20.5, 267.0, 131.5);
        assertTrue(top != null && top.effect() == ExtraParkourManager.ZoneEffect.LEVITATION && top.amplifier() == 8,
                "Top levitation shaft at (20.5,267,131.5)");
        assertTrue(ExtraParkourManager.matchSpiral3Zone(0, 100, 0) == null, "Random empty position matches no zone");

        // 3. Parkour Town real TP pad & finish
        assertTrue(ExtraParkourManager.isTownTeleportPad(14.5, 82.0, 2.5), "Town TP pad at (14,82,2)");
        assertTrue(!ExtraParkourManager.isTownTeleportPad(0, 82, 2), "Outside TP pad should not trigger");
        assertTrue(ExtraParkourManager.isTownFinish(7.5, 320.0, 3.5), "Town finish at (7,320,3)");
        assertTrue(!ExtraParkourManager.isTownFinish(7.5, 100.0, 3.5), "Lower Y is not finish");

        // 4. Separate checkpoint serialization
        ExtraParkourManager.SavedCp cp = new ExtraParkourManager.SavedCp(12.5, 45.0, 88.5, 90.0f, 5.0f, 4);
        ExtraParkourManager.SavedCp parsed = ExtraParkourManager.SavedCp.deserialize(cp.serialize());
        assertTrue(parsed != null, "SavedCp roundtrip non-null");
        assertEquals(4, parsed.deaths(), "deaths preserved");
        assertTrue(Math.abs(parsed.y() - 45.0) < 0.01, "y preserved");
        assertTrue(ExtraParkourManager.SavedCp.deserialize("broken") == null, "Malformed SavedCp returns null");

        // 5. Isolation from Parkour Pyramid
        assertTrue(MinigamesManager.Mode.EXTRA_PARKOUR != MinigamesManager.Mode.PARKOUR,
                "EXTRA_PARKOUR must be distinct from PARKOUR");
        assertTrue(MinigamesManager.shouldBlockParkourEffectInMode(MinigamesManager.Mode.EXTRA_PARKOUR),
                "Parkour Pyramid Saturation leak blocked in EXTRA_PARKOUR");
        assertTrue(MinigamesManager.needsSafeJoinRecovery("world_parkour_spiral3", false),
                "Relog inside Spiral 3 safely recovers");
        assertTrue(MinigamesManager.needsSafeJoinRecovery("world_parkour_town", false),
                "Relog inside Town safely recovers");

        // 6. Real world Dropper map catalog (The Drop 2 — 10 exact handcrafted levels)
        assertEquals("world_dropper_thedrop2", DropperManager.REAL_WORLD_NAME, "The Drop 2 world name");
        assertEquals(10, DropperManager.REAL_LEVELS.size(), "The Drop 2 has 10 real levels");
        assertEquals(75.5, DropperManager.REAL_LEVELS.get(0).spawnX(), "Level 1 Trees spawnX");
        assertEquals(311.0, DropperManager.REAL_LEVELS.get(0).spawnY(), "Level 1 Trees spawnY");
        assertEquals(-4.5, DropperManager.REAL_LEVELS.get(0).spawnZ(), "Level 1 Trees spawnZ");
        assertEquals(-74.5, DropperManager.REAL_LEVELS.get(9).spawnX(), "Level 10 Richities spawnX");
        assertEquals(192.5, DropperManager.REAL_LEVELS.get(9).spawnZ(), "Level 10 Richities spawnZ");
        assertEquals(DropperManager.DropOutcome.WIN_LEVEL,
                DropperManager.evaluateRealDropOutcome(-60.0, true, false), "Water at bottom of The Drop 2 wins");
        assertEquals(DropperManager.DropOutcome.FALLING,
                DropperManager.evaluateRealDropOutcome(150.0, true, false), "Mid-shaft decorative water does NOT win");
        assertEquals(DropperManager.DropOutcome.FAIL,
                DropperManager.evaluateRealDropOutcome(120.0, false, true), "Fall damage in The Drop 2 fails");
        assertEquals(DropperManager.DropOutcome.FAIL,
                DropperManager.evaluateRealDropOutcome(-70.0, false, false), "Falling below -65 fails");
        assertTrue(MinigamesManager.needsSafeJoinRecovery("world_dropper_thedrop2", false),
                "Relog inside The Drop 2 safely recovers");

        System.out.println("ExtraParkourCheck PASSED!");
    }
}
