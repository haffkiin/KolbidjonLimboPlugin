package com.novisvet.limbo;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Процедурный строитель красивых CubeCraft-стиль карт SkyWars (Сакура-Цитадель и Огненный Вулкан)
 * и арен для TNT Run, Sumo, Mace FFA и Spleef в пустом мире world_minigames.
 */
public final class ArenaBuilder {

    public static final double TNT_PLAYABLE_RADIUS = 14.3;
    public static final double TNT_WALL_OUTER_RADIUS = 15.5;
    public static final int TNT_WALL_HEIGHT = 4;

    public static final double SPLEEF_PLAYABLE_RADIUS = 12.5;
    public static final double SPLEEF_WALL_OUTER_RADIUS = 14.0;
    public static final int SPLEEF_WALL_HEIGHT = 4;

    private ArenaBuilder() {}

    public static boolean isInsidePlayableCircle(double dx, double dz, double playableRadius) {
        return Math.hypot(dx, dz) <= playableRadius;
    }

    public static Material tntRunWallBlockAt(double dist, int dyFromFloor) {
        if (dist <= TNT_PLAYABLE_RADIUS || dist > TNT_WALL_OUTER_RADIUS) return null;
        if (dyFromFloor == -1) return Material.QUARTZ_BLOCK;
        if (dyFromFloor >= 0 && dyFromFloor < TNT_WALL_HEIGHT) return Material.LIGHT_BLUE_STAINED_GLASS;
        if (dyFromFloor >= TNT_WALL_HEIGHT && dyFromFloor < TNT_WALL_HEIGHT + 3) return Material.BARRIER;
        return null;
    }

    public static Material spleefWallBlockAt(double dist, int dyFromFloor) {
        if (dist <= SPLEEF_PLAYABLE_RADIUS || dist > SPLEEF_WALL_OUTER_RADIUS) return null;
        if (dyFromFloor == -1) return Material.PACKED_ICE;
        if (dyFromFloor >= 0 && dyFromFloor < SPLEEF_WALL_HEIGHT) return Material.BLUE_STAINED_GLASS;
        if (dyFromFloor >= SPLEEF_WALL_HEIGHT && dyFromFloor < SPLEEF_WALL_HEIGHT + 3) return Material.BARRIER;
        return null;
    }

    public enum SkyWarsTheme {
        SAKURA("§d🌸 Сакура-Цитадель", Material.GRASS_BLOCK, Material.DIRT, Material.STONE, Material.DEEPSLATE_BRICKS,
                Material.CHERRY_LOG, Material.CHERRY_LEAVES, Material.QUARTZ_PILLAR, Material.LANTERN, Material.WATER),
        VOLCANO("§c🌋 Огненный Вулкан", Material.CRIMSON_NYLIUM, Material.NETHERRACK, Material.BASALT, Material.POLISHED_BLACKSTONE_BRICKS,
                Material.CRIMSON_STEM, Material.NETHER_WART_BLOCK, Material.OBSIDIAN, Material.SHROOMLIGHT, Material.LAVA),
        FROST_PALACE("§b❄ Ледяной Дворец", Material.SNOW_BLOCK, Material.PACKED_ICE, Material.BLUE_ICE, Material.PRISMARINE_BRICKS,
                Material.SPRUCE_LOG, Material.SPRUCE_LEAVES, Material.QUARTZ_PILLAR, Material.SEA_LANTERN, Material.WATER),
        SKY_GARDENS("§a🌿 Небесные Сады", Material.MOSS_BLOCK, Material.DIRT, Material.CALCITE, Material.SMOOTH_QUARTZ,
                Material.OAK_LOG, Material.AZALEA_LEAVES, Material.QUARTZ_BLOCK, Material.GLOWSTONE, Material.WATER),
        MARIO("§c🍄 Super Mario (Clean)", Material.RED_WOOL, Material.DIRT, Material.BRICKS, Material.GOLD_BLOCK,
                Material.OAK_LOG, Material.OAK_LEAVES, Material.QUARTZ_BLOCK, Material.GLOWSTONE, Material.WATER);

        public final String displayName;
        public final Material topBlock, subBlock, rockBlock, brickBlock, logBlock, leafBlock, pillarBlock, lightBlock, liquidBlock;

        SkyWarsTheme(String displayName, Material topBlock, Material subBlock, Material rockBlock, Material brickBlock,
                     Material logBlock, Material leafBlock, Material pillarBlock, Material lightBlock, Material liquidBlock) {
            this.displayName = displayName;
            this.topBlock = topBlock;
            this.subBlock = subBlock;
            this.rockBlock = rockBlock;
            this.brickBlock = brickBlock;
            this.logBlock = logBlock;
            this.leafBlock = leafBlock;
            this.pillarBlock = pillarBlock;
            this.lightBlock = lightBlock;
            this.liquidBlock = liquidBlock;
        }
    }

    public static class SkyWarsLayout {
        public final List<Location> spawnCages = new ArrayList<>();
        public final List<Location> islandChests = new ArrayList<>();
        public final List<Location> midChests = new ArrayList<>();
        public final Location spectatorSpawn;
        public final int voidY;

        public SkyWarsLayout(Location spectatorSpawn, int voidY) {
            this.spectatorSpawn = spectatorSpawn;
            this.voidY = voidY;
        }
    }

    public static int[][] computeIslandOffsets(int count, int radius) {
        int[][] res = new int[count][2];
        for (int i = 0; i < count; i++) {
            double angle = (2.0 * Math.PI * i) / count;
            res[i][0] = (int) Math.round(Math.cos(angle) * radius);
            res[i][1] = (int) Math.round(Math.sin(angle) * radius);
        }
        return res;
    }

    /**
     * Полностью перестраивает карту SkyWars в заданной зоне (originX, originZ) — мгновенный чистый ресет!
     */
    public static SkyWarsLayout buildSkyWarsMap(World w, int ox, int oz, SkyWarsTheme theme) {
        int baseY = 90;
        // 1. Очистка всех валяющихся предметов, стрел и TNT в зоне SkyWars
        for (Entity ent : w.getEntities()) {
            Location el = ent.getLocation();
            if (Math.abs(el.getX() - ox) <= 85 && Math.abs(el.getZ() - oz) <= 85) {
                if (ent instanceof Item || ent instanceof Projectile || ent instanceof TNTPrimed) {
                    ent.remove();
                }
            }
        }
        // 2. Полная очистка области арены (радиус 60, Y 55..155) + очистка сундуков без дропа лута
        for (int dx = -60; dx <= 60; dx++) {
            for (int dz = -60; dz <= 60; dz++) {
                if (dx * dx + dz * dz > 60 * 60) continue;
                for (int y = 55; y <= 155; y++) {
                    Block b = w.getBlockAt(ox + dx, y, oz + dz);
                    Material m = b.getType();
                    if (m != Material.AIR) {
                        if (m == Material.CHEST && b.getState() instanceof Chest ch) {
                            ch.getBlockInventory().clear();
                        }
                        b.setType(Material.AIR, false);
                    }
                }
            }
        }

        SkyWarsLayout layout = new SkyWarsLayout(new Location(w, ox + 0.5, baseY + 24, oz + 0.5), 60);
        Random rnd = new Random(theme.ordinal() * 777L + 42L);

        // 2. Центральный многоуровневый остров (Mid Citadel)
        buildFloatingIslandBase(w, ox, baseY, oz, 12, 13, theme, rnd);
        // Декор центра: 4 колонны + павильон + маяк + 6 топ-сундуков
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                if (Math.abs(dx) == 5 || Math.abs(dz) == 5) {
                    w.getBlockAt(ox + dx, baseY, oz + dz).setType(theme.brickBlock, false);
                }
            }
        }
        int[][] pillars = {{-5, -5}, {-5, 5}, {5, -5}, {5, 5}};
        for (int[] p : pillars) {
            for (int y = 1; y <= 7; y++) {
                w.getBlockAt(ox + p[0], baseY + y, oz + p[1]).setType(theme.pillarBlock, false);
            }
            w.getBlockAt(ox + p[0], baseY + 8, oz + p[1]).setType(theme.lightBlock, false);
        }
        // Крыша-перекрестие над центром
        for (int i = -5; i <= 5; i++) {
            w.getBlockAt(ox + i, baseY + 8, oz - 5).setType(theme.brickBlock, false);
            w.getBlockAt(ox + i, baseY + 8, oz + 5).setType(theme.brickBlock, false);
            w.getBlockAt(ox - 5, baseY + 8, oz + i).setType(theme.brickBlock, false);
            w.getBlockAt(ox + 5, baseY + 8, oz + i).setType(theme.brickBlock, false);
        }
        // Центральный алтарь с маяком и золотыми блоками
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                w.getBlockAt(ox + dx, baseY, oz + dz).setType(Material.GOLD_BLOCK, false);
            }
        }
        w.getBlockAt(ox, baseY + 1, oz).setType(Material.BEACON, false);
        w.getBlockAt(ox, baseY + 2, oz).setType(theme == SkyWarsTheme.SAKURA ? Material.MAGENTA_STAINED_GLASS : Material.ORANGE_STAINED_GLASS, false);

        // 6 центральных сундуков (4 вокруг алтаря + 2 на втором уровне)
        int[][] midChestCoords = {{3, 0, 1}, {-3, 0, 1}, {0, 3, 1}, {0, -3, 1}, {8, 0, 1}, {-8, 0, 1}};
        for (int[] c : midChestCoords) {
            Block cb = w.getBlockAt(ox + c[0], baseY + c[2], oz + c[1]);
            cb.setType(Material.CHEST, false);
            layout.midChests.add(cb.getLocation());
        }

        // 3. 4 промежуточных острова (Sub-Mid) с чаровальней/наковальней и сундуками
        int[][] subMids = computeIslandOffsets(4, 22);
        for (int i = 0; i < subMids.length; i++) {
            int sx = ox + subMids[i][0];
            int sz = oz + subMids[i][1];
            buildFloatingIslandBase(w, sx, baseY + 1, sz, 5, 7, theme, rnd);
            w.getBlockAt(sx, baseY + 2, sz).setType(i % 2 == 0 ? Material.ENCHANTING_TABLE : Material.ANVIL, false);
            Block c1 = w.getBlockAt(sx + 2, baseY + 2, sz);
            c1.setType(Material.CHEST, false);
            layout.midChests.add(c1.getLocation());
            Block c2 = w.getBlockAt(sx - 2, baseY + 2, sz);
            c2.setType(Material.CHEST, false);
            layout.islandChests.add(c2.getLocation());
            w.getBlockAt(sx, baseY + 2, sz + 2).setType(theme.lightBlock, false);
        }

        // 4. 8 стартовых островов с деревьями, рудами, 3 сундуками и стеклянными клетками
        int[][] spawns = computeIslandOffsets(8, 38);
        for (int i = 0; i < spawns.length; i++) {
            int ix = ox + spawns[i][0];
            int iz = oz + spawns[i][1];
            buildFloatingIslandBase(w, ix, baseY + 2, iz, 6, 9, theme, rnd);

            // Красивое дерево на краю острова
            int tx = ix + (spawns[i][0] >= 0 ? 2 : -2);
            int tz = iz + (spawns[i][1] >= 0 ? 2 : -2);
            buildTree(w, tx, baseY + 3, tz, theme);

            // Руды в основании острова (алмаз/железо)
            w.getBlockAt(ix, baseY + 1, iz).setType(Material.DIAMOND_ORE, false);
            w.getBlockAt(ix + 1, baseY + 1, iz).setType(Material.IRON_ORE, false);
            w.getBlockAt(ix - 1, baseY + 1, iz).setType(Material.IRON_ORE, false);

            // 3 сундука на острове (2 наверху, 1 чуть ниже в нише)
            Block ch1 = w.getBlockAt(ix - 2, baseY + 3, iz);
            Block ch2 = w.getBlockAt(ix, baseY + 3, iz - 2);
            Block ch3 = w.getBlockAt(ix + 1, baseY + 3, iz - 2);
            ch1.setType(Material.CHEST, false);
            ch2.setType(Material.CHEST, false);
            ch3.setType(Material.CHEST, false);
            layout.islandChests.add(ch1.getLocation());
            layout.islandChests.add(ch2.getLocation());
            layout.islandChests.add(ch3.getLocation());

            // Стеклянная клетка над островом (Y = baseY + 9)
            int cageY = baseY + 9;
            buildGlassCage(w, ix, cageY, iz, true);
            float yaw = (float) Math.toDegrees(Math.atan2(oz - iz, ox - ix)) - 90f;
            layout.spawnCages.add(new Location(w, ix + 0.5, cageY + 1.0, iz + 0.5, yaw, 8f));
        }

        return layout;
    }

    public static void buildGlassCage(World w, int cx, int cy, int cz, boolean create) {
        Material mat = create ? Material.LIGHT_BLUE_STAINED_GLASS : Material.AIR;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 3; dy++) {
                    boolean isCenter = (dx == 0 && dz == 0 && (dy == 1 || dy == 2));
                    if (!isCenter) {
                        w.getBlockAt(cx + dx, cy + dy, cz + dz).setType(mat, false);
                    }
                }
            }
        }
    }

    private static void buildFloatingIslandBase(World w, int cx, int topY, int cz, int radius, int depth, SkyWarsTheme theme, Random rnd) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double dist = Math.hypot(dx, dz);
                if (dist > radius + 0.4) continue;
                double norm = 1.0 - (dist / (radius + 0.5));
                int colDepth = Math.max(1, (int) Math.round(depth * norm * norm) + rnd.nextInt(2));
                w.getBlockAt(cx + dx, topY, cz + dz).setType(theme.topBlock, false);
                for (int d = 1; d <= colDepth; d++) {
                    Material m = (d <= 2) ? theme.subBlock : (rnd.nextDouble() < 0.25 ? theme.brickBlock : theme.rockBlock);
                    w.getBlockAt(cx + dx, topY - d, cz + dz).setType(m, false);
                }
            }
        }
    }

    private static void buildTree(World w, int x, int y, int z, SkyWarsTheme theme) {
        for (int dy = 0; dy < 5; dy++) {
            w.getBlockAt(x, y + dy, z).setType(theme.logBlock, false);
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = 3; dy <= 5; dy++) {
                    if (Math.abs(dx) + Math.abs(dz) <= (dy == 5 ? 2 : 3)) {
                        Block b = w.getBlockAt(x + dx, y + dy, z + dz);
                        if (b.getType() == Material.AIR) {
                            b.setType(theme.leafBlock, false);
                        }
                    }
                }
            }
        }
    }

    /**
     * 3-этажная арена для TNT Run (песок/красный песок/гравий поверх TNT).
     * Высокие стеклянные стены + барьеры сверху исключают возможность встать на стекло/бортик.
     */
    public static void buildTntRunArena(World w, int ox, int oz) {
        int[] floors = {96, 86, 76};
        Material[] tops = {Material.SAND, Material.RED_SAND, Material.GRAVEL};
        for (int dx = -17; dx <= 17; dx++) {
            for (int dz = -17; dz <= 17; dz++) {
                for (int y = 70; y <= 106; y++) {
                    Block b = w.getBlockAt(ox + dx, y, oz + dz);
                    if (b.getType() != Material.AIR) b.setType(Material.AIR, false);
                }
            }
        }
        for (int f = 0; f < floors.length; f++) {
            int fy = floors[f];
            for (int dx = -16; dx <= 16; dx++) {
                for (int dz = -16; dz <= 16; dz++) {
                    double d = Math.hypot(dx, dz);
                    if (d <= TNT_PLAYABLE_RADIUS) {
                        w.getBlockAt(ox + dx, fy, oz + dz).setType(tops[f], false);
                        w.getBlockAt(ox + dx, fy - 1, oz + dz).setType(Material.TNT, false);
                    } else if (d <= TNT_WALL_OUTER_RADIUS) {
                        for (int dy = -1; dy < TNT_WALL_HEIGHT + 3; dy++) {
                            Material m = tntRunWallBlockAt(d, dy);
                            if (m != null) {
                                w.getBlockAt(ox + dx, fy + dy, oz + dz).setType(m, false);
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Арена для Sumo / Knockback (красивая платформа с окантовкой).
     */
    public static void buildSumoArena(World w, int ox, int oz) {
        int y = 90;
        for (int dx = -11; dx <= 11; dx++) {
            for (int dz = -11; dz <= 11; dz++) {
                double d = Math.hypot(dx, dz);
                if (d <= 9.5) {
                    Material m;
                    if (d >= 8.2) m = Material.GOLD_BLOCK;
                    else if (d <= 2.2) m = Material.RED_CONCRETE;
                    else m = ((dx + dz) % 2 == 0) ? Material.QUARTZ_BLOCK : Material.SMOOTH_QUARTZ;
                    w.getBlockAt(ox + dx, y, oz + dz).setType(m, false);
                    w.getBlockAt(ox + dx, y - 1, oz + dz).setType(Material.DEEPSLATE_BRICKS, false);
                }
            }
        }
    }

    /**
     * Арена для Mace + Wind Charge FFA (26.2) с колоннами и слайм-батутами!
     */
    public static void buildMaceArena(World w, int ox, int oz) {
        int y = 90;
        for (int dx = -18; dx <= 18; dx++) {
            for (int dz = -18; dz <= 18; dz++) {
                double d = Math.hypot(dx, dz);
                if (d <= 17.5) {
                    Material m = (d >= 16.0) ? Material.WAXED_OXIDIZED_COPPER : ((dx + dz) % 2 == 0 ? Material.TUFF_BRICKS : Material.POLISHED_TUFF);
                    w.getBlockAt(ox + dx, y, oz + dz).setType(m, false);
                    w.getBlockAt(ox + dx, y - 1, oz + dz).setType(Material.DEEPSLATE_TILES, false);
                }
            }
        }
        // 4 батута из слизи по углам
        int[][] pads = {{8, 8}, {-8, 8}, {8, -8}, {-8, -8}};
        for (int[] p : pads) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    w.getBlockAt(ox + p[0] + dx, y, oz + p[1] + dz).setType(Material.SLIME_BLOCK, false);
                }
            }
        }
        // 4 высокие колонны-башни для прыжков с Булавой
        int[][] towers = {{11, 0}, {-11, 0}, {0, 11}, {0, -11}};
        for (int[] t : towers) {
            for (int dy = 1; dy <= 10; dy++) {
                w.getBlockAt(ox + t[0], y + dy, oz + t[1]).setType(Material.CHISELED_TUFF_BRICKS, false);
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    w.getBlockAt(ox + t[0] + dx, y + 10, oz + t[1] + dz).setType(Material.WAXED_COPPER_BULB, false);
                }
            }
        }
    }

    /**
     * 2-этажная снежная арена для Spleef!
     * Высокие стеклянные стены + барьеры сверху не дают стоять на бортике.
     */
    public static void buildSpleefArena(World w, int ox, int oz) {
        int[] floors = {94, 84};
        for (int dx = -16; dx <= 16; dx++) {
            for (int dz = -16; dz <= 16; dz++) {
                for (int y = 78; y <= 104; y++) {
                    Block b = w.getBlockAt(ox + dx, y, oz + dz);
                    if (b.getType() != Material.AIR) b.setType(Material.AIR, false);
                }
            }
        }
        for (int fy : floors) {
            for (int dx = -15; dx <= 15; dx++) {
                for (int dz = -15; dz <= 15; dz++) {
                    double d = Math.hypot(dx, dz);
                    if (d <= SPLEEF_PLAYABLE_RADIUS) {
                        w.getBlockAt(ox + dx, fy, oz + dz).setType(Material.SNOW_BLOCK, false);
                    } else if (d <= SPLEEF_WALL_OUTER_RADIUS) {
                        for (int dy = -1; dy < SPLEEF_WALL_HEIGHT + 3; dy++) {
                            Material m = spleefWallBlockAt(d, dy);
                            if (m != null) {
                                w.getBlockAt(ox + dx, fy + dy, oz + dz).setType(m, false);
                            }
                        }
                    }
                }
            }
        }
    }
}
