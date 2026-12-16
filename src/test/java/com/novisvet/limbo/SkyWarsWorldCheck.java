package com.novisvet.limbo;

import java.util.ArrayList;
import java.util.List;

/**
 * TDD-тесты для SkyWarsWorldManager:
 * - Маппинг 4 тем на 4 реальных скачанных мира (world_sw_oriental, world_sw_bones, world_sw_spire, world_sw_classic)
 * - Кластеризация сундуков в отдельные острова-спавны (радиус 12 блоков)
 * - Разделение сундуков на мид-сундуки и островные сундуки
 */
public class SkyWarsWorldCheck {

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAIL: " + msg);
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + msg + " | expected=" + expected + ", actual=" + actual);
        }
    }

    public static void main(String[] args) {
        // 1. World names mapping
        assertEquals("world_sw_oriental", SkyWarsWorldManager.worldNameFor(ArenaBuilder.SkyWarsTheme.SAKURA), "SAKURA -> world_sw_oriental");
        assertEquals("world_sw_bones", SkyWarsWorldManager.worldNameFor(ArenaBuilder.SkyWarsTheme.VOLCANO), "VOLCANO -> world_sw_bones");
        assertEquals("world_sw_spire", SkyWarsWorldManager.worldNameFor(ArenaBuilder.SkyWarsTheme.FROST_PALACE), "FROST_PALACE -> world_sw_spire");
        assertEquals("world_sw_classic", SkyWarsWorldManager.worldNameFor(ArenaBuilder.SkyWarsTheme.SKY_GARDENS), "SKY_GARDENS -> world_sw_classic");
        assertEquals("world_sw_mario", SkyWarsWorldManager.worldNameFor(ArenaBuilder.SkyWarsTheme.MARIO), "MARIO -> world_sw_mario");

        // 2. Mid vs Island chest classification + island clustering
        List<int[]> chests = new ArrayList<>();
        // 4 mid chests near (0, 80, 0)
        chests.add(new int[]{2, 80, 2});
        chests.add(new int[]{-2, 80, 2});
        chests.add(new int[]{2, 80, -2});
        chests.add(new int[]{-2, 80, -2});
        // 4 islands at radius 35, each with 2 chests 3 blocks apart
        int[][] islands = {{35, 0}, {-35, 0}, {0, 35}, {0, -35}};
        for (int[] isl : islands) {
            chests.add(new int[]{isl[0], 82, isl[1]});
            chests.add(new int[]{isl[0] + 2, 82, isl[1] + 1});
        }

        SkyWarsWorldManager.ClassifiedChests classified = SkyWarsWorldManager.classifyChests(chests);
        assertEquals(4, classified.midChests.size(), "Should detect 4 mid chests");
        assertEquals(8, classified.islandChests.size(), "Should detect 8 island chests");
        assertEquals(4, classified.islandCenters.size(), "Should cluster 8 island chests into 4 distinct spawn islands");

        System.out.println("SkyWarsWorldCheck PASSED!");
    }
}
