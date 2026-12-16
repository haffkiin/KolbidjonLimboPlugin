package com.novisvet.limbo;

/**
 * TDD-тесты аудита багов и рельефных карт для KolbidjonLimboPlugin v3.1:
 * - Проверка защиты от урона (fall/pvp) в новых режимах
 * - Проверка рельефной функции высоты Gift Heist (плавные холмы, ровная центральная площадь)
 * - Проверка 3D-подбора подарков на рельефе
 * - Проверка multi-offset проверки стекла в Glass Bridge
 */
public class LimboAuditCheck {

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAIL: " + msg);
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + msg + " | expected=" + expected + ", actual=" + actual);
        }
    }

    public static void main(String[] args) {
        // 1. Gift Heist terrain height: center plaza (r <= 4) must be flat (0), outer hills have relief (0..3)
        assertEquals(0, UniqueMinigamesManager.giftTerrainOffset(0, 0), "Center plaza must be flat");
        assertEquals(0, UniqueMinigamesManager.giftTerrainOffset(3, 2), "Inner plaza must be flat");
        int maxHill = 0;
        for (int dx = -18; dx <= 18; dx++) {
            for (int dz = -18; dz <= 18; dz++) {
                int h = UniqueMinigamesManager.giftTerrainOffset(dx, dz);
                assertTrue(h >= 0 && h <= 3, "Terrain offset must be 0..3, got " + h);
                if (h > maxHill) maxHill = h;
            }
        }
        assertTrue(maxHill >= 2, "Gift Heist village must have real relief hills (height >= 2)");

        // 2. Gift Heist 3D pickup range
        assertTrue(UniqueMinigamesManager.isWithinGiftPickup(10.5, 92.0, 10.5, 11, 92, 11), "Adjacent same-Y gift should be picked up");
        assertTrue(UniqueMinigamesManager.isWithinGiftPickup(10.5, 92.0, 10.5, 11, 93, 10), "Gift 1 block above on hill should be picked up");
        assertTrue(!UniqueMinigamesManager.isWithinGiftPickup(10.5, 92.0, 10.5, 15, 92, 15), "Far gift should not be picked up");

        // 3. Glass Bridge row & side calculation
        assertEquals(0, UniqueMinigamesManager.glassBridgeRow(UniqueMinigamesManager.BRIDGE_OZ + 2), "Row 0 at BRIDGE_OZ+2");
        assertEquals(0, UniqueMinigamesManager.glassBridgeRow(UniqueMinigamesManager.BRIDGE_OZ + 3), "Row 0 at BRIDGE_OZ+3");
        assertEquals(-1, UniqueMinigamesManager.glassBridgeRow(UniqueMinigamesManager.BRIDGE_OZ + 4), "Gap between rows should return -1");
        assertEquals(15, UniqueMinigamesManager.glassBridgeRow(UniqueMinigamesManager.BRIDGE_OZ + 2 + 15 * 3), "Row 15 at end");

        // 4. GameScoreboardManager unique lines deduplication
        java.util.List<String> lines = GameScoreboardManager.prepareUniqueLines(java.util.List.of("---", "Score: 5", "---", "", ""));
        assertEquals(5, lines.size(), "All 5 scoreboard lines preserved");
        assertTrue(!lines.get(0).equals(lines.get(2)), "Duplicate divider lines must be made unique");

        // 5. Safe join detection (recover players who logged out inside minigame worlds or spectator)
        assertTrue(MinigamesManager.needsSafeJoinRecovery("world_sw_classic", false), "SkyWars world on join needs recovery");
        assertTrue(MinigamesManager.needsSafeJoinRecovery("world_minigames", false), "Minigames world on join needs recovery");
        assertTrue(MinigamesManager.needsSafeJoinRecovery("world_gifts", false), "Gifts world on join needs recovery");
        assertTrue(MinigamesManager.needsSafeJoinRecovery("world_cookie", false), "Cookie world on join needs recovery");
        assertTrue(MinigamesManager.needsSafeJoinRecovery("world_parkour", true), "Spectator in parkour on join needs recovery");
        assertTrue(!MinigamesManager.needsSafeJoinRecovery("world_parkour", false), "Normal player in parkour needs no recovery");

        // 6. SkyWars map theme parsing by command argument
        assertEquals(ArenaBuilder.SkyWarsTheme.SAKURA, MinigamesManager.parseSkyWarsTheme("oriental"), "oriental -> SAKURA");
        assertEquals(ArenaBuilder.SkyWarsTheme.VOLCANO, MinigamesManager.parseSkyWarsTheme("bones"), "bones -> VOLCANO");
        assertEquals(ArenaBuilder.SkyWarsTheme.FROST_PALACE, MinigamesManager.parseSkyWarsTheme("spire"), "spire -> FROST_PALACE");
        assertEquals(ArenaBuilder.SkyWarsTheme.SKY_GARDENS, MinigamesManager.parseSkyWarsTheme("classic"), "classic -> SKY_GARDENS");
        assertEquals(ArenaBuilder.SkyWarsTheme.MARIO, MinigamesManager.parseSkyWarsTheme("mario"), "mario -> MARIO");

        // 7. Gravity Pulse safe knockback vector (must never produce NaN when players stand at same point)
        org.bukkit.util.Vector samePosKb = UniqueMinigamesManager.safeKnockbackVector(10.0, 90.0, 10.0, 10.0, 90.0, 10.0, 1.5);
        assertTrue(Double.isFinite(samePosKb.getX()) && Double.isFinite(samePosKb.getY()) && Double.isFinite(samePosKb.getZ()),
                "Same-position knockback must be finite");
        org.bukkit.util.Vector normalKb = UniqueMinigamesManager.safeKnockbackVector(0.0, 90.0, 0.0, 3.0, 90.0, 4.0, 1.5);
        assertTrue(normalKb.getX() > 0.5 && normalKb.getZ() > 0.8 && normalKb.getY() >= 0.5, "Normal knockback pushes away");

        // 8. Hide & Seek (Прятки в Зимнем городе) pure logic
        assertEquals(1, UniqueMinigamesManager.computeInitialSeekerCount(2), "2 players -> 1 seeker");
        assertEquals(1, UniqueMinigamesManager.computeInitialSeekerCount(5), "5 players -> 1 seeker");
        assertEquals(2, UniqueMinigamesManager.computeInitialSeekerCount(6), "6+ players -> 2 seekers");
        assertEquals("§c🔥 ОЧЕНЬ ГОРЯЧО!", UniqueMinigamesManager.formatRadarHint(6.5), "Distance <= 8 is very hot");
        assertEquals("§6☀ Горячо", UniqueMinigamesManager.formatRadarHint(15.0), "Distance <= 18 is hot");
        assertEquals("§e🌤 Тепло", UniqueMinigamesManager.formatRadarHint(30.0), "Distance <= 35 is warm");
        assertEquals("§b❄ Холодно", UniqueMinigamesManager.formatRadarHint(60.0), "Distance > 35 is cold");

        // 9. BedWars block breaking protection & theme parsing
        assertTrue(BedWarsManager.canBreakBlockInMatch(true, false), "Player-placed block breakable");
        assertTrue(BedWarsManager.canBreakBlockInMatch(false, true), "Enemy bed breakable");
        assertTrue(!BedWarsManager.canBreakBlockInMatch(false, false), "Native island blocks protected");
        assertEquals(BedWarsArenaBuilder.BedWarsTheme.WINTER_VILLAGE, BedWarsManager.parseTheme("winter"), "winter -> WINTER_VILLAGE");
        assertEquals(BedWarsArenaBuilder.BedWarsTheme.SKY_CASTLES, BedWarsManager.parseTheme("castle"), "castle -> SKY_CASTLES");
        assertEquals(BedWarsArenaBuilder.BedWarsTheme.MAGMA_BASTIONS, BedWarsManager.parseTheme("magma"), "magma -> MAGMA_BASTIONS");

        System.out.println("LimboAuditCheck PASSED!");
    }
}
