package com.novisvet.limbo;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Менеджер реальных скачанных карт SkyWars (HiveMC Oriental, Bones, Spire + Classic SkyWars-2):
 * - Загружает отдельный мир для каждой карты (без конфликтов и автосохранения)
 * - Мгновенно сканирует все реальные сундуки (TileEntities) в радиусе 6 чанков от спавна
 * - Разделяет сундуки на мид-сундуки и островные сундуки, кластеризует острова для спавнов игроков
 * - Ведёт журнал изменённых блоков и делает мгновенный 100% откат карты после каждого раунда!
 */
public class SkyWarsWorldManager {

    public static class ClassifiedChests {
        public final List<int[]> midChests = new ArrayList<>();
        public final List<int[]> islandChests = new ArrayList<>();
        public final List<int[]> islandCenters = new ArrayList<>();
    }

    private final MinigamesManager hub;
    private final Map<String, World> loadedWorlds = new HashMap<>();
    private final Map<Location, BlockData> originalBlocks = new LinkedHashMap<>();
    private World activeWorld;

    public SkyWarsWorldManager(MinigamesManager hub) {
        this.hub = hub;
    }

    // --- Чистые тестируемые методы ---

    public static String worldNameFor(ArenaBuilder.SkyWarsTheme theme) {
        if (theme == null) return "world_sw_oriental";
        return switch (theme) {
            case SAKURA -> "world_sw_oriental";
            case VOLCANO -> "world_sw_bones";
            case FROST_PALACE -> "world_sw_spire";
            case SKY_GARDENS -> "world_sw_classic";
            case MARIO -> "world_sw_mario";
        };
    }

    public static String mapDisplayName(ArenaBuilder.SkyWarsTheme theme) {
        if (theme == null) return "§d🌸 Oriental (HiveMC)";
        return switch (theme) {
            case SAKURA -> "§d🌸 Oriental (HiveMC)";
            case VOLCANO -> "§f☠ Bones (HiveMC)";
            case FROST_PALACE -> "§b🗼 Spire (HiveMC)";
            case SKY_GARDENS -> "§a🏝 Classic SkyWars";
            case MARIO -> "§c🍄 Super Mario (Clean)";
        };
    }

    public static ClassifiedChests classifyChests(List<int[]> allChests) {
        ClassifiedChests res = new ClassifiedChests();
        if (allChests == null || allChests.isEmpty()) return res;

        double cx = 0, cz = 0;
        for (int[] c : allChests) {
            cx += c[0];
            cz += c[2];
        }
        cx /= allChests.size();
        cz /= allChests.size();

        double maxDist = 0;
        for (int[] c : allChests) {
            double d = Math.hypot(c[0] - cx, c[2] - cz);
            if (d > maxDist) maxDist = d;
        }
        double midThreshold = Math.max(12.0, maxDist * 0.52);

        for (int[] c : allChests) {
            double d = Math.hypot(c[0] - cx, c[2] - cz);
            if (d <= midThreshold) {
                res.midChests.add(c);
            } else {
                res.islandChests.add(c);
            }
        }

        // Кластеризуем островные сундуки в отдельные острова (радиус кластера 12 блоков)
        List<int[]> source = res.islandChests.isEmpty() ? res.midChests : res.islandChests;
        for (int[] c : source) {
            boolean merged = false;
            for (int[] ic : res.islandCenters) {
                if (Math.hypot(c[0] - ic[0], c[2] - ic[2]) <= 12.0) {
                    merged = true;
                    break;
                }
            }
            if (!merged) {
                res.islandCenters.add(new int[]{c[0], c[1], c[2]});
            }
        }
        return res;
    }

    // --- Загрузка мира, сканер карты и откат блоков ---

    public boolean hasDownloadedWorld(ArenaBuilder.SkyWarsTheme theme) {
        String name = worldNameFor(theme);
        if (Bukkit.getWorld(name) != null) return true;
        File container = Bukkit.getWorldContainer();
        if (new File(new File(container, name), "level.dat").isFile()) return true;
        // Paper 26.2 мигрирует кастомные миры в <mainWorld>/dimensions/minecraft/<name>/
        if (new File(container, "world_parkour/dimensions/minecraft/" + name).isDirectory()) return true;
        if (new File(container, "world/dimensions/minecraft/" + name).isDirectory()) return true;
        return false;
    }

    public World getOrLoadWorld(ArenaBuilder.SkyWarsTheme theme) {
        String name = worldNameFor(theme);
        World w = loadedWorlds.get(name);
        if (w != null) return w;
        w = Bukkit.getWorld(name);
        if (w == null) {
            WorldCreator wc = new WorldCreator(name);
            wc.generator(new VoidChunkGenerator());
            wc.generateStructures(false);
            w = wc.createWorld();
        }
        if (w != null) {
            w.setKeepSpawnInMemory(false);
            w.setAutoSave(false);
            hub.configureNoMobsWorld(w);
            loadedWorlds.put(name, w);
        }
        return w;
    }

    public void recordOriginalBlock(Block b) {
        if (b == null || activeWorld == null || !b.getWorld().equals(activeWorld)) return;
        Location key = b.getLocation().toBlockLocation();
        originalBlocks.putIfAbsent(key, b.getBlockData().clone());
    }

    public void recordOriginalBlockData(Block b, BlockData originalData) {
        if (b == null || originalData == null || activeWorld == null || !b.getWorld().equals(activeWorld)) return;
        Location key = b.getLocation().toBlockLocation();
        originalBlocks.putIfAbsent(key, originalData.clone());
    }

    public void rollbackActiveWorld() {
        if (activeWorld != null) {
            // 1. Очищаем валяющиеся предметы, стрелы и TNT
            for (Entity ent : activeWorld.getEntities()) {
                if (ent instanceof Item || ent instanceof Projectile || ent instanceof TNTPrimed) {
                    ent.remove();
                }
            }
            // 2. Восстанавливаем все изменённые игроками блоки
            for (Map.Entry<Location, BlockData> entry : originalBlocks.entrySet()) {
                Block b = entry.getKey().getBlock();
                if (b.getType() == Material.CHEST && b.getState() instanceof Chest ch) {
                    ch.getBlockInventory().clear();
                }
                b.setBlockData(entry.getValue(), false);
            }
        }
        originalBlocks.clear();
    }

    public ArenaBuilder.SkyWarsLayout prepareMap(ArenaBuilder.SkyWarsTheme theme) {
        rollbackActiveWorld();
        World w = getOrLoadWorld(theme);
        if (w == null) return null;
        activeWorld = w;

        // Очищаем мусор-дропы в мире перед началом
        for (Entity ent : w.getEntities()) {
            if (ent instanceof Item || ent instanceof Projectile || ent instanceof TNTPrimed) {
                ent.remove();
            }
        }

        Location sp = w.getSpawnLocation();
        if (theme == ArenaBuilder.SkyWarsTheme.MARIO) {
            // Замок Пич и все грибные острова находятся вокруг (10, 95, -20), а тех-площадка автора далеко на Z=-192
            sp = new Location(w, 10.5, 95.0, -20.5);
        }
        int centerCx = sp.getBlockX() >> 4;
        int centerCz = sp.getBlockZ() >> 4;
        int scanRadius = (theme == ArenaBuilder.SkyWarsTheme.MARIO) ? 6 : 8;

        List<int[]> foundChests = new ArrayList<>();
        int minY = 256;
        int maxY = 0;

        for (int dcx = -scanRadius; dcx <= scanRadius; dcx++) {
            for (int dcz = -scanRadius; dcz <= scanRadius; dcz++) {
                Chunk ch = w.getChunkAt(centerCx + dcx, centerCz + dcz);
                for (BlockState bs : ch.getTileEntities()) {
                    if (bs instanceof Chest chest) {
                        chest.getBlockInventory().clear();
                        int bx = bs.getX(), by = bs.getY(), bz = bs.getZ();
                        foundChests.add(new int[]{bx, by, bz});
                        if (by < minY) minY = by;
                        if (by > maxY) maxY = by;
                    }
                }
            }
        }

        ClassifiedChests classified = classifyChests(foundChests);
        int voidY = foundChests.isEmpty() ? 0 : Math.max(-55, minY - 25);
        int specY = foundChests.isEmpty() ? sp.getBlockY() + 18 : maxY + 18;
        Location specLoc = new Location(w, sp.getBlockX() + 0.5, specY, sp.getBlockZ() + 0.5);
        ArenaBuilder.SkyWarsLayout layout = new ArenaBuilder.SkyWarsLayout(specLoc, voidY);

        for (int[] c : classified.midChests) {
            layout.midChests.add(new Location(w, c[0], c[1], c[2]));
        }
        for (int[] c : classified.islandChests) {
            layout.islandChests.add(new Location(w, c[0], c[1], c[2]));
        }
        // Точки спавна игроков: строго над твёрдым блоком острова (чтобы не падать в пустоту при открытии клетки!)
        for (int[] ic : classified.islandCenters) {
            int sx = ic[0], sz = ic[2];
            int topY = w.getHighestBlockYAt(sx, sz);
            // Если прямо над сундуком пустота/воздух — ищем ближайший твёрдый блок в радиусе 2
            if (!w.getBlockAt(sx, topY, sz).getType().isSolid()) {
                outer:
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        int ty = w.getHighestBlockYAt(sx + dx, sz + dz);
                        if (ty > voidY + 10 && w.getBlockAt(sx + dx, ty, sz + dz).getType().isSolid()) {
                            sx += dx;
                            sz += dz;
                            topY = ty;
                            break outer;
                        }
                    }
                }
            }
            int spawnY = Math.max(ic[1] + 2, topY + 2);
            Location cageCenter = new Location(w, sx + 0.5, spawnY, sz + 0.5);
            layout.spawnCages.add(cageCenter);
            buildTemporaryCage(w, sx, spawnY, sz);
        }

        // Если вдруг на карте не нашлось сундуков — фоллбэк на 8 точек по кругу от спавна
        if (layout.spawnCages.isEmpty()) {
            int[][] offs = ArenaBuilder.computeIslandOffsets(8, 28);
            for (int[] o : offs) {
                int sx = sp.getBlockX() + o[0];
                int sz = sp.getBlockZ() + o[1];
                int sy = Math.max(sp.getBlockY() + 4, w.getHighestBlockYAt(sx, sz) + 3);
                layout.spawnCages.add(new Location(w, sx + 0.5, sy, sz + 0.5));
                buildTemporaryCage(w, sx, sy, sz);
            }
        }
        return layout;
    }

    private void buildTemporaryCage(World w, int cx, int cy, int cz) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 2; dy++) {
                    boolean shell = (dy == -1) || (Math.abs(dx) == 1 || Math.abs(dz) == 1);
                    Block b = w.getBlockAt(cx + dx, cy + dy, cz + dz);
                    recordOriginalBlock(b);
                    b.setType(shell ? Material.LIGHT_BLUE_STAINED_GLASS : Material.AIR, false);
                }
            }
        }
    }

    public void openCages(ArenaBuilder.SkyWarsLayout layout) {
        if (layout == null) return;
        for (Location loc : layout.spawnCages) {
            World w = loc.getWorld();
            if (w == null) continue;
            int cx = loc.getBlockX(), cy = loc.getBlockY(), cz = loc.getBlockZ();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = -1; dy <= 2; dy++) {
                        Block b = w.getBlockAt(cx + dx, cy + dy, cz + dz);
                        if (b.getType() == Material.LIGHT_BLUE_STAINED_GLASS) {
                            b.setType(Material.AIR, false);
                        }
                    }
                }
            }
        }
    }

    public boolean isManagedWorld(World w) {
        return w != null && activeWorld != null && w.equals(activeWorld);
    }
}
