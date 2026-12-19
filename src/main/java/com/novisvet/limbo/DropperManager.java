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
        @Override public Inventory getInventory() { return null; }
    }

    private final KolbidjonLimboPlugin plugin;
    private final MinigamesManager hub;
    private final File progressFile;
    private final Map<UUID, DropperProgress> progressMap = new HashMap<>();
    private final Map<UUID, Long> runStartMs = new HashMap<>();
    private final Map<UUID, Long> lastOutcomeMs = new HashMap<>();
    private World realDropperWorld;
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
        if (Bukkit.getWorld(REAL_WORLD_NAME) != null) return true;
        File container = Bukkit.getWorldContainer();
        if (new File(container, "world_parkour/dimensions/minecraft/" + REAL_WORLD_NAME + "/region").isDirectory()) return true;
        if (new File(container, "world/dimensions/minecraft/" + REAL_WORLD_NAME + "/region").isDirectory()) return true;
        if (new File(container, REAL_WORLD_NAME + "/region").isDirectory()) return true;
        return false;
    }

    private World getOrLoadTargetWorld() {
        if (hasRealWorldOnDisk()) {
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
        joinDropper(p, 0, false);
    }

    public void joinDropper(Player p, int requestedLevel, boolean resetRun) {
        World w = getOrLoadTargetWorld();
        if (w == null) {
            p.sendMessage("§cНе удалось загрузить карту Дроппера.");
            return;
        }
        UUID id = p.getUniqueId();
        DropperProgress cur = getProgress(id);
        if (resetRun) {
            cur = new DropperProgress(1, cur.unlockedLevel(), 0, cur.bestRunMs());
            progressMap.put(id, cur);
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
            progressMap.put(id, cur);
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

        giveDropperItems(p);
        teleportToLevel(p, w, cur.currentLevel());
        updateScoreboard(p);

        RealDropperLevel lvl = REAL_LEVELS.get(cur.currentLevel() - 1);
        String mapTag = usingRealMap ? "The Drop 2" : "Резервная арена";
        p.sendMessage("§b§l⬇ Дроппер (" + mapTag + ") §8| §fУровень §e" + lvl.number() + "/" + REAL_LEVELS.size()
                + " §7— " + lvl.name() + " §8(" + lvl.difficulty() + "§8)");
        p.sendMessage("§7Прыгайте вниз в воду (или нажмите кнопку внизу)! Выбор уровня: §f/dropper menu §7| Все карты паркура: §f/parkour menu");
    }

    public void leavePlayer(Player p) {
        if (p == null) return;
        lastOutcomeMs.remove(p.getUniqueId());
        p.removePotionEffect(PotionEffectType.NIGHT_VISION);
    }

    public DropperProgress getProgress(UUID id) {
        return progressMap.getOrDefault(id, new DropperProgress(1, 1, 0, 0L));
    }

    public void updateScoreboard(Player p) {
        if (p == null || !p.isOnline()) return;
        DropperProgress prog = getProgress(p.getUniqueId());
        RealDropperLevel lvl = REAL_LEVELS.get(prog.currentLevel() - 1);
        long start = runStartMs.getOrDefault(p.getUniqueId(), System.currentTimeMillis());
        long elapsed = Math.max(0L, System.currentTimeMillis() - start);
        List<String> lines = new ArrayList<>();
        lines.add("§8§m------------------");
        lines.add("§fКарта: §bThe Drop 2");
        lines.add("§fУровень: §e" + prog.currentLevel() + "§7/§f" + REAL_LEVELS.size());
        lines.add("§fСложность: " + lvl.difficulty());
        lines.add("§fПадений: §c" + prog.fails());
        lines.add("§fВремя: §e" + formatTimeMs(elapsed));
        lines.add("§fРекорд: §a" + formatTimeMs(prog.bestRunMs()));
        lines.add("§8§m------------------");
        GameScoreboardManager.show(p, "§b§l⬇ THE DROP 2", lines);
    }

    public void openLevelMenu(Player p) {
        DropperProgress prog = getProgress(p.getUniqueId());
        Inventory inv = Bukkit.createInventory(new DropperMenuHolder(), 36, "§b§l⬇ The Drop 2 — Уровни");
        ItemStack border = menuItem(Material.GRAY_STAINED_GLASS_PANE, "§8");
        for (int i = 0; i < 36; i++) {
            if (i < 9 || i >= 27 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, border);
        }
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21};
        for (int i = 0; i < REAL_LEVELS.size() && i < slots.length; i++) {
            RealDropperLevel lvl = REAL_LEVELS.get(i);
            boolean unlocked = lvl.number() <= prog.unlockedLevel() || p.isOp();
            boolean current = lvl.number() == prog.currentLevel();
            Material mat = unlocked ? lvl.icon() : Material.BARRIER;
            String title = (unlocked ? "" : "§8🔒 ") + "§fУр. " + lvl.number() + ": " + lvl.name() + (current ? " §a◀" : "");
            inv.setItem(slots[i], menuItem(mat, title,
                    "§7Сложность: " + lvl.difficulty(),
                    "§7Высота шахты: §b~370 блоков",
                    unlocked ? "§a▸ Нажмите, чтобы прыгнуть!" : "§cПройдите предыдущий уровень"));
        }
        inv.setItem(23, menuItem(Material.CLOCK, "§e↺ Забег с 1 уровня",
                "§7Сбрасывает падения и таймер.", "§7Открытые уровни сохраняются!"));
        inv.setItem(24, menuItem(Material.LADDER, "§6🏔 Все карты паркура",
                "§7Пирамида, Spiral 3, Town, Дроппер"));
        inv.setItem(25, menuItem(Material.ARROW, "§7← Назад в /games"));
        p.openInventory(inv);
    }

    private void teleportToLevel(Player p, World w, int levelNum) {
        int idx = clamp(levelNum - 1, 0, REAL_LEVELS.size() - 1);
        Location spawn;
        if (usingRealMap) {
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

    private void giveDropperItems(Player p) {
        p.getInventory().clear();
        p.getInventory().setItem(0, menuItem(Material.COMPASS, "§b§lВыбор уровня (1–10)", "§7ПКМ — открыть уровни The Drop 2"));
        p.getInventory().setItem(4, menuItem(Material.REDSTONE, "§e§l↺ Повторить уровень", "§7ПКМ — мгновенно вернуться наверх"));
        p.getInventory().setItem(8, menuItem(Material.RED_BED, "§cВыйти в меню (/games)", "§7ПКМ — список всех игр"));
    }

    private void handleFail(Player p, String reason) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        if (now - lastOutcomeMs.getOrDefault(id, 0L) < 450L) return;
        lastOutcomeMs.put(id, now);

        DropperProgress cur = getProgress(id);
        DropperProgress next = new DropperProgress(cur.currentLevel(), cur.unlockedLevel(), cur.fails() + 1, cur.bestRunMs());
        progressMap.put(id, next);
        saveProgress();

        World w = getOrLoadTargetWorld();
        if (w != null) teleportToLevel(p, w, next.currentLevel());
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 0.95f);
        p.sendTitle("§c✖ " + reason, "§7Падений: §f" + next.fails() + " §8— попробуй снова!", 0, 22, 6);
        updateScoreboard(p);
    }

    private void handleLevelWin(Player p) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        if (now - lastOutcomeMs.getOrDefault(id, 0L) < 900L) return;
        lastOutcomeMs.put(id, now);

        DropperProgress cur = getProgress(id);
        int totalLevels = REAL_LEVELS.size();
        World w = getOrLoadTargetWorld();
        spawnSplashFirework(p.getLocation());

        if (cur.currentLevel() >= totalLevels) {
            long start = runStartMs.getOrDefault(id, now);
            long runMs = Math.max(1000L, now - start);
            long best = cur.bestRunMs() == 0L ? runMs : Math.min(cur.bestRunMs(), runMs);
            DropperProgress next = new DropperProgress(1, totalLevels, cur.fails(), best);
            progressMap.put(id, next);
            runStartMs.put(id, now);
            saveProgress();
            hub.recordWin(p);

            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.05f);
            p.sendTitle("§6§l🏆 THE DROP 2 ПРОЙДЕН!", "§eВремя: §f" + formatTimeMs(runMs) + " §8| §cПадений: §f" + cur.fails(), 5, 75, 15);
            p.sendMessage("§6§l🏆 ПОЗДРАВЛЯЕМ! §fВы прошли все §e" + totalLevels + " уровней §fThe Drop 2! Время: §a"
                    + formatTimeMs(runMs) + "§f, падений: §c" + cur.fails() + "§f, рекорд: §e" + formatTimeMs(best) + "§f.");
            if (w != null) teleportToLevel(p, w, 1);
        } else {
            int nextLvl = cur.currentLevel() + 1;
            int newUnlocked = Math.max(cur.unlockedLevel(), nextLvl);
            DropperProgress next = new DropperProgress(nextLvl, newUnlocked, cur.fails(), cur.bestRunMs());
            progressMap.put(id, next);
            saveProgress();

            RealDropperLevel lvl = REAL_LEVELS.get(nextLvl - 1);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.25f);
            p.sendTitle("§a✔ ПЛЮХ! УРОВЕНЬ " + cur.currentLevel(), "§bДалее: " + lvl.name(), 2, 40, 10);
            p.sendMessage("§a✔ Уровень §e" + cur.currentLevel() + " §aпройден! Следующий: " + lvl.name() + " §8(" + lvl.difficulty() + "§8)");
            if (w != null) teleportToLevel(p, w, nextLvl);
        }
        updateScoreboard(p);
    }

    // ==================== Event Handlers ====================

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        if (!e.getWorld().getName().equalsIgnoreCase(REAL_WORLD_NAME)) return;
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

        DropOutcome outcome;
        if (usingRealMap) {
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
            World w = getOrLoadTargetWorld();
            if (w != null) teleportToLevel(p, w, getProgress(p.getUniqueId()).currentLevel());
            p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.3f);
        }
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!(e.getView().getTopInventory().getHolder() instanceof DropperMenuHolder)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        int slot = e.getSlot();
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21};
        for (int i = 0; i < slots.length; i++) {
            if (slot == slots[i]) {
                p.closeInventory();
                joinDropper(p, i + 1, false);
                return;
            }
        }
        if (slot == 23) {
            p.closeInventory();
            joinDropper(p, 1, true);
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
            try {
                UUID id = UUID.fromString(key);
                DropperProgress dp = DropperProgress.deserialize(yml.getString(key));
                if (dp != null) progressMap.put(id, dp);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void saveProgress() {
        try {
            if (progressFile.getParentFile() != null && !progressFile.getParentFile().exists()) {
                progressFile.getParentFile().mkdirs();
            }
            YamlConfiguration yml = new YamlConfiguration();
            for (Map.Entry<UUID, DropperProgress> e : progressMap.entrySet()) {
                yml.set(e.getKey().toString(), e.getValue().serialize());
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
