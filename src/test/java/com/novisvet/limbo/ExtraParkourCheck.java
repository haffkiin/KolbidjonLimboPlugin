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
        // Parkour Town spawn must land on sand block (0, 52, -14) -> center (0.5, 52.0, -13.5), NOT in water at z=-15!
        assertEquals(0.5, ExtraParkourManager.ParkourMap.TOWN.startX, "Town startX on sand block 0");
        assertEquals(52.0, ExtraParkourManager.ParkourMap.TOWN.startY, "Town startY");
        assertEquals(-13.5, ExtraParkourManager.ParkourMap.TOWN.startZ, "Town startZ on sand block -14 (not water -15)");

        // 2. Spiral 3 real effect boxes (10 give zones + 24 clear zones from map_commands.mcfunction)
        assertEquals(10, ExtraParkourManager.SPIRAL3_ZONES.size(), "Spiral 3 must have 10 real effect boxes");
        assertEquals(24, ExtraParkourManager.SPIRAL3_CLEAR_ZONES.size(), "Spiral 3 must have 24 real levitation clear boxes");
        ExtraParkourManager.EffectZone z1 = ExtraParkourManager.matchSpiral3Zone(27.5, -32.0, 93.5);
        assertTrue(z1 != null && z1.effect() == ExtraParkourManager.ZoneEffect.LEVITATION && z1.amplifier() == 3,
                "First levitation shaft at (27.5,-32,93.5)");
        assertTrue(ExtraParkourManager.shouldClearSpiral3Levitation(27.5, -27.0, 93.5),
                "Clear levitation box above first shaft");
        assertTrue(ExtraParkourManager.shouldClearSpiral3Levitation(-29.5, 21.0, 91.5),
                "Clear levitation box above dripstone shaft");
        assertTrue(ExtraParkourManager.shouldClearSpiral3Levitation(20.5, 274.0, 131.5),
                "Clear levitation box above wool houses shaft");
        assertTrue(!ExtraParkourManager.shouldClearSpiral3Levitation(0.0, 100.0, 0.0),
                "Random empty position must not match clear zone");
        assertTrue(ExtraParkourManager.shouldSkipMovementChecks(org.bukkit.GameMode.CREATIVE),
                "Creative admin should not be teleported by parkour checks");
        assertTrue(ExtraParkourManager.shouldSkipMovementChecks(org.bukkit.GameMode.SPECTATOR),
                "Spectator should not be teleported by parkour checks");
        assertTrue(!ExtraParkourManager.shouldSkipMovementChecks(org.bukkit.GameMode.ADVENTURE),
                "Adventure player must have parkour checks enabled");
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

        // 7. Easy Dropper map catalog (The Easiest Dropper — 10 real easy levels)
        assertEquals("world_dropper_easiest", DropperManager.EASY_WORLD_NAME, "The Easiest Dropper world name");
        assertEquals(10, DropperManager.EASY_LEVELS.size(), "The Easiest Dropper has 10 real levels");
        assertEquals(1009.5, DropperManager.EASY_LEVELS.get(0).spawnX(), "Easy L1 spawnX");
        assertEquals(2000.5, DropperManager.EASY_LEVELS.get(1).spawnX(), "Easy L2 GLaDOS spawnX");
        assertEquals(616.5, DropperManager.EASY_LEVELS.get(9).spawnX(), "Easy L10 Rainbow spawnX");
        // Water-based level win (L2 GLaDOS: win=(1994,101,88,r=16,water=true))
        assertEquals(DropperManager.DropOutcome.WIN_LEVEL,
                DropperManager.evaluateEasyDropOutcome(DropperManager.EASY_LEVELS.get(1), 1994.0, 101.0, 88.0, true, false),
                "Touching water inside GLaDOS finish radius wins");
        assertEquals(DropperManager.DropOutcome.FALLING,
                DropperManager.evaluateEasyDropOutcome(DropperManager.EASY_LEVELS.get(1), 1994.0, 101.0, 88.0, false, false),
                "Being near GLaDOS finish without water does not win");
        // Non-water level win (L9 Anatomy: win=(16,2,-536,r=20,water=false))
        assertEquals(DropperManager.DropOutcome.WIN_LEVEL,
                DropperManager.evaluateEasyDropOutcome(DropperManager.EASY_LEVELS.get(8), 16.0, 2.5, -536.0, false, false),
                "Reaching bottom of Anatomy without water wins");
        assertEquals(DropperManager.DropOutcome.FAIL,
                DropperManager.evaluateEasyDropOutcome(DropperManager.EASY_LEVELS.get(1), 2000.0, 180.0, 98.0, false, true),
                "Fall damage in Easy Dropper fails");
        assertEquals(DropperManager.DropOutcome.FAIL,
                DropperManager.evaluateEasyDropOutcome(DropperManager.EASY_LEVELS.get(1), 2000.0, -5.0, 98.0, false, false),
                "Falling into void in Easy Dropper fails");
        assertTrue(DropperManager.isEasyLevel1Portal(1009.0, 3.0, 468.0),
                "Easy L1 bottom portal triggers at (1009, 3, 468)");
        assertTrue(!DropperManager.isEasyLevel1Portal(1009.0, 120.0, 468.0),
                "Easy L1 portal does not trigger mid-air");
        assertTrue(MinigamesManager.needsSafeJoinRecovery("world_dropper_easiest", false),
                "Relog inside The Easiest Dropper safely recovers");

        System.out.println("ExtraParkourCheck PASSED!");
    }
}
