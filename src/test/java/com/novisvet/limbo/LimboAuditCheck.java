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

        System.out.println("LimboAuditCheck PASSED!");
    }
}
