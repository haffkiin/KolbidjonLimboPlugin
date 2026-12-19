package com.novisvet.limbo;

import org.bukkit.Material;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * TDD-тесты для отдельной карты паркура «Дроппер» (10 тематических шахт).
 * Гарантируют:
 * - отсутствие пересечений координат с остальными мини-играми и Parkour Pyramid
 * - полную изоляцию от датапака Parkour Pyramid (Saturation/Adventure/Scoreboard/Checkpoints)
 * - проходимость каждой из 10 шахт (наличие водного бассейна и открытого окна на каждом слое)
 * - корректную сериализацию и обновление прогресса игрока
 * - безопасную обработку падений (вода = победа, твёрдый блок = фейл, без смерти и респавна на 0 81 13)
 */
public class DropperCheck {

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAIL: " + msg);
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + msg + " | expected=" + expected + ", actual=" + actual);
        }
    }

    public static void main(String[] args) {
        // 1. Level catalog & spatial isolation from all existing minigames
        List<DropperArenaBuilder.DropperLevel> levels = DropperArenaBuilder.LEVELS;
        assertEquals(10, levels.size(), "Must have 10 themed Dropper levels");

        int[] otherArenaOriginsX = {0, 500, 1000, 1500, 2000, 3500, 4000, 4500};
        for (int otherX : otherArenaOriginsX) {
            assertTrue(Math.abs(DropperArenaBuilder.ORIGIN_X - otherX) >= 500,
                    "Dropper ORIGIN_X must be >= 500 blocks away from arena at X=" + otherX);
        }

        Set<Integer> usedZ = new HashSet<>();
        for (int i = 0; i < levels.size(); i++) {
            DropperArenaBuilder.DropperLevel lvl = levels.get(i);
            assertEquals(i + 1, lvl.number(), "Level number matches 1-based index");
            assertTrue(lvl.name() != null && !lvl.name().isBlank(), "Level has name");
            assertTrue(lvl.difficulty() != null && !lvl.difficulty().isBlank(), "Level has difficulty");
            int cz = DropperArenaBuilder.levelCenterZ(i);
            for (int prevZ : usedZ) {
                assertTrue(Math.abs(cz - prevZ) >= DropperArenaBuilder.SHAFT_RADIUS * 2 + 12,
                        "Dropper shafts must not overlap along Z");
            }
            usedZ.add(cz);
            assertTrue(lvl.poolHalfSize() >= 2 && lvl.poolHalfSize() <= 3,
                    "Easy Dropper landing pool half-size must be 2..3 (5x5..7x7 water)");
        }

        // 2. Every level obstacle layout must be strictly passable (open window at every layer)
        for (int i = 0; i < levels.size(); i++) {
            DropperArenaBuilder.DropperLevel lvl = levels.get(i);
            List<DropperArenaBuilder.ObstacleLayer> layers = DropperArenaBuilder.planLayers(i);
            assertTrue(layers.size() >= 6, "Level " + lvl.number() + " must have at least 6 obstacle layers");
            int prevY = DropperArenaBuilder.TOP_Y;
            for (DropperArenaBuilder.ObstacleLayer layer : layers) {
                assertTrue(layer.y() < prevY - 4, "Layers must be spaced vertically down the shaft");
                assertTrue(layer.y() > DropperArenaBuilder.BOTTOM_Y + 6,
                        "Obstacles must leave clear space above landing water pool");
                prevY = layer.y();

                int openAirCells = 0;
                int openInsidePool = 0;
                for (int dx = -DropperArenaBuilder.SHAFT_RADIUS + 1; dx <= DropperArenaBuilder.SHAFT_RADIUS - 1; dx++) {
                    for (int dz = -DropperArenaBuilder.SHAFT_RADIUS + 1; dz <= DropperArenaBuilder.SHAFT_RADIUS - 1; dz++) {
                        Material m = DropperArenaBuilder.obstacleBlockAt(lvl, layer, dx, dz);
                        if (m == null || m == Material.AIR) {
                            openAirCells++;
                            if (Math.abs(dx) <= lvl.poolHalfSize() && Math.abs(dz) <= lvl.poolHalfSize()) {
                                openInsidePool++;
                            }
                        }
                    }
                }
                assertTrue(openAirCells >= 12, "Level " + lvl.number() + " layer y=" + layer.y() + " must have generous open space");
                assertTrue(openInsidePool >= 4 || openAirCells >= 30,
                        "Level " + lvl.number() + " layer y=" + layer.y() + " must be clearly passable");
            }

            // Center landing pool must be strictly WATER inside poolHalfSize
            for (int dx = -lvl.poolHalfSize(); dx <= lvl.poolHalfSize(); dx++) {
                for (int dz = -lvl.poolHalfSize(); dz <= lvl.poolHalfSize(); dz++) {
                    assertTrue(DropperArenaBuilder.isPoolCell(lvl, dx, dz),
                            "Pool cell expected inside halfSize for level " + lvl.number());
                }
            }
            assertTrue(!DropperArenaBuilder.isPoolCell(lvl, lvl.poolHalfSize() + 1, 0),
                    "Outside poolHalfSize must not be pool cell");
        }

        // 3. Landing / fail classification (never trigger vanilla death screen)
        assertEquals(DropperManager.DropOutcome.WIN_LEVEL,
                DropperManager.evaluateDropOutcome(DropperArenaBuilder.BOTTOM_Y + 1.0, true, false, false),
                "Touching water at bottom wins level");
        assertEquals(DropperManager.DropOutcome.FAIL,
                DropperManager.evaluateDropOutcome(DropperArenaBuilder.BOTTOM_Y + 1.0, false, true, false),
                "Fall damage at bottom fails level");
        assertEquals(DropperManager.DropOutcome.FAIL,
                DropperManager.evaluateDropOutcome(DropperArenaBuilder.TOP_Y - 25.0, false, true, false),
                "Hitting mid-shaft obstacle with fall damage fails level");
        assertEquals(DropperManager.DropOutcome.FAIL,
                DropperManager.evaluateDropOutcome(DropperArenaBuilder.TOP_Y - 12.0, false, false, true),
                "Landing/standing on mid-shaft obstacle without fall damage still fails (anti-cheese)");
        assertEquals(DropperManager.DropOutcome.FAIL,
                DropperManager.evaluateDropOutcome(DropperArenaBuilder.BOTTOM_Y - 3.0, false, false, false),
                "Falling below bottom pool fails level");
        assertEquals(DropperManager.DropOutcome.FALLING,
                DropperManager.evaluateDropOutcome(DropperArenaBuilder.TOP_Y - 20.0, false, false, false),
                "Mid-air non-water falling continues");
        assertEquals(DropperManager.DropOutcome.FALLING,
                DropperManager.evaluateDropOutcome(DropperArenaBuilder.TOP_Y, false, false, true),
                "Standing safely on top launch platform does not fail");

        // 4. Progress persistence serialization & bounds
        DropperManager.DropperProgress p = new DropperManager.DropperProgress(3, 5, 14, 42_500L);
        String ser = p.serialize();
        DropperManager.DropperProgress parsed = DropperManager.DropperProgress.deserialize(ser);
        assertTrue(parsed != null, "Progress deserialize must not be null");
        assertEquals(3, parsed.currentLevel(), "currentLevel roundtrip");
        assertEquals(5, parsed.unlockedLevel(), "unlockedLevel roundtrip");
        assertEquals(14, parsed.fails(), "fails roundtrip");
        assertEquals(42_500L, parsed.bestRunMs(), "bestRunMs roundtrip");

        assertTrue(DropperManager.DropperProgress.deserialize("bad;data") == null, "Malformed progress returns null");
        DropperManager.DropperProgress clamped = DropperManager.DropperProgress.deserialize("99;99;-5;-10");
        assertTrue(clamped != null, "Out-of-bounds progress still deserializes safely");
        assertEquals(10, clamped.currentLevel(), "currentLevel clamped to 10");
        assertEquals(10, clamped.unlockedLevel(), "unlockedLevel clamped to 10");
        assertEquals(0, clamped.fails(), "fails clamped to >= 0");
        assertEquals(0L, clamped.bestRunMs(), "bestRunMs clamped to >= 0");

        // 5. Level argument parsing
        assertEquals(1, DropperManager.parseLevelArg("1"), "parseLevelArg 1");
        assertEquals(10, DropperManager.parseLevelArg("10"), "parseLevelArg 10");
        assertEquals(-1, DropperManager.parseLevelArg("0"), "parseLevelArg 0 invalid");
        assertEquals(-1, DropperManager.parseLevelArg("11"), "parseLevelArg 11 invalid");
        assertEquals(-1, DropperManager.parseLevelArg("abc"), "parseLevelArg non-numeric invalid");

        // 6. Complete conflict isolation from Parkour Pyramid
        assertTrue(MinigamesManager.Mode.DROPPER != MinigamesManager.Mode.PARKOUR,
                "DROPPER must be a distinct Mode from PARKOUR");
        assertTrue(MinigamesManager.shouldBlockParkourEffectInMode(MinigamesManager.Mode.DROPPER),
                "Parkour Pyramid Saturation effect leak MUST be blocked in DROPPER");
        assertTrue(MinigamesManager.needsSafeJoinRecovery("world_minigames", false),
                "Relog inside world_minigames recovers cleanly to Parkour Pyramid");

        // 7. Time formatting helper & admin gamemode bypass
        assertEquals("00:42", DropperManager.formatTimeMs(42_300L), "Format 42.3s");
        assertEquals("02:05", DropperManager.formatTimeMs(125_900L), "Format 125.9s");
        assertEquals("—", DropperManager.formatTimeMs(0L), "Format unset record");
        assertTrue(DropperManager.shouldSkipMovementChecks(org.bukkit.GameMode.CREATIVE),
                "Creative admin should not trigger dropper fail/win");
        assertTrue(DropperManager.shouldSkipMovementChecks(org.bukkit.GameMode.SPECTATOR),
                "Spectator should not trigger dropper fail/win");
        assertTrue(!DropperManager.shouldSkipMovementChecks(org.bukkit.GameMode.ADVENTURE),
                "Adventure player must trigger dropper checks");

        System.out.println("DropperCheck PASSED!");
    }
}
