package com.novisvet.limbo;

import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * TDD-тесты для KolbidjonLimboPlugin v3.0:
 * - LobbyConfig (настройка minPlayers 1..8, ожидание игроков)
 * - CookieMilkGame (Новогодняя Печенька: прогресс, заморозка, перегрев, поедатель)
 * - UniqueMinigamesManager (Gravity Swap, Gift Heist, Glass Bridge)
 * - Новые карты SkyWars (4 темы), киты (8 китов), карты BedWars (3 темы)
 */
public class LimboUpgradeCheck {

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAIL: " + msg);
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + msg + " | expected=" + expected + ", actual=" + actual);
        }
    }

    public static void main(String[] args) {
        // 1. LobbyConfig tests
        LobbyConfig cfg = new LobbyConfig();
        assertEquals(2, cfg.getMinPlayers("skywars"), "Default minPlayers should be 2");
        cfg.setMinPlayers("skywars", 1);
        assertEquals(1, cfg.getMinPlayers("skywars"), "Should allow minPlayers=1 for solo testing");
        cfg.setMinPlayers("skywars", 99);
        assertEquals(8, cfg.getMinPlayers("skywars"), "Should clamp minPlayers to max 8");
        cfg.setMinPlayers("skywars", 0);
        assertEquals(1, cfg.getMinPlayers("skywars"), "Should clamp minPlayers to min 1");

        assertEquals(2, cfg.cycleMinPlayers("skywars"), "Cycle 1 -> 2");
        assertEquals(3, cfg.cycleMinPlayers("skywars"), "Cycle 2 -> 3");
        assertEquals(4, cfg.cycleMinPlayers("skywars"), "Cycle 3 -> 4");
        assertEquals(6, cfg.cycleMinPlayers("skywars"), "Cycle 4 -> 6");
        assertEquals(8, cfg.cycleMinPlayers("skywars"), "Cycle 6 -> 8");
        assertEquals(1, cfg.cycleMinPlayers("skywars"), "Cycle 8 -> 1");

        assertTrue(LobbyConfig.canStart(2, 2), "2/2 players should be ready to start");
        assertTrue(!LobbyConfig.canStart(1, 2), "1/2 players should wait");
        assertTrue(LobbyConfig.canStart(1, 1), "1/1 players should start immediately");

        // 2. CookieMilkGame pure logic tests
        assertEquals(5, CookieMilkGame.applyPull(0, false, false), "Normal pull gives +5%");
        assertEquals(10, CookieMilkGame.applyPull(0, true, false), "Hot cocoa buff gives +10%");
        assertEquals(30, CookieMilkGame.applyPull(50, false, true), "Pulling during Santa Freeze gives -20% penalty");
        assertEquals(0, CookieMilkGame.applyPull(10, false, true), "Penalty clamps at 0%");
        assertEquals(100, CookieMilkGame.applyPull(98, true, false), "Progress clamps at 100%");

        int[][] booths = CookieMilkGame.computeBoothOffsets(8, 7);
        assertEquals(8, booths.length, "Cookie Milk should have 8 booths around the giant cookie");
        for (int[] b : booths) {
            double dist = Math.hypot(b[0], b[1]);
            assertTrue(dist >= 5.5 && dist <= 8.5, "Booth should be around radius 7, got " + dist);
        }

        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();
        assertEquals(null, CookieMilkGame.findCookieEater(List.of(p1, p2, p3), List.of(p1)), "2 remaining -> no eater yet");
        assertEquals(p3, CookieMilkGame.findCookieEater(List.of(p1, p2, p3), List.of(p1, p2)), "1 remaining -> p3 eats the cookie");
        assertEquals(null, CookieMilkGame.findCookieEater(List.of(p1), List.of(p1)), "Solo finished -> no eater");

        // 3. UniqueMinigamesManager pure logic tests
        boolean[] bridge = UniqueMinigamesManager.generateGlassBridge(16, new Random(42L));
        assertEquals(16, bridge.length, "Glass Bridge must have 16 rows");
        int leftSafe = 0;
        for (boolean b : bridge) if (b) leftSafe++;
        assertTrue(leftSafe > 0 && leftSafe < 16, "Glass Bridge should have mixed left/right safe tiles");

        assertEquals(0, UniqueMinigamesManager.giftCarrySlownessLevel(0), "0 gifts -> no slowness");
        assertEquals(0, UniqueMinigamesManager.giftCarrySlownessLevel(1), "1 gift -> no slowness");
        assertEquals(1, UniqueMinigamesManager.giftCarrySlownessLevel(2), "2 gifts -> Slowness I");
        assertEquals(2, UniqueMinigamesManager.giftCarrySlownessLevel(4), "4+ gifts -> Slowness II");

        assertTrue(UniqueMinigamesManager.GravityEvent.values().length >= 5, "Gravity Swap must have at least 5 events");

        // 4. Expanded SkyWars themes & kits, BedWars themes
        assertTrue(ArenaBuilder.SkyWarsTheme.values().length >= 4, "SkyWars must have at least 4 maps");
        assertTrue(SkyWarsLootAndKits.Kit.values().length >= 8, "SkyWars must have at least 8 balanced kits");
        assertTrue(BedWarsArenaBuilder.BedWarsTheme.values().length >= 3, "BedWars must have at least 3 maps");

        System.out.println("LimboUpgradeCheck PASSED!");
    }
}
