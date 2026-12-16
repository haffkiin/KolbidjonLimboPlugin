package com.novisvet.limbo;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Villager;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Процедурный строитель классической 4-командной арены BedWars (Красные, Синие, Зелёные, Жёлтые)
 * с базами, кроватями, кузницами-генераторами, 4 алмазными островами и центральным изумрудным островом.
 */
public final class BedWarsArenaBuilder {

    private BedWarsArenaBuilder() {}

    public static final int BW_OX = 2500;
    public static final int BW_OZ = 0;
    public static final int BASE_Y = 90;
    public static final int VOID_Y = 62;

    // 4 стороны света (N, S, E, W) на дистанции 42 блока от центра
    public static final int[][] BASE_DIRS = {
            {0, -42}, // RED (North)
            {0, 42},  // BLUE (South)
            {42, 0},  // GREEN (East)
            {-42, 0}  // YELLOW (West)
    };

    // 4 диагональных алмазных острова
    public static final int[][] DIAMOND_DIRS = {
            {28, -28}, {-28, -28}, {28, 28}, {-28, 28}
    };

    public static class TeamBase {
        public final Location spawnLoc;
        public final Location forgeLoc;
        public final Location bedHeadLoc;
        public final Location bedFootLoc;
        public final Location shopNpcLoc;
        public final Location upgradeNpcLoc;

        public TeamBase(Location spawnLoc, Location forgeLoc, Location bedHeadLoc, Location bedFootLoc,
                        Location shopNpcLoc, Location upgradeNpcLoc) {
            this.spawnLoc = spawnLoc;
            this.forgeLoc = forgeLoc;
            this.bedHeadLoc = bedHeadLoc;
            this.bedFootLoc = bedFootLoc;
            this.shopNpcLoc = shopNpcLoc;
            this.upgradeNpcLoc = upgradeNpcLoc;
        }
    }

    public static class BedWarsLayout {
        public final Map<BedWarsManager.BwTeam, TeamBase> bases = new EnumMap<>(BedWarsManager.BwTeam.class);
        public final List<Location> diamondGens = new ArrayList<>();
        public final List<Location> emeraldGens = new ArrayList<>();
        public final Location spectatorSpawn;

        public BedWarsLayout(Location spectatorSpawn) {
            this.spectatorSpawn = spectatorSpawn;
        }
    }

    public enum BedWarsTheme {
        WINTER_VILLAGE("§b❄ Зимняя Деревня", Material.SNOW_BLOCK, Material.PACKED_ICE, Material.SPRUCE_PLANKS, Material.SEA_LANTERN),
        SKY_CASTLES("§e☁ Небесные Замки", Material.SMOOTH_QUARTZ, Material.QUARTZ_BRICKS, Material.GOLD_BLOCK, Material.GLOWSTONE),
        MAGMA_BASTIONS("§c🌋 Вулканические Бастионы", Material.POLISHED_BLACKSTONE_BRICKS, Material.BASALT, Material.CRIMSON_PLANKS, Material.SHROOMLIGHT);

        public final String displayName;
        public final Material topBlock;
        public final Material subBlock;
        public final Material accentBlock;
        public final Material lightBlock;

        BedWarsTheme(String displayName, Material topBlock, Material subBlock, Material accentBlock, Material lightBlock) {
            this.displayName = displayName;
            this.topBlock = topBlock;
            this.subBlock = subBlock;
            this.accentBlock = accentBlock;
            this.lightBlock = lightBlock;
        }
    }

    public static BedWarsLayout buildArena(World w) {
        return buildArena(w, BedWarsTheme.WINTER_VILLAGE);
    }

    public static BedWarsLayout buildArena(World w, BedWarsTheme theme) {
        if (theme == null) theme = BedWarsTheme.WINTER_VILLAGE;
        // 1. Очищаем старые дропы и NPC в зоне BedWars
        for (Entity ent : w.getEntities()) {
            Location el = ent.getLocation();
            if (Math.abs(el.getX() - BW_OX) <= 64 && Math.abs(el.getZ() - BW_OZ) <= 64) {
                if (ent instanceof Item || ent instanceof Villager) {
                    ent.remove();
                }
            }
        }

        // 2. Очищаем блоки (радиус 58, Y 68..120) — включая сундуки без дропа содержимого
        for (int dx = -58; dx <= 58; dx++) {
            for (int dz = -58; dz <= 58; dz++) {
                if (dx * dx + dz * dz > 58 * 58) continue;
                for (int y = 68; y <= 120; y++) {
                    Block b = w.getBlockAt(BW_OX + dx, y, BW_OZ + dz);
                    Material m = b.getType();
                    if (m != Material.AIR) {
                        if (m == Material.CHEST && b.getState() instanceof org.bukkit.block.Chest ch) {
                            ch.getBlockInventory().clear();
                        }
                        b.setType(Material.AIR, false);
                    }
                }
            }
        }

        BedWarsLayout layout = new BedWarsLayout(new Location(w, BW_OX + 0.5, BASE_Y + 22, BW_OZ + 0.5));

        // 3. Центральный Изумрудный остров (Мид, радиус 12) в выбранной теме
        buildIslandDisk(w, BW_OX, BASE_Y, BW_OZ, 12, 9, theme.topBlock, theme.subBlock, theme.accentBlock);
        Material pillarMat = switch (theme) {
            case WINTER_VILLAGE -> Material.SPRUCE_LOG;
            case SKY_CASTLES -> Material.QUARTZ_PILLAR;
            case MAGMA_BASTIONS -> Material.POLISHED_BASALT;
        };
        // Декор центра: 4 колонны + крыша-перемычка + 4 изумрудных генератора
        int[][] midPillars = {{-5, -5}, {5, -5}, {-5, 5}, {5, 5}};
        for (int[] p : midPillars) {
            for (int dy = 1; dy <= 6; dy++) {
                w.getBlockAt(BW_OX + p[0], BASE_Y + dy, BW_OZ + p[1]).setType(pillarMat, false);
            }
            w.getBlockAt(BW_OX + p[0], BASE_Y + 7, BW_OZ + p[1]).setType(theme.lightBlock, false);
        }
        for (int i = -4; i <= 4; i++) {
            w.getBlockAt(BW_OX + i, BASE_Y + 6, BW_OZ - 5).setType(theme.accentBlock, false);
            w.getBlockAt(BW_OX + i, BASE_Y + 6, BW_OZ + 5).setType(theme.accentBlock, false);
            w.getBlockAt(BW_OX - 5, BASE_Y + 6, BW_OZ + i).setType(theme.accentBlock, false);
            w.getBlockAt(BW_OX + 5, BASE_Y + 6, BW_OZ + i).setType(theme.accentBlock, false);
        }
        w.getBlockAt(BW_OX, BASE_Y, BW_OZ).setType(theme.lightBlock, false);
        int[][] emCoords = {{0, -6}, {0, 6}, {6, 0}, {-6, 0}};
        for (int[] ec : emCoords) {
            w.getBlockAt(BW_OX + ec[0], BASE_Y, BW_OZ + ec[1]).setType(Material.EMERALD_BLOCK, false);
            layout.emeraldGens.add(new Location(w, BW_OX + ec[0] + 0.5, BASE_Y + 1.2, BW_OZ + ec[1] + 0.5));
        }

        // 4. 4 Алмазных острова
        for (int[] d : DIAMOND_DIRS) {
            int dx = BW_OX + d[0];
            int dz = BW_OZ + d[1];
            buildIslandDisk(w, dx, BASE_Y, dz, 5, 6, theme.topBlock, theme.subBlock, Material.DIAMOND_BLOCK);
            w.getBlockAt(dx, BASE_Y, dz).setType(Material.DIAMOND_BLOCK, false);
            w.getBlockAt(dx, BASE_Y + 4, dz).setType(theme.lightBlock, false);
            layout.diamondGens.add(new Location(w, dx + 0.5, BASE_Y + 1.2, dz + 0.5));
        }

        // 5. 4 Командные базы
        BedWarsManager.BwTeam[] teams = BedWarsManager.BwTeam.values();
        for (int i = 0; i < teams.length; i++) {
            BedWarsManager.BwTeam team = teams[i];
            int bx = BW_OX + BASE_DIRS[i][0];
            int bz = BW_OZ + BASE_DIRS[i][1];
            // Направление К центру
            int dirX = Integer.compare(BW_OX - bx, 0);
            int dirZ = Integer.compare(BW_OZ - bz, 0);
            // Перпендикуляр для расстановки торговцев слева/справа
            int sideX = -dirZ;
            int sideZ = dirX;

            // Платформа базы (радиус 7) в выбранной теме
            buildIslandDisk(w, bx, BASE_Y, bz, 7, 8, theme.topBlock, theme.subBlock, team.concrete);
            // Цветная окантовка по краю
            for (int x = -7; x <= 7; x++) {
                for (int z = -7; z <= 7; z++) {
                    double dist = Math.hypot(x, z);
                    if (dist >= 6.0 && dist <= 7.2) {
                        w.getBlockAt(bx + x, BASE_Y, bz + z).setType(team.concrete, false);
                    }
                }
            }

            // Кузница-генератор в тылу базы
            int fx = bx - dirX * 4;
            int fz = bz - dirZ * 4;
            w.getBlockAt(fx, BASE_Y, fz).setType(Material.IRON_BLOCK, false);
            w.getBlockAt(fx, BASE_Y + 1, fz).setType(Material.LIGHT_GRAY_CARPET, false);
            Location forgeLoc = new Location(w, fx + 0.5, BASE_Y + 1.3, fz + 0.5);

            // Кровать команды ближе к переднему краю базы (лицом к центру)
            int bedX = bx + dirX * 3;
            int bedZ = bz + dirZ * 3;
            int bedFootX = bedX + dirX;
            int bedFootZ = bedZ + dirZ;
            BlockFace bedFacing = toBlockFace(-dirX, -dirZ);
            placeBed(w, bedX, BASE_Y + 1, bedZ, bedFootX, BASE_Y + 1, bedFootZ, team.bedMat, bedFacing);

            // Сундук команды и Эндер-сундук
            w.getBlockAt(bx + sideX * 4, BASE_Y + 1, bz + sideZ * 4).setType(Material.CHEST, false);
            w.getBlockAt(bx - sideX * 4, BASE_Y + 1, bz - sideZ * 4).setType(Material.ENDER_CHEST, false);

            // 2 NPC-торговца по бокам базы
            float yawToCenter = (float) Math.toDegrees(Math.atan2(BW_OZ - bz, BW_OX - bx)) - 90f;
            Location shopLoc = new Location(w, bx + sideX * 4 - dirX + 0.5, BASE_Y + 1.0, bz + sideZ * 4 - dirZ + 0.5, yawToCenter, 0f);
            Location upgLoc = new Location(w, bx - sideX * 4 - dirX + 0.5, BASE_Y + 1.0, bz - sideZ * 4 - dirZ + 0.5, yawToCenter, 0f);
            spawnShopNpc(shopLoc, "§e§l🛒 Магазин", "bw_shop");
            spawnShopNpc(upgLoc, "§b§l⭐ Улучшения", "bw_upgrades");

            Location spawnLoc = new Location(w, bx - dirX * 1.5 + 0.5, BASE_Y + 1.2, bz - dirZ * 1.5 + 0.5, yawToCenter, 0f);
            layout.bases.put(team, new TeamBase(
                    spawnLoc, forgeLoc,
                    new Location(w, bedX, BASE_Y + 1, bedZ),
                    new Location(w, bedFootX, BASE_Y + 1, bedFootZ),
                    shopLoc, upgLoc
            ));
        }

        return layout;
    }

    private static void spawnShopNpc(Location loc, String title, String tag) {
        if (loc.getWorld() == null) return;
        Villager v = (Villager) loc.getWorld().spawnEntity(loc, EntityType.VILLAGER);
        v.setCustomName(title);
        v.setCustomNameVisible(true);
        v.setAI(false);
        v.setInvulnerable(true);
        v.setSilent(true);
        v.setRemoveWhenFarAway(false);
        v.addScoreboardTag(tag);
    }

    private static void placeBed(World w, int hx, int hy, int hz, int fx, int fy, int fz, Material bedMat, BlockFace facing) {
        Block foot = w.getBlockAt(fx, fy, fz);
        Block head = w.getBlockAt(hx, hy, hz);
        foot.setType(bedMat, false);
        if (foot.getBlockData() instanceof Bed b) {
            b.setPart(Bed.Part.FOOT);
            b.setFacing(facing);
            foot.setBlockData(b, false);
        }
        head.setType(bedMat, false);
        if (head.getBlockData() instanceof Bed b) {
            b.setPart(Bed.Part.HEAD);
            b.setFacing(facing);
            head.setBlockData(b, false);
        }
    }

    private static BlockFace toBlockFace(int dx, int dz) {
        if (dx > 0) return BlockFace.EAST;
        if (dx < 0) return BlockFace.WEST;
        if (dz > 0) return BlockFace.SOUTH;
        return BlockFace.NORTH;
    }

    private static void buildIslandDisk(World w, int cx, int topY, int cz, int radius, int depth,
                                        Material top, Material body, Material accent) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double dist = Math.hypot(dx, dz);
                if (dist > radius + 0.35) continue;
                double norm = 1.0 - (dist / (radius + 0.5));
                int colDepth = Math.max(1, (int) Math.round(depth * norm * norm));
                Material t = ((dx + dz) % 4 == 0 && dist < radius - 1) ? accent : top;
                w.getBlockAt(cx + dx, topY, cz + dz).setType(t, false);
                for (int d = 1; d <= colDepth; d++) {
                    w.getBlockAt(cx + dx, topY - d, cz + dz).setType(body, false);
                }
            }
        }
    }
}
