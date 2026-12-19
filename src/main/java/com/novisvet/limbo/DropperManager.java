package com.novisvet.limbo;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.CommandBlock;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Движок реальной скачанной карты Дроппера «The Drop 2» (Chocobodo, 10 уровней, Y=313 → Y=-63).
 * - Ноль датапаков, все командные блоки обезврежены (как в .mca, так и страховкой в ChunkLoadEvent)
 * - Собственный прогресс в dropper_progress.yml (НЕ задевает parkour_checkpoints.yml Паркур-Пирамиды!)
 * - Собственный Scoreboard (скрывает Level от датапака Parkour Pyramid)
 * - Если папка world_dropper_thedrop2 отсутствует, безопасно использует DropperArenaBuilder.
 */
public class DropperManager implements Listener {

    public static final String REAL_WORLD_NAME = "world_dropper_thedrop2";
    public static final String EASY_WORLD_NAME = "world_dropper_easiest";

    public enum DropperMap {
        THE_DROP_2("thedrop2", REAL_WORLD_NAME, "§b⬇ The Drop 2"),
        EASIEST("easiest", EASY_WORLD_NAME, "§a🪶 The Easiest Dropper");

        public final String id;
        public final String worldName;
        public final String displayName;

        DropperMap(String id, String worldName, String displayName) {
            this.id = id;
            this.worldName = worldName;
            this.displayName = displayName;
        }
    }

    public record EasyDropperLevel(
            int number,
            String name,
            String difficulty,
            Material icon,
            double spawnX,
            double spawnY,
            double spawnZ,
            double winX,
            double winY,
            double winZ,
            double winRadius,
            boolean requireWater
    ) {}

    public static final List<EasyDropperLevel> EASY_LEVELS = List.of(
            new EasyDropperLevel(1, "§d⚡ Радужный Тоннель", "§aОчень легко", Material.GLOWSTONE, 1009.5, 253.0, 465.5, 1027.0, 2.0, 61.0, 18.0, true),
            new EasyDropperLevel(2, "§7🤖 GLaDOS", "§aОчень легко", Material.IRON_BLOCK, 2000.5, 255.0, 98.5, 1994.0, 101.0, 88.0, 16.0, true),
            new EasyDropperLevel(3, "§b🖥 Игровой ПК", "§aОчень легко", Material.BLUE_CONCRETE, 1036.5, 169.0, 761.5, 991.0, 11.0, 843.0, 22.0, true),
            new EasyDropperLevel(4, "§2🌍 Маленький Мир", "§aЛегко", Material.GRASS_BLOCK, 560.5, 177.0, 1509.5, 476.0, 14.0, 1540.0, 36.0, true),
            new EasyDropperLevel(5, "§e🏙 Метрополис", "§aЛегко", Material.QUARTZ_BLOCK, 347.5, 250.0, -163.5, 354.0, 49.0, -173.0, 16.0, true),
            new EasyDropperLevel(6, "§5🪐 Солнечная Система", "§aЛегко", Material.END_STONE, 150.5, 256.0, 983.5, 187.0, 24.0, 968.0, 36.0, true),
            new EasyDropperLevel(7, "§c🔥 Незер", "§aЛегко", Material.NETHERRACK, 310.5, 253.0, 143.5, 315.0, 3.0, 141.0, 14.0, false),
            new EasyDropperLevel(8, "§d🎨 Пиксель-Арт", "§aЛегко", Material.LIME_WOOL, 300.5, 252.0, -2.5, 331.0, 3.0, 0.0, 16.0, false),
            new EasyDropperLevel(9, "§c🧬 Анатомия", "§eСредне", Material.RED_CONCRETE, 16.5, 254.0, -546.5, 16.0, 2.0, -536.0, 22.0, false),
            new EasyDropperLevel(10, "§6🌈 Радуга (Финал)", "§eСредне", Material.MAGENTA_WOOL, 616.5, 248.0, 14.5, 492.0, 22.0, 7.0, 24.0, false)
    );

    public record RealDropperLevel(
            int number,
            String name,
            String difficulty,
            Material icon,
            double spawnX,
            double spawnY,
            double spawnZ,
            int btnX,
            int btnY,
            int btnZ
    ) {}

    public static final List<RealDropperLevel> REAL_LEVELS = List.of(
            new RealDropperLevel(1, "§2🌲 Деревья (Trees)", "§aЛегко", Material.OAK_SAPLING, 75.5, 311.0, -4.5, 85, -62, 3),
            new RealDropperLevel(2, "§d🌈 Радуга (Rainbow)", "§aЛегко", Material.MAGENTA_WOOL, 75.5, 301.0, 90.5, 75, -62, 100),
            new RealDropperLevel(3, "§c🔴 Редстоун (Redstone)", "§aЛегко", Material.REDSTONE_BLOCK, 75.5, 310.0, -99.5, 73, -62, -94),
            new RealDropperLevel(4, "§7🧱 Подземелье (Dungeon)", "§eСредне", Material.MOSSY_COBBLESTONE, 75.5, 310.0, -205.5, 65, -59, -192),
            new RealDropperLevel(5, "§6🪵 Дерево (Wood)", "§eСредне", Material.SPRUCE_LOG, 75.5, 313.0, 193.5, 75, -63, 200),
            new RealDropperLevel(6, "§c🔥 Незер (Nether)", "§eСредне", Material.NETHERRACK, -74.5, 310.0, -5.5, -67, -62, 0),
            new RealDropperLevel(7, "§3🌊 Океан (Ocean)", "§6Сложно", Material.PRISMARINE, -74.5, 311.0, -107.5, -71, -62, -101),
            new RealDropperLevel(8, "§5🌌 Энд (The End)", "§6Сложно", Material.END_STONE, -74.5, 311.0, 89.5, -72, -62, 106),
            new RealDropperLevel(9, "§d🧩 Разные блоки (Misc)", "§cЭксперт", Material.AMETHYST_BLOCK, -74.5, 311.0, -207.5, -75, -62, -196),
            new RealDropperLevel(10, "§b💎 Сокровища (Richities)", "§cЭксперт", Material.DIAMOND_BLOCK, -74.5, 311.0, 192.5, -75, -62, 203)
    );

    public enum DropOutcome {
        FALLING,
        FAIL,
        WIN_LEVEL
    }

    public record DropperProgress(int currentLevel, int unlockedLevel, int fails, long bestRunMs) {
        public String serialize() {
            return currentLevel + ";" + unlockedLevel + ";" + fails + ";" + bestRunMs;
        }

        public static DropperProgress deserialize(String raw) {
            if (raw == null || raw.isBlank()) return null;
            String[] p = raw.split(";");
            if (p.length < 4) return null;
            try {
                int maxLvl = REAL_LEVELS.size();
                int cur = clamp(Integer.parseInt(p[0]), 1, maxLvl);
                int unl = clamp(Integer.parseInt(p[1]), 1, maxLvl);
                int fails = Math.max(0, Integer.parseInt(p[2]));
                long best = Math.max(0L, Long.parseLong(p[3]));
                if (cur > unl) cur = unl;
                return new DropperProgress(cur, unl, fails, best);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
    }

    private static class DropperMenuHolder implements InventoryHolder {
        final DropperMap map;
        DropperMenuHolder(DropperMap map) { this.map = map; }
        @Override public Inventory getInventory() { return null; }
    }

    private final KolbidjonLimboPlugin plugin;
    private final MinigamesManager hub;
    private final File progressFile;
    private final Map<String, DropperProgress> progressMap = new HashMap<>();
    private final Map<UUID, DropperMap> activeMap = new HashMap<>();
    private final Map<UUID, Long> runStartMs = new HashMap<>();
    private final Map<UUID, Long> lastOutcomeMs = new HashMap<>();
    private World realDropperWorld;
    private World easyDropperWorld;
    private boolean usingRealMap = false;

    public DropperManager(KolbidjonLimboPlugin plugin, MinigamesManager hub) {
        this.plugin = plugin;
        this.hub = hub;
        this.progressFile = new File(plugin.getDataFolder(), "dropper_progress.yml");
        loadProgress();
    }

    // ==================== Pure Testable Helpers ====================

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    public static DropOutcome evaluateDropOutcome(double y, boolean inWater, boolean tookFallDamage, boolean standingOnSolid) {
        if (inWater && y <= DropperArenaBuilder.BOTTOM_Y + 3.0) {
            return DropOutcome.WIN_LEVEL;
        }
        if (tookFallDamage) {
            return DropOutcome.FAIL;
        }
        if (y < DropperArenaBuilder.BOTTOM_Y - 1.5) {
            return DropOutcome.FAIL;
        }
        if (standingOnSolid && y < DropperArenaBuilder.TOP_Y - 4.0 && y > DropperArenaBuilder.BOTTOM_Y + 2.5) {
            return DropOutcome.FAIL;
        }
        return DropOutcome.FALLING;
    }

    public static DropOutcome evaluateRealDropOutcome(double y, boolean inWater, boolean tookFallDamage) {
        if (inWater && y <= -55.0) {
            return DropOutcome.WIN_LEVEL;
        }
        if (tookFallDamage || y < -65.0) {
            return DropOutcome.FAIL;
        }
        return DropOutcome.FALLING;
    }

    public static DropOutcome evaluateEasyDropOutcome(EasyDropperLevel lvl, double x, double y, double z,
                                                      boolean inWater, boolean tookFallDamage) {
        if (lvl != null) {
            double horiz = Math.hypot(x - lvl.winX(), z - lvl.winZ());
            boolean nearFinish = horiz <= lvl.winRadius() && Math.abs(y - lvl.winY()) <= 8.0;
            if (nearFinish && (!lvl.requireWater() || inWater)) {
                return DropOutcome.WIN_LEVEL;
            }
        }
        if (tookFallDamage || y < -2.0) {
            return DropOutcome.FAIL;
        }
        return DropOutcome.FALLING;
    }

    public static boolean isEasyLevel1Portal(double x, double y, double z) {
        return y <= 5.0 && y >= -2.0 && Math.hypot(x - 1009.5, z - 468.5) <= 10.0;
    }

    private static String progressKey(UUID id, DropperMap map) {
        return map == DropperMap.THE_DROP_2 ? id.toString() : id + ":" + map.id;
    }

    public static int parseLevelArg(String raw) {
        if (raw == null || raw.isBlank()) return -1;
        try {
            int n = Integer.parseInt(raw.trim());
            return (n >= 1 && n <= REAL_LEVELS.size()) ? n : -1;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    public static String formatTimeMs(long ms) {
        if (ms <= 0L) return "—";
        long totalSec = ms / 1000L;
        long mins = totalSec / 60L;
        long secs = totalSec % 60L;
        return String.format(Locale.US, "%02d:%02d", mins, secs);
    }

    public static boolean shouldSkipMovementChecks(GameMode gm) {
        return gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR;
    }

    // ==================== Real World Loading ====================

    public boolean hasRealWorldOnDisk() {
        return hasWorldOnDisk(REAL_WORLD_NAME);
    }

    public boolean hasWorldOnDisk(String worldName) {
        if (Bukkit.getWorld(worldName) != null) return true;
        File container = Bukkit.getWorldContainer();
        if (new File(container, "world_parkour/dimensions/minecraft/" + worldName + "/region").isDirectory()) return true;
        if (new File(container, "world/dimensions/minecraft/" + worldName + "/region").isDirectory()) return true;
        if (new File(container, worldName + "/region").isDirectory()) return true;
        return false;
    }

    private World getOrLoadWorld(DropperMap map) {
        if (map == DropperMap.EASIEST) {
            if (hasWorldOnDisk(EASY_WORLD_NAME)) {
                if (easyDropperWorld == null) {
                    easyDropperWorld = Bukkit.getWorld(EASY_WORLD_NAME);
                    if (easyDropperWorld == null) {
                        WorldCreator wc = new WorldCreator(EASY_WORLD_NAME);
                        wc.generator(new VoidChunkGenerator());
                        wc.generateStructures(false);
                        easyDropperWorld = wc.createWorld();
                    }
                    if (easyDropperWorld != null) {
                        easyDropperWorld.setKeepSpawnInMemory(false);
                        easyDropperWorld.setAutoSave(false);
                        hub.configureNoMobsWorld(easyDropperWorld);
                    }
                }
                if (easyDropperWorld != null) {
                    usingRealMap = true;
                    return easyDropperWorld;
                }
            }
            usingRealMap = false;
            return hub.getOrCreateArenaWorldPublic();
        }
        if (hasWorldOnDisk(REAL_WORLD_NAME)) {
            if (realDropperWorld == null) {
                realDropperWorld = Bukkit.getWorld(REAL_WORLD_NAME);
                if (realDropperWorld == null) {
                    WorldCreator wc = new WorldCreator(REAL_WORLD_NAME);
                    wc.generator(new VoidChunkGenerator());
                    wc.generateStructures(false);
                    realDropperWorld = wc.createWorld();
                }
                if (realDropperWorld != null) {
                    realDropperWorld.setKeepSpawnInMemory(false);
                    realDropperWorld.setAutoSave(false);
                    hub.configureNoMobsWorld(realDropperWorld);
                }
            }
            if (realDropperWorld != null) {
                usingRealMap = true;
                return realDropperWorld;
            }
        }
        usingRealMap = false;
        return hub.getOrCreateArenaWorldPublic();
    }

    // ==================== Joining & Level Navigation ====================

    public void joinDropper(Player p) {
        joinDropper(p, DropperMap.THE_DROP_2, 0, false);
    }

    public void joinDropper(Player p, int requestedLevel, boolean resetRun) {
        joinDropper(p, activeMap.getOrDefault(p.getUniqueId(), DropperMap.THE_DROP_2), requestedLevel, resetRun);
    }

    public void joinEasyDropper(Player p) {
        joinDropper(p, DropperMap.EASIEST, 0, false);
    }

    public void joinEasyDropper(Player p, int requestedLevel, boolean resetRun) {
        joinDropper(p, DropperMap.EASIEST, requestedLevel, resetRun);
    }

    public void joinDropper(Player p, DropperMap map, int requestedLevel, boolean resetRun) {
        World w = getOrLoadWorld(map);
        if (w == null) {
            p.sendMessage("§cНе удалось загрузить карту Дроппера.");
            return;
        }
        UUID id = p.getUniqueId();
        activeMap.put(id, map);
        String pkey = progressKey(id, map);
        DropperProgress cur = getProgress(id, map);
        if (resetRun) {
            cur = new DropperProgress(1, cur.unlockedLevel(), 0, cur.bestRunMs());
            progressMap.put(pkey, cur);
            runStartMs.put(id, System.currentTimeMillis());
            saveProgress();
        } else if (requestedLevel >= 1 && requestedLevel <= REAL_LEVELS.size()) {
            int target = Math.min(requestedLevel, cur.unlockedLevel());
            if (requestedLevel > cur.unlockedLevel() && !p.isOp()) {
                p.sendMessage("§e🔒 Уровень §f" + requestedLevel + " §eещё не открыт! Сначала пройдите предыдущий (открыто до §a" + cur.unlockedLevel() + "§e).");
            } else {
                target = requestedLevel;
            }
            cur = new DropperProgress(target, Math.max(cur.unlockedLevel(), target), cur.fails(), cur.bestRunMs());
            progressMap.put(pkey, cur);
            if (target == 1) runStartMs.put(id, System.currentTimeMillis());
            saveProgress();
        } else {
            runStartMs.putIfAbsent(id, System.currentTimeMillis());
        }

        if (hub.getPlayerMode(id) != MinigamesManager.Mode.DROPPER) {
            hub.leaveCurrentMode(p);
        }
        hub.setPlayerMode(id, MinigamesManager.Mode.DROPPER);
        hub.resetPlayerClean(p, GameMode.ADVENTURE);
        p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 20 * 60 * 60, 0, true, false, false));

        giveDropperItems(p, map);
        teleportToLevel(p, w, map, cur.currentLevel());
        updateScoreboard(p);

        String lvlName = levelDisplayName(map, cur.currentLevel());
        String lvlDiff = levelDifficulty(map, cur.currentLevel());
        p.sendMessage(map.displayName + " §8| §fУровень §e" + cur.currentLevel() + "/10 §7— " + lvlName + " §8(" + lvlDiff + "§8)");
        if (map == DropperMap.EASIEST && cur.currentLevel() == 1) {
            p.sendMessage("§7Прыгайте в окно в стекле прямо перед вами! Выбор уровня: §f/edrop menu §7| Карты: §f/parkour menu");
        } else {
            p.sendMessage("§7Прыгайте вниз в воду/финиш! Выбор уровня: §f/dropper menu §7| Все карты: §f/parkour menu");
        }
    }

    public void leavePlayer(Player p) {
        if (p == null) return;
        lastOutcomeMs.remove(p.getUniqueId());
        p.removePotionEffect(PotionEffectType.NIGHT_VISION);
    }

    public DropperProgress getProgress(UUID id) {
        return getProgress(id, activeMap.getOrDefault(id, DropperMap.THE_DROP_2));
    }

    public DropperProgress getProgress(UUID id, DropperMap map) {
        return progressMap.getOrDefault(progressKey(id, map), new DropperProgress(1, 1, 0, 0L));
    }

    private String levelDisplayName(DropperMap map, int num) {
        int idx = clamp(num - 1, 0, 9);
        return map == DropperMap.EASIEST ? EASY_LEVELS.get(idx).name() : REAL_LEVELS.get(idx).name();
    }

    private String levelDifficulty(DropperMap map, int num) {
        int idx = clamp(num - 1, 0, 9);
        return map == DropperMap.EASIEST ? EASY_LEVELS.get(idx).difficulty() : REAL_LEVELS.get(idx).difficulty();
    }

    public void updateScoreboard(Player p) {
        if (p == null || !p.isOnline()) return;
        DropperMap map = activeMap.getOrDefault(p.getUniqueId(), DropperMap.THE_DROP_2);
        DropperProgress prog = getProgress(p.getUniqueId(), map);
        long start = runStartMs.getOrDefault(p.getUniqueId(), System.currentTimeMillis());
        long elapsed = Math.max(0L, System.currentTimeMillis() - start);
        List<String> lines = new ArrayList<>();
        lines.add("§8§m------------------");
        lines.add("§fКарта: " + map.displayName);
        lines.add("§fУровень: §e" + prog.currentLevel() + "§7/§f10");
        lines.add("§fСложность: " + levelDifficulty(map, prog.currentLevel()));
        lines.add("§fПадений: §c" + prog.fails());
        lines.add("§fВремя: §e" + formatTimeMs(elapsed));
        lines.add("§fРекорд: §a" + formatTimeMs(prog.bestRunMs()));
        lines.add("§8§m------------------");
        String title = map == DropperMap.EASIEST ? "§a§l🪶 EASIEST DROPPER" : "§b§l⬇ THE DROP 2";
        GameScoreboardManager.show(p, title, lines);
    }

    public void openLevelMenu(Player p) {
        openLevelMenu(p, activeMap.getOrDefault(p.getUniqueId(), DropperMap.THE_DROP_2));
    }

    public void openLevelMenu(Player p, DropperMap map) {
        DropperProgress prog = getProgress(p.getUniqueId(), map);
        String invTitle = map == DropperMap.EASIEST ? "§a§l🪶 Easiest Dropper — Уровни" : "§b§l⬇ The Drop 2 — Уровни";
        Inventory inv = Bukkit.createInventory(new DropperMenuHolder(map), 36, invTitle);
        ItemStack border = menuItem(Material.GRAY_STAINED_GLASS_PANE, "§8");
        for (int i = 0; i < 36; i++) {
            if (i < 9 || i >= 27 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, border);
        }
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21};
        for (int i = 0; i < 10; i++) {
            int num = i + 1;
            boolean unlocked = num <= prog.unlockedLevel() || p.isOp();
            boolean current = num == prog.currentLevel();
            Material icon = map == DropperMap.EASIEST ? EASY_LEVELS.get(i).icon() : REAL_LEVELS.get(i).icon();
            String name = levelDisplayName(map, num);
            String diff = levelDifficulty(map, num);
            Material mat = unlocked ? icon : Material.BARRIER;
            String title = (unlocked ? "" : "§8🔒 ") + "§fУр. " + num + ": " + name + (current ? " §a◀" : "");
            inv.setItem(slots[i], menuItem(mat, title,
                    "§7Сложность: " + diff,
                    unlocked ? "§a▸ Нажмите, чтобы прыгнуть!" : "§cПройдите предыдущий уровень"));
        }
        DropperMap other = map == DropperMap.EASIEST ? DropperMap.THE_DROP_2 : DropperMap.EASIEST;
        inv.setItem(22, menuItem(other == DropperMap.EASIEST ? Material.FEATHER : Material.WATER_BUCKET,
                "§d⇄ Переключить: " + other.displayName,
                "§7Открыть уровни другой карты Дроппера"));
        inv.setItem(23, menuItem(Material.CLOCK, "§e↺ Забег с 1 уровня",
                "§7Сбрасывает падения и таймер.", "§7Открытые уровни сохраняются!"));
        inv.setItem(24, menuItem(Material.LADDER, "§6🏔 Все карты паркура",
                "§7Пирамида, Spiral 3, Town, Дропперы"));
        inv.setItem(25, menuItem(Material.ARROW, "§7← Назад в /games"));
        p.openInventory(inv);
    }

    private void teleportToLevel(Player p, World w, DropperMap map, int levelNum) {
        int idx = clamp(levelNum - 1, 0, 9);
        Location spawn;
        if (usingRealMap && map == DropperMap.EASIEST) {
            EasyDropperLevel lvl = EASY_LEVELS.get(idx);
            if (levelNum == 1) {
                // Открываем 3x3 окно в стеклянном полу (оригинальный /fill таймер убран, чтобы не мешать игрокам)
                for (int x = 1008; x <= 1010; x++) {
                    for (int z = 467; z <= 469; z++) {
                        Block b = w.getBlockAt(x, 252, z);
                        if (b.getType() != Material.AIR) b.setType(Material.AIR, false);
                    }
                }
            }
            spawn = new Location(w, lvl.spawnX(), lvl.spawnY(), lvl.spawnZ(), 0.0f, 30.0f);
        } else if (usingRealMap) {
            RealDropperLevel lvl = REAL_LEVELS.get(idx);
            spawn = new Location(w, lvl.spawnX(), lvl.spawnY(), lvl.spawnZ(), 0.0f, 35.0f);
        } else {
            DropperArenaBuilder.ensureLevelBuilt(w, idx);
            spawn = DropperArenaBuilder.levelSpawn(w, idx);
        }
        p.setVelocity(new Vector(0, 0, 0));
        p.setFallDistance(0f);
        p.setFireTicks(0);
        p.teleport(spawn);
    }

    private void giveDropperItems(Player p, DropperMap map) {
        p.getInventory().clear();
        String label = map == DropperMap.EASIEST ? "Easiest Dropper" : "The Drop 2";
        p.getInventory().setItem(0, menuItem(Material.COMPASS, "§b§lВыбор уровня (1–10)", "§7ПКМ — открыть уровни " + label));
        p.getInventory().setItem(4, menuItem(Material.REDSTONE, "§e§l↺ Повторить уровень", "§7ПКМ — мгновенно вернуться наверх"));
        p.getInventory().setItem(8, menuItem(Material.RED_BED, "§cВыйти в меню (/games)", "§7ПКМ — список всех игр"));
    }

    private void handleFail(Player p, String reason) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        if (now - lastOutcomeMs.getOrDefault(id, 0L) < 450L) return;
        lastOutcomeMs.put(id, now);

        DropperMap map = activeMap.getOrDefault(id, DropperMap.THE_DROP_2);
        DropperProgress cur = getProgress(id, map);
        DropperProgress next = new DropperProgress(cur.currentLevel(), cur.unlockedLevel(), cur.fails() + 1, cur.bestRunMs());
        progressMap.put(progressKey(id, map), next);
        saveProgress();

        World w = getOrLoadWorld(map);
        if (w != null) teleportToLevel(p, w, map, next.currentLevel());
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 0.95f);
        p.sendTitle("§c✖ " + reason, "§7Падений: §f" + next.fails() + " §8— попробуй снова!", 0, 22, 6);
        updateScoreboard(p);
    }

    private void handleLevelWin(Player p) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        if (now - lastOutcomeMs.getOrDefault(id, 0L) < 900L) return;
        lastOutcomeMs.put(id, now);

        DropperMap map = activeMap.getOrDefault(id, DropperMap.THE_DROP_2);
        DropperProgress cur = getProgress(id, map);
        int totalLevels = 10;
        World w = getOrLoadWorld(map);
        spawnSplashFirework(p.getLocation());

        if (cur.currentLevel() >= totalLevels) {
            long start = runStartMs.getOrDefault(id, now);
            long runMs = Math.max(1000L, now - start);
            long best = cur.bestRunMs() == 0L ? runMs : Math.min(cur.bestRunMs(), runMs);
            DropperProgress next = new DropperProgress(1, totalLevels, cur.fails(), best);
            progressMap.put(progressKey(id, map), next);
            runStartMs.put(id, now);
            saveProgress();
            hub.recordWin(p);

            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.05f);
            p.sendTitle("§6§l🏆 ДРОППЕР ПРОЙДЕН!", "§eВремя: §f" + formatTimeMs(runMs) + " §8| §cПадений: §f" + cur.fails(), 5, 75, 15);
            p.sendMessage("§6§l🏆 ПОЗДРАВЛЯЕМ! §fВы прошли все §e10 уровней §f" + map.displayName + "§f! Время: §a"
                    + formatTimeMs(runMs) + "§f, падений: §c" + cur.fails() + "§f, рекорд: §e" + formatTimeMs(best) + "§f.");
            if (w != null) teleportToLevel(p, w, map, 1);
        } else {
            int nextLvl = cur.currentLevel() + 1;
            int newUnlocked = Math.max(cur.unlockedLevel(), nextLvl);
            DropperProgress next = new DropperProgress(nextLvl, newUnlocked, cur.fails(), cur.bestRunMs());
            progressMap.put(progressKey(id, map), next);
            saveProgress();

            String nextName = levelDisplayName(map, nextLvl);
            String nextDiff = levelDifficulty(map, nextLvl);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.25f);
            p.sendTitle("§a✔ ПЛЮХ! УРОВЕНЬ " + cur.currentLevel(), "§bДалее: " + nextName, 2, 40, 10);
            p.sendMessage("§a✔ Уровень §e" + cur.currentLevel() + " §aпройден! Следующий: " + nextName + " §8(" + nextDiff + "§8)");
            if (w != null) teleportToLevel(p, w, map, nextLvl);
        }
        updateScoreboard(p);
    }

    // ==================== Event Handlers ====================

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        String wn = e.getWorld().getName();
        if (!wn.equalsIgnoreCase(REAL_WORLD_NAME) && !wn.equalsIgnoreCase(EASY_WORLD_NAME)) return;
        for (BlockState bs : e.getChunk().getTileEntities()) {
            if (bs instanceof CommandBlock cb && !cb.getCommand().isEmpty()) {
                cb.setCommand("");
                cb.update(false, false);
            }
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (hub.getPlayerMode(p.getUniqueId()) != MinigamesManager.Mode.DROPPER) return;
        if (shouldSkipMovementChecks(p.getGameMode())) return;
        Location to = e.getTo();
        if (to == null) return;

        Material atFeet = to.getBlock().getType();
        Material below = to.clone().subtract(0, 0.25, 0).getBlock().getType();
        boolean inWater = (atFeet == Material.WATER || below == Material.WATER);

        DropperMap map = activeMap.getOrDefault(p.getUniqueId(), DropperMap.THE_DROP_2);
        DropOutcome outcome;
        if (usingRealMap && map == DropperMap.EASIEST) {
            DropperProgress prog = getProgress(p.getUniqueId(), map);
            if (prog.currentLevel() == 1 && isEasyLevel1Portal(to.getX(), to.getY(), to.getZ())) {
                p.setFallDistance(0f);
                p.teleport(new Location(to.getWorld(), 1028.5, 254.0, 61.5, 0.0f, 30.0f));
                p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.3f);
                return;
            }
            EasyDropperLevel lvl = EASY_LEVELS.get(clamp(prog.currentLevel() - 1, 0, 9));
            outcome = evaluateEasyDropOutcome(lvl, to.getX(), to.getY(), to.getZ(), inWater, false);
        } else if (usingRealMap) {
            outcome = evaluateRealDropOutcome(to.getY(), inWater, false);
        } else {
            boolean standingOnSolid = p.isOnGround() && below.isSolid();
            outcome = evaluateDropOutcome(to.getY(), inWater, false, standingOnSolid);
        }

        if (outcome == DropOutcome.WIN_LEVEL) {
            handleLevelWin(p);
        } else if (outcome == DropOutcome.FAIL) {
            handleFail(p, "Мимо воды!");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (hub.getPlayerMode(p.getUniqueId()) != MinigamesManager.Mode.DROPPER) return;
        e.setCancelled(true);
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL) {
            handleFail(p, "Шлёп!");
        } else if (e.getCause() == EntityDamageEvent.DamageCause.VOID) {
            handleFail(p, "Бездна!");
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        if (hub.getPlayerMode(e.getPlayer().getUniqueId()) == MinigamesManager.Mode.DROPPER) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        if (hub.getPlayerMode(e.getPlayer().getUniqueId()) == MinigamesManager.Mode.DROPPER) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (hub.getPlayerMode(p.getUniqueId()) != MinigamesManager.Mode.DROPPER) return;

        // Перехват кнопок на дне The Drop 2 (чтобы ванильные командные блоки не срабатывали, а переход работал лично для игрока!)
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
            Block b = e.getClickedBlock();
            if (b.getType() == Material.WARPED_BUTTON && usingRealMap && b.getY() <= -55) {
                e.setCancelled(true);
                handleLevelWin(p);
                return;
            }
        }

        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = e.getItem();
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return;
        String name = item.getItemMeta().getDisplayName();
        if (name.contains("Выбор уровня")) {
            e.setCancelled(true);
            openLevelMenu(p);
        } else if (name.contains("Повторить уровень")) {
            e.setCancelled(true);
            DropperMap map = activeMap.getOrDefault(p.getUniqueId(), DropperMap.THE_DROP_2);
            World w = getOrLoadWorld(map);
            if (w != null) teleportToLevel(p, w, map, getProgress(p.getUniqueId(), map).currentLevel());
            p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.3f);
        }
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!(e.getView().getTopInventory().getHolder() instanceof DropperMenuHolder holder)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        DropperMap map = holder.map;
        int slot = e.getSlot();
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21};
        for (int i = 0; i < slots.length; i++) {
            if (slot == slots[i]) {
                p.closeInventory();
                joinDropper(p, map, i + 1, false);
                return;
            }
        }
        if (slot == 22) {
            DropperMap other = map == DropperMap.EASIEST ? DropperMap.THE_DROP_2 : DropperMap.EASIEST;
            openLevelMenu(p, other);
        } else if (slot == 23) {
            p.closeInventory();
            joinDropper(p, map, 1, true);
        } else if (slot == 24) {
            p.closeInventory();
            p.performCommand("parkour menu");
        } else if (slot == 25) {
            p.closeInventory();
            hub.openGamesMenu(p);
        }
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof DropperMenuHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastOutcomeMs.remove(e.getPlayer().getUniqueId());
    }

    // ==================== Persistence ====================

    private void loadProgress() {
        progressMap.clear();
        if (!progressFile.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(progressFile);
        for (String key : yml.getKeys(false)) {
            DropperProgress dp = DropperProgress.deserialize(yml.getString(key));
            if (dp != null) progressMap.put(key, dp);
        }
    }

    private void saveProgress() {
        try {
            if (progressFile.getParentFile() != null && !progressFile.getParentFile().exists()) {
                progressFile.getParentFile().mkdirs();
            }
            YamlConfiguration yml = new YamlConfiguration();
            for (Map.Entry<String, DropperProgress> e : progressMap.entrySet()) {
                yml.set(e.getKey(), e.getValue().serialize());
            }
            yml.save(progressFile);
        } catch (IOException ignored) {
        }
    }

    private void spawnSplashFirework(Location loc) {
        if (loc.getWorld() == null) return;
        loc.getWorld().spawnParticle(Particle.SPLASH, loc.clone().add(0, 0.5, 0), 25, 0.6, 0.4, 0.6, 0.15);
        Firework fw = (Firework) loc.getWorld().spawnEntity(loc.clone().add(0, 1.5, 0), EntityType.FIREWORK_ROCKET);
        FireworkMeta fm = fw.getFireworkMeta();
        fm.addEffect(FireworkEffect.builder()
                .withColor(Color.AQUA, Color.WHITE)
                .with(FireworkEffect.Type.BURST)
                .withFlicker().build());
        fm.setPower(0);
        fw.setFireworkMeta(fm);
    }

    private static ItemStack menuItem(Material mat, String name, String... lore) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore != null && lore.length > 0) {
                meta.setLore(Arrays.asList(lore));
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
