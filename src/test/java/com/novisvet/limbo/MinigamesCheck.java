package com.novisvet.limbo;

import org.bukkit.Material;
import org.bukkit.event.entity.CreatureSpawnEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class MinigamesCheck {

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAILED: " + msg);
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAILED: " + msg + " | expected=" + expected + ", actual=" + actual);
        }
    }

    public static void main(String[] args) {
        // 1. Loot voting tally (CubeCraft style: Basic / Normal / Overpowered)
        Map<UUID, SkyWarsLootAndKits.LootTier> votes = new HashMap<>();
        assertEquals(SkyWarsLootAndKits.LootTier.NORMAL, SkyWarsLootAndKits.resolveLootVote(votes), "Empty vote defaults to NORMAL");

        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();
        votes.put(p1, SkyWarsLootAndKits.LootTier.OVERPOWERED);
        votes.put(p2, SkyWarsLootAndKits.LootTier.OVERPOWERED);
        votes.put(p3, SkyWarsLootAndKits.LootTier.BASIC);
        assertEquals(SkyWarsLootAndKits.LootTier.OVERPOWERED, SkyWarsLootAndKits.resolveLootVote(votes), "OP wins 2-1");

        // 2. Modifier voting tally (Normal / Double Health / Low Gravity)
        Map<UUID, SkyWarsLootAndKits.GameModifier> modVotes = new HashMap<>();
        assertEquals(SkyWarsLootAndKits.GameModifier.STANDARD, SkyWarsLootAndKits.resolveModifierVote(modVotes), "Empty mod vote defaults to STANDARD");
        modVotes.put(p1, SkyWarsLootAndKits.GameModifier.DOUBLE_HEALTH);
        assertEquals(SkyWarsLootAndKits.GameModifier.DOUBLE_HEALTH, SkyWarsLootAndKits.resolveModifierVote(modVotes), "Double Health wins 1-0");

        // 3. Kit specs exist and have display names
        assertEquals(8, SkyWarsLootAndKits.Kit.values().length, "8 SkyWars kits");
        for (SkyWarsLootAndKits.Kit k : SkyWarsLootAndKits.Kit.values()) {
            assertTrue(k.displayName != null && !k.displayName.isBlank(), "Kit has displayName: " + k);
        }

        // 4. Spawn ring geometry (8 islands symmetrically around center)
        int[][] spawns = ArenaBuilder.computeIslandOffsets(8, 38);
        assertEquals(8, spawns.length, "8 spawn islands");
        for (int[] xy : spawns) {
            double dist = Math.hypot(xy[0], xy[1]);
            assertTrue(dist >= 36.0 && dist <= 40.0, "Island distance ~38: " + dist);
        }

        // 5. Sub-mid geometry (4 sub-mid islands around center)
        int[][] subMids = ArenaBuilder.computeIslandOffsets(4, 21);
        assertEquals(4, subMids.length, "4 sub-mid islands");

        // 6. Auto-return should pause during active SkyWars / TNT Run / Spleef match
        assertTrue(!KolbidjonLimboPlugin.shouldAutoReturn(true, false, true, 3, 2, true), "Active match blocks auto-return yank");
        assertTrue(KolbidjonLimboPlugin.shouldAutoReturn(true, false, true, 3, 2, false), "Lobby allows auto-return");

        // 7. Elimination match outcome logic (TNT Run / Spleef)
        assertEquals(MinigamesManager.MatchOutcome.CONTINUE,
                MinigamesManager.evaluateEliminationOutcome(3, 2), "3 started, 2 alive -> CONTINUE");
        assertEquals(MinigamesManager.MatchOutcome.WINNER_FOUND,
                MinigamesManager.evaluateEliminationOutcome(2, 1), "2 started, 1 alive -> WINNER_FOUND");
        assertEquals(MinigamesManager.MatchOutcome.WINNER_FOUND,
                MinigamesManager.evaluateEliminationOutcome(5, 1), "5 started, 1 alive -> WINNER_FOUND");
        assertEquals(MinigamesManager.MatchOutcome.DRAW,
                MinigamesManager.evaluateEliminationOutcome(2, 0), "2 started, 0 alive -> DRAW");
        assertEquals(MinigamesManager.MatchOutcome.CONTINUE,
                MinigamesManager.evaluateEliminationOutcome(1, 1), "1 started (solo), 1 alive -> CONTINUE");
        assertEquals(MinigamesManager.MatchOutcome.SOLO_FINISHED,
                MinigamesManager.evaluateEliminationOutcome(1, 0), "1 started (solo), 0 alive -> SOLO_FINISHED");

        // 8. TNT Run & Spleef anti-camping walls (tall glass + barrier cap, no walkable quartz/ice ledge)
        assertEquals(Material.QUARTZ_BLOCK, ArenaBuilder.tntRunWallBlockAt(14.9, -1), "TNT wall base trim under floor");
        assertEquals(Material.LIGHT_BLUE_STAINED_GLASS, ArenaBuilder.tntRunWallBlockAt(14.9, 0), "TNT wall starts at floor level (no ledge)");
        assertEquals(Material.LIGHT_BLUE_STAINED_GLASS, ArenaBuilder.tntRunWallBlockAt(14.9, 3), "TNT glass wall is 4 blocks tall");
        assertEquals(Material.BARRIER, ArenaBuilder.tntRunWallBlockAt(14.9, 4), "TNT wall capped with BARRIER so players cannot stand on glass");
        assertEquals(Material.BARRIER, ArenaBuilder.tntRunWallBlockAt(14.9, 6), "TNT barrier cap extends 3 blocks above glass");

        assertEquals(Material.PACKED_ICE, ArenaBuilder.spleefWallBlockAt(13.2, -1), "Spleef wall base trim under floor");
        assertEquals(Material.BLUE_STAINED_GLASS, ArenaBuilder.spleefWallBlockAt(13.2, 0), "Spleef wall starts at floor level (no ledge)");
        assertEquals(Material.BLUE_STAINED_GLASS, ArenaBuilder.spleefWallBlockAt(13.2, 3), "Spleef glass wall is 4 blocks tall");
        assertEquals(Material.BARRIER, ArenaBuilder.spleefWallBlockAt(13.2, 4), "Spleef wall capped with BARRIER");

        assertTrue(ArenaBuilder.isInsidePlayableCircle(0, 0, ArenaBuilder.TNT_PLAYABLE_RADIUS), "Center inside TNT arena");
        assertTrue(!ArenaBuilder.isInsidePlayableCircle(15.0, 0, ArenaBuilder.TNT_PLAYABLE_RADIUS), "Wall rim outside TNT playable circle");

        // 9. TNT Run hitbox sampling (center + 4 corners prevents edge camping)
        double[][] offsets = MinigamesManager.collectFootBlockOffsets();
        assertEquals(5, offsets.length, "5 foot sample points (center + 4 corners)");
        assertTrue(MinigamesManager.isTntRunBreakableFloor(Material.SAND), "SAND is breakable");
        assertTrue(MinigamesManager.isTntRunBreakableFloor(Material.RED_SAND), "RED_SAND is breakable");
        assertTrue(MinigamesManager.isTntRunBreakableFloor(Material.GRAVEL), "GRAVEL is breakable");
        assertTrue(!MinigamesManager.isTntRunBreakableFloor(Material.LIGHT_BLUE_STAINED_GLASS), "Glass is not breakable");

        // 10. Sumo / Mace void-kill attribution window
        assertTrue(MinigamesManager.shouldCreditLastAttacker(10_000L, 5_000L, 8_000L), "Hit 5s ago credits attacker");
        assertTrue(!MinigamesManager.shouldCreditLastAttacker(20_000L, 5_000L, 8_000L), "Hit 15s ago does not credit attacker");
        assertTrue(!MinigamesManager.shouldCreditLastAttacker(10_000L, 0L, 8_000L), "No previous hit does not credit");

        // 11. Block natural/hostile mob spawns everywhere on limbo/minigames server
        assertTrue(MinigamesManager.shouldBlockMobSpawn(CreatureSpawnEvent.SpawnReason.NATURAL), "Block NATURAL mob spawn");
        assertTrue(MinigamesManager.shouldBlockMobSpawn(CreatureSpawnEvent.SpawnReason.CHUNK_GEN), "Block CHUNK_GEN mob spawn");
        assertTrue(MinigamesManager.shouldBlockMobSpawn(CreatureSpawnEvent.SpawnReason.REINFORCEMENTS), "Block REINFORCEMENTS mob spawn");
        assertTrue(MinigamesManager.shouldBlockMobSpawn(CreatureSpawnEvent.SpawnReason.PATROL), "Block PATROL mob spawn");
        assertTrue(!MinigamesManager.shouldBlockMobSpawn(CreatureSpawnEvent.SpawnReason.CUSTOM), "Allow CUSTOM plugin entities");

        // 12. Parkour checkpoint persistence & safe trigger detection
        ParkourCheckpointStore.CheckpointData cp = new ParkourCheckpointStore.CheckpointData("world_parkour", 12.5, 74.0, -33.5, 90.0f, 5.0f, 7);
        String ser = cp.serialize();
        ParkourCheckpointStore.CheckpointData parsed = ParkourCheckpointStore.CheckpointData.deserialize(ser);
        assertTrue(parsed != null, "Checkpoint deserialize not null");
        assertEquals("world_parkour", parsed.world(), "world");
        assertEquals(7, parsed.level(), "level");
        assertTrue(Math.abs(parsed.x() - 12.5) < 0.001, "x roundtrip");
        assertTrue(Math.abs(parsed.y() - 74.0) < 0.001, "y roundtrip");
        assertTrue(ParkourCheckpointStore.isCheckpointTriggerBlock("LIGHT_WEIGHTED_PRESSURE_PLATE"), "gold pressure plate is checkpoint");
        assertTrue(ParkourCheckpointStore.isCheckpointTriggerBlock("EMERALD_BLOCK"), "emerald block is checkpoint");
        assertTrue(!ParkourCheckpointStore.isCheckpointTriggerBlock("WATER"), "water is not checkpoint");
        assertTrue(ParkourCheckpointStore.isSafeGroundName("STONE_BRICKS"), "stone bricks safe");
        assertTrue(!ParkourCheckpointStore.isSafeGroundName("WATER"), "water not safe");
        assertTrue(!ParkourCheckpointStore.isSafeGroundName("AIR"), "air not safe");

        // 13. Block Hielke datapack Saturation/Adventure interference in minigames
        assertTrue(MinigamesManager.shouldBlockParkourEffectInMode(MinigamesManager.Mode.SKYWARS), "Block parkour saturation in SkyWars");
        assertTrue(MinigamesManager.shouldBlockParkourEffectInMode(MinigamesManager.Mode.MACE_FFA), "Block parkour saturation in Mace FFA");
        assertTrue(MinigamesManager.shouldBlockParkourEffectInMode(MinigamesManager.Mode.SUMO), "Block parkour saturation in Sumo");
        assertTrue(!MinigamesManager.shouldBlockParkourEffectInMode(MinigamesManager.Mode.PARKOUR), "Allow parkour saturation in Parkour");

        System.out.println("MinigamesCheck: OK");
    }
}
