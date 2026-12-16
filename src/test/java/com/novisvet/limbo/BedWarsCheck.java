package com.novisvet.limbo;

import java.util.EnumMap;
import java.util.Map;

public class BedWarsCheck {

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAILED: " + msg);
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAILED: " + msg + " | expected=" + expected + ", actual=" + actual);
        }
    }

    public static void main(String[] args) {
        // 1. Balanced team assignment for 2, 3, 4, 6 players
        BedWarsManager.BwTeam[] assign4 = BedWarsManager.assignTeamsBalanced(4);
        assertEquals(4, assign4.length, "4 players -> 4 assignments");
        assertEquals(BedWarsManager.BwTeam.RED, assign4[0], "p0 RED");
        assertEquals(BedWarsManager.BwTeam.BLUE, assign4[1], "p1 BLUE");
        assertEquals(BedWarsManager.BwTeam.GREEN, assign4[2], "p2 GREEN");
        assertEquals(BedWarsManager.BwTeam.YELLOW, assign4[3], "p3 YELLOW");

        BedWarsManager.BwTeam[] assign2 = BedWarsManager.assignTeamsBalanced(2);
        assertTrue(assign2[0] != assign2[1], "2 players must be on opposite teams");

        // 2. Friendly fire & bed breaking rules
        assertTrue(!BedWarsManager.canDamageTeam(BedWarsManager.BwTeam.RED, BedWarsManager.BwTeam.RED), "Same team cannot damage each other");
        assertTrue(BedWarsManager.canDamageTeam(BedWarsManager.BwTeam.RED, BedWarsManager.BwTeam.BLUE), "Different teams can fight");
        assertTrue(!BedWarsManager.canBreakBed(BedWarsManager.BwTeam.RED, BedWarsManager.BwTeam.RED), "Cannot break own bed");
        assertTrue(BedWarsManager.canBreakBed(BedWarsManager.BwTeam.BLUE, BedWarsManager.BwTeam.RED), "Enemy can break bed");

        // 3. Win condition check
        Map<BedWarsManager.BwTeam, Integer> alive = new EnumMap<>(BedWarsManager.BwTeam.class);
        alive.put(BedWarsManager.BwTeam.RED, 1);
        alive.put(BedWarsManager.BwTeam.BLUE, 1);
        assertEquals(null, BedWarsManager.findWinningTeam(alive), "2 teams alive -> no winner yet");
        alive.put(BedWarsManager.BwTeam.BLUE, 0);
        assertEquals(BedWarsManager.BwTeam.RED, BedWarsManager.findWinningTeam(alive), "Only RED alive -> RED wins");

        // 4. Protection upgrade cost scaling (Level 0->1: 2, 1->2: 4, 2->3: 8, max: -1)
        assertEquals(2, BedWarsManager.protectionUpgradeCost(0), "Prot 1 costs 2 diamonds");
        assertEquals(4, BedWarsManager.protectionUpgradeCost(1), "Prot 2 costs 4 diamonds");
        assertEquals(8, BedWarsManager.protectionUpgradeCost(2), "Prot 3 costs 8 diamonds");
        assertEquals(-1, BedWarsManager.protectionUpgradeCost(3), "Prot 3 is max");

        // 5. Pickaxe & Axe 4-tier upgrade & respawn downgrade rules (Hypixel BedWars style)
        assertEquals(10, BedWarsManager.toolNextCost(0), "Tier 1 costs 10 iron");
        assertEquals(10, BedWarsManager.toolNextCost(1), "Tier 2 costs 10 iron");
        assertEquals(3, BedWarsManager.toolNextCost(2), "Tier 3 costs 3 gold");
        assertEquals(6, BedWarsManager.toolNextCost(3), "Tier 4 (Diamond!) costs 6 gold");
        assertEquals(-1, BedWarsManager.toolNextCost(4), "Tier 4 is max");
        assertEquals(0, BedWarsManager.downgradeToolOnDeath(0), "No tool stays 0");
        assertEquals(1, BedWarsManager.downgradeToolOnDeath(1), "Wood tool stays Wood (min 1)");
        assertEquals(3, BedWarsManager.downgradeToolOnDeath(4), "Diamond drops to Gold on death");

        // 6. Armor never downgrades & map blocks are breakable (except protected chests/gens)
        assertTrue(BedWarsManager.canUpgradeArmor(0, 1), "Leather -> Chainmail allowed");
        assertTrue(BedWarsManager.canUpgradeArmor(1, 3), "Chainmail -> Diamond allowed");
        assertTrue(!BedWarsManager.canUpgradeArmor(3, 2), "Diamond -> Iron downgrade blocked");
        assertTrue(!BedWarsManager.canUpgradeArmor(3, 3), "Diamond -> Diamond duplicate blocked");
        assertTrue(BedWarsManager.isBreakableMapBlock("STONE_BRICKS"), "Stone bricks breakable");
        assertTrue(BedWarsManager.isBreakableMapBlock("SMOOTH_STONE"), "Smooth stone breakable");
        assertTrue(!BedWarsManager.isBreakableMapBlock("ENDER_CHEST"), "Ender chest protected");
        assertTrue(!BedWarsManager.isBreakableMapBlock("DIAMOND_BLOCK"), "Diamond gen block protected");

        // 7. Arena base offsets: 4 cardinal bases at distance 42 + 4 diagonal diamond islands
        assertEquals(4, BedWarsArenaBuilder.BASE_DIRS.length, "4 team bases");
        assertEquals(4, BedWarsArenaBuilder.DIAMOND_DIRS.length, "4 diamond islands");

        System.out.println("BedWarsCheck: OK");
    }
}
