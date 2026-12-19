package com.novisvet.limbo;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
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
 * Менеджер дополнительных реальных скачанных карт паркура Hielke Maps:
 * - Parkour Spiral 3 (world_parkour_spiral3) — с 10 оригинальными зонами левитации/плавного падения
 * - Parkour Town (world_parkour_town) — с оригинальным телепортом и финишем на вершине города
 *
 * Все датапаки удалены, все командные блоки обезврежены:
 * - Ноль конфликтов с Parkour Pyramid (world_parkour)!
 * - Отдельные чекпоинты в extra_parkour_checkpoints.yml!
 * - Собственный Scoreboard (скрывает Level Пирамиды)!
 * - Единое меню выбора всех 4 реальных карт паркура и дроппера (/parkour menu)!
 */
public class ExtraParkourManager implements Listener {

    public enum ParkourMap {
        SPIRAL_3("spiral3", "world_parkour_spiral3", "§d🌀 Parkour Spiral 3",
                1.5, -61.0, 60.5, 0.0f, 10.0f, -64.0, Material.AMETHYST_CLUSTER),
        TOWN("town", "world_parkour_town", "§a🏙 Parkour Town",
                0.5, 52.0, -13.5, 0.0f, 10.0f, 35.0, Material.BRICKS);

        public final String id;
        public final String worldName;
        public final String displayName;
        public final double startX, startY, startZ;
        public final float startYaw, startPitch;
        public final double voidResetY;
        public final Material icon;

        ParkourMap(String id, String worldName, String displayName,
                   double startX, double startY, double startZ, float startYaw, float startPitch,
                   double voidResetY, Material icon) {
            this.id = id;
            this.worldName = worldName;
            this.displayName = displayName;
            this.startX = startX;
            this.startY = startY;
            this.startZ = startZ;
            this.startYaw = startYaw;
            this.startPitch = startPitch;
            this.voidResetY = voidResetY;
            this.icon = icon;
        }
    }

    public enum ZoneEffect {
        LEVITATION, SLOW_FALLING
    }

    public record EffectZone(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
                             ZoneEffect effect, int amplifier) {
        public static EffectZone fromMc(double x, double y, double z, double dx, double dy, double dz,
                                        ZoneEffect effect, int amp) {
            double x1 = Math.min(x, x + dx), x2 = Math.max(x, x + dx) + 1.0;
            double y1 = Math.min(y, y + dy), y2 = Math.max(y, y + dy) + 1.0;
            double z1 = Math.min(z, z + dz), z2 = Math.max(z, z + dz) + 1.0;
            return new EffectZone(x1, y1, z1, x2, y2, z2, effect, amp);
        }

        public boolean contains(double x, double y, double z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }
    }

    public record SavedCp(double x, double y, double z, float yaw, float pitch, int deaths) {
        public String serialize() {
            return String.format(Locale.US, "%.2f;%.2f;%.2f;%.1f;%.1f;%d", x, y, z, yaw, pitch, deaths);
        }

        public static SavedCp deserialize(String raw) {
            if (raw == null || raw.isBlank()) return null;
            String[] p = raw.split(";");
            if (p.length < 6) return null;
            try {
                return new SavedCp(
                        Double.parseDouble(p[0]),
                        Double.parseDouble(p[1]),
                        Double.parseDouble(p[2]),
                        Float.parseFloat(p[3]),
                        Float.parseFloat(p[4]),
                        Math.max(0, Integer.parseInt(p[5]))
                );
            } catch (NumberFormatException ex) {
                return null;
            }
        }
    }

    // Оригинальные 10 зон левитации/плавного падения из Parkour Spiral 3 (map_commands.mcfunction)
    public static final List<EffectZone> SPIRAL3_ZONES = List.of(
            EffectZone.fromMc(28, -33, 94, -1, 2, -1, ZoneEffect.LEVITATION, 3),
            EffectZone.fromMc(-29, 5, 91, 0, 12, 0, ZoneEffect.LEVITATION, 8),
            EffectZone.fromMc(-36, 11, 106, -1, 3, -1, ZoneEffect.LEVITATION, 5),
            EffectZone.fromMc(-27, 35, 72, 0, 8, 0, ZoneEffect.LEVITATION, 8),
            EffectZone.fromMc(-19, 44, 71, 1, -8, -1, ZoneEffect.SLOW_FALLING, 1),
            EffectZone.fromMc(-8, 61, 65, 0, 11, 0, ZoneEffect.LEVITATION, 8),
            EffectZone.fromMc(29, 110, 75, 0, 9, 0, ZoneEffect.LEVITATION, 8),
            EffectZone.fromMc(-20, 111, 66, 0, 12, 0, ZoneEffect.LEVITATION, 8),
            EffectZone.fromMc(17, 161, 80, 0, 6, 0, ZoneEffect.LEVITATION, 8),
            EffectZone.fromMc(20, 264, 131, 0, 6, 0, ZoneEffect.LEVITATION, 8)
    );

    // Оригинальные 24 зоны сброса левитации из Parkour Spiral 3 (effect clear ... levitation)
    public static final List<EffectZone> SPIRAL3_CLEAR_ZONES = List.of(
            EffectZone.fromMc(26, -28, 92, 3, 3, 3, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(28, -34, 95, -1, 3, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-28, 8, 91, 0, -3, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-30, 20, 92, 2, 2, -2, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-35, 18, 107, -3, 3, -3, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-35, 11, 105, 0, 2, 1, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-26, 44, 72, 0, -2, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-27, 36, 73, -1, -1, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-28, 36, 72, 0, -1, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-7, 75, 64, -2, 2, 2, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-7, 60, 64, 0, 12, 2, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-7, 60, 66, -1, 4, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-7, 60, 64, -1, 4, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(28, 109, 76, 0, 10, -2, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(29, 109, 76, 1, 10, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(30, 119, 76, 0, -3, -2, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(30, 119, 74, -2, -3, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(28, 121, 76, 2, 0, -2, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-19, 125, 65, -2, 3, 2, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(-20, 111, 67, 0, 2, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(17, 161, 79, 0, 3, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(16, 161, 80, 0, 3, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(17, 168, 80, 0, 0, 0, ZoneEffect.LEVITATION, 0),
            EffectZone.fromMc(21, 273, 130, -2, 3, 2, ZoneEffect.LEVITATION, 0)
    );

    private static class ParkourMenuHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    private final KolbidjonLimboPlugin plugin;
    private final MinigamesManager hub;
    private final DropperManager dropper;
    private final File cpFile;
    private final Map<ParkourMap, World> loadedWorlds = new HashMap<>();
    private final Map<UUID, ParkourMap> activeMap = new HashMap<>();
    private final Map<String, SavedCp> checkpoints = new HashMap<>();
    private final Map<UUID, Long> lastCpMs = new HashMap<>();
    private final Map<UUID, Long> lastTpMs = new HashMap<>();
    private final Map<UUID, Long> lastWinMs = new HashMap<>();

    public ExtraParkourManager(KolbidjonLimboPlugin plugin, MinigamesManager hub, DropperManager dropper) {
        this.plugin = plugin;
        this.hub = hub;
        this.dropper = dropper;
        this.cpFile = new File(plugin.getDataFolder(), "extra_parkour_checkpoints.yml");
        loadCheckpoints();
    }

    // ==================== Pure Testable Helpers ====================

    public static EffectZone matchSpiral3Zone(double x, double y, double z) {
        for (EffectZone zBox : SPIRAL3_ZONES) {
            if (zBox.contains(x, y, z)) return zBox;
        }
        return null;
    }

    public static boolean shouldClearSpiral3Levitation(double x, double y, double z) {
        for (EffectZone zBox : SPIRAL3_CLEAR_ZONES) {
            if (zBox.contains(x, y, z)) return true;
        }
        return false;
    }

    public static boolean shouldSkipMovementChecks(GameMode gm) {
        return gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR;
    }

    public static boolean isTownTeleportPad(double x, double y, double z) {
        return x >= 13.7 && x <= 15.3 && y >= 81.5 && y <= 83.2 && z >= 1.7 && z <= 3.3;
    }

    public static boolean isTownFinish(double x, double y, double z) {
        return y >= 318.5 && Math.hypot(x - 7.5, z - 3.5) <= 4.5;
    }

    private static String cpKey(UUID id, ParkourMap map) {
        return id + ":" + map.id;
    }

    // ==================== World Management ====================

    public boolean hasWorldOnDisk(ParkourMap map) {
        if (Bukkit.getWorld(map.worldName) != null) return true;
        File container = Bukkit.getWorldContainer();
        if (new File(container, "world_parkour/dimensions/minecraft/" + map.worldName + "/region").isDirectory()) return true;
        if (new File(container, "world/dimensions/minecraft/" + map.worldName + "/region").isDirectory()) return true;
        if (new File(container, map.worldName + "/region").isDirectory()) return true;
        return false;
    }

    private World getOrLoadWorld(ParkourMap map) {
        World w = loadedWorlds.get(map);
        if (w != null) return w;
        w = Bukkit.getWorld(map.worldName);
        if (w == null) {
            WorldCreator wc = new WorldCreator(map.worldName);
            wc.generator(new VoidChunkGenerator());
            wc.generateStructures(false);
            w = wc.createWorld();
        }
        if (w != null) {
            w.setKeepSpawnInMemory(false);
            w.setAutoSave(false);
            hub.configureNoMobsWorld(w);
            loadedWorlds.put(map, w);
        }
        return w;
    }

    // ==================== Menu & Joining ====================

    public void openParkourMenu(Player p) {
        Inventory inv = Bukkit.createInventory(new ParkourMenuHolder(), 27, "§6§l🏔 Выбор карты паркура");
        ItemStack border = menuItem(Material.GRAY_STAINED_GLASS_PANE, "§8");
        for (int i = 0; i < 27; i++) {
            if (i < 9 || i >= 18 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, border);
        }
        inv.setItem(10, menuItem(Material.LADDER, "§e§l🏔 Паркур-Пирамида",
                "§7Классическая карта Hielke Maps (35+ комнат)",
                "§7Свои чекпоинты и датапак в world_parkour", "", "§a▸ Играть (/parkour)"));
        inv.setItem(11, menuItem(Material.AMETHYST_CLUSTER, "§d§l🌀 Parkour Spiral 3",
                "§7Реальная карта Hielke Maps — гигантская спираль!",
                "§7Все 10 лифтов левитации работают нативно",
                "§7Полностью изолирована от Пирамиды!", "", "§a▸ Играть (/spiral)"));
        inv.setItem(12, menuItem(Material.BRICKS, "§a§l🏙 Parkour Town",
                "§7Реальная карта Hielke Maps — вертикальный город!",
                "§7Высота подъёма до Y=320, свои чекпоинты",
                "§7Полностью изолирована от Пирамиды!", "", "§a▸ Играть (/town)"));
        inv.setItem(14, menuItem(Material.FEATHER, "§a§l🪶 Лёгкий Дроппер §7(10 шахт)",
                "§7Понятные вертикальные шахты (96 бл.) — сразу видно воду!",
                "§7Огромные бассейны 7×7 и 5×5, 10 тем: Лёд, Вулкан, Неон...",
                "§7Никаких комнат-загадок, ноль конфликтов!", "", "§a▸ Играть (/easydropper)"));
        inv.setItem(15, menuItem(Material.WATER_BUCKET, "§b§l⬇ The Drop 2 §7(Классика)",
                "§7Реальная карта Chocobodo — 10 уровней (370 бл.)!",
                "§7Trees, Rainbow, Redstone, Nether, Ocean, End...",
                "§7Ноль датапаков, ноль конфликтов!", "", "§a▸ Играть (/dropper)"));
        inv.setItem(22, menuItem(Material.ARROW, "§7← Назад в /games"));
        p.openInventory(inv);
    }

    public void joinMap(Player p, ParkourMap map, boolean resetProgress) {
        if (!hasWorldOnDisk(map)) {
            p.sendMessage("§cКарта " + map.displayName + " §cпока не загружена на сервер.");
            return;
        }
        World w = getOrLoadWorld(map);
        if (w == null) {
            p.sendMessage("§cНе удалось загрузить мир " + map.worldName);
            return;
        }
        UUID id = p.getUniqueId();
        if (hub.getPlayerMode(id) != MinigamesManager.Mode.EXTRA_PARKOUR) {
            hub.leaveCurrentMode(p);
        }
        hub.setPlayerMode(id, MinigamesManager.Mode.EXTRA_PARKOUR);
        activeMap.put(id, map);
        hub.resetPlayerClean(p, GameMode.ADVENTURE);

        if (resetProgress) {
            checkpoints.remove(cpKey(id, map));
            saveCheckpoints();
        }
        giveItems(p);
        teleportToCurrentCp(p, w, map);
        updateScoreboard(p);

        p.sendMessage(map.displayName + " §8| §aКарта загружена без конфликтов с Пирамидой!");
        p.sendMessage("§7Чекпоинт сохраняется на плитах (§f/cp set§7 — вручную, §f/cp§7 — назад, §f/cp reset§7 — заново). Меню: §f/parkour menu");
    }

    public void leavePlayer(Player p) {
        if (p == null) return;
        UUID id = p.getUniqueId();
        activeMap.remove(id);
        p.removePotionEffect(PotionEffectType.LEVITATION);
        p.removePotionEffect(PotionEffectType.SLOW_FALLING);
    }

    public boolean isPlayerOnExtraMap(UUID id) {
        return activeMap.containsKey(id);
    }

    public boolean handleCheckpointCommand(Player p, String[] args) {
        UUID id = p.getUniqueId();
        ParkourMap map = activeMap.get(id);
        if (map == null || hub.getPlayerMode(id) != MinigamesManager.Mode.EXTRA_PARKOUR) {
            return false;
        }
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "back";
        World w = getOrLoadWorld(map);
        if (w == null) return true;

        if (sub.equals("reset") || sub.equals("сброс") || sub.equals("clear")) {
            checkpoints.remove(cpKey(id, map));
            saveCheckpoints();
            teleportToCurrentCp(p, w, map);
            p.sendMessage("§e↺ Чекпоинт " + map.displayName + " §eсброшен — вы на старте!");
            updateScoreboard(p);
            return true;
        }
        if (sub.equals("set") || sub.equals("save") || sub.equals("сохранить")) {
            Location l = p.getLocation();
            SavedCp prev = checkpoints.get(cpKey(id, map));
            int deaths = prev != null ? prev.deaths() : 0;
            checkpoints.put(cpKey(id, map), new SavedCp(l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch(), deaths));
            saveCheckpoints();
            p.playSound(l, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
            p.sendMessage("§a✔ Чекпоинт " + map.displayName + " §aсохранён!");
            return true;
        }
        teleportToCurrentCp(p, w, map);
        p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f);
        p.sendMessage("§a✔ Возврат на чекпоинт " + map.displayName);
        return true;
    }

    public void updateScoreboard(Player p) {
        if (p == null || !p.isOnline()) return;
        ParkourMap map = activeMap.get(p.getUniqueId());
        if (map == null) return;
        SavedCp cp = checkpoints.get(cpKey(p.getUniqueId(), map));
        int deaths = cp != null ? cp.deaths() : 0;
        List<String> lines = new ArrayList<>();
        lines.add("§8§m------------------");
        lines.add("§fКарта: " + map.displayName);
        lines.add("§fВысота Y: §b" + p.getLocation().getBlockY());
        lines.add("§fПадений: §c" + deaths);
        lines.add("§7Чекпоинт: §f/cp");
        lines.add("§7Карты: §f/parkour menu");
        lines.add("§8§m------------------");
        GameScoreboardManager.show(p, map.displayName, lines);
    }

    private void teleportToCurrentCp(Player p, World w, ParkourMap map) {
        SavedCp cp = checkpoints.get(cpKey(p.getUniqueId(), map));
        Location loc = (cp != null)
                ? new Location(w, cp.x(), cp.y(), cp.z(), cp.yaw(), cp.pitch())
                : new Location(w, map.startX, map.startY, map.startZ, map.startYaw, map.startPitch);
        p.setVelocity(new Vector(0, 0, 0));
        p.setFallDistance(0f);
        p.setFireTicks(0);
        p.removePotionEffect(PotionEffectType.LEVITATION);
        p.removePotionEffect(PotionEffectType.SLOW_FALLING);
        p.teleport(loc);
    }

    private void respawnWithDeathCount(Player p, ParkourMap map) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        if (now - lastTpMs.getOrDefault(id, 0L) < 400L) return;
        lastTpMs.put(id, now);
        String key = cpKey(id, map);
        SavedCp prev = checkpoints.get(key);
        SavedCp next = (prev != null)
                ? new SavedCp(prev.x(), prev.y(), prev.z(), prev.yaw(), prev.pitch(), prev.deaths() + 1)
                : new SavedCp(map.startX, map.startY, map.startZ, map.startYaw, map.startPitch, 1);
        checkpoints.put(key, next);
        saveCheckpoints();
        World w = getOrLoadWorld(map);
        if (w != null) teleportToCurrentCp(p, w, map);
        p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 0.9f);
        updateScoreboard(p);
    }

    private void giveItems(Player p) {
        p.getInventory().clear();
        p.getInventory().setItem(0, menuItem(Material.COMPASS, "§e§l↺ На чекпоинт (/cp)", "§7ПКМ — вернуться на сохранённую точку"));
        p.getInventory().setItem(4, menuItem(Material.LADDER, "§6§lКарты паркура", "§7ПКМ — Пирамида / Spiral 3 / Town / Дроппер"));
        p.getInventory().setItem(8, menuItem(Material.RED_BED, "§cВыйти в меню (/games)", "§7ПКМ — список всех игр"));
    }

    // ==================== Event Handlers ====================

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        String wn = e.getWorld().getName();
        if (!wn.equalsIgnoreCase(ParkourMap.SPIRAL_3.worldName) && !wn.equalsIgnoreCase(ParkourMap.TOWN.worldName)) {
            return;
        }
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
        UUID id = p.getUniqueId();
        if (hub.getPlayerMode(id) != MinigamesManager.Mode.EXTRA_PARKOUR) return;
        if (shouldSkipMovementChecks(p.getGameMode())) return;
        ParkourMap map = activeMap.get(id);
        Location to = e.getTo();
        if (map == null || to == null) return;

        // 1. Спасение при падении в бездну
        if (to.getY() < map.voidResetY) {
            respawnWithDeathCount(p, map);
            return;
        }

        // 2. Оригинальные зоны левитации / плавного падения и сброса левитации Spiral 3
        if (map == ParkourMap.SPIRAL_3) {
            if (shouldClearSpiral3Levitation(to.getX(), to.getY(), to.getZ())) {
                p.removePotionEffect(PotionEffectType.LEVITATION);
            }
            EffectZone z = matchSpiral3Zone(to.getX(), to.getY(), to.getZ());
            if (z != null) {
                PotionEffectType type = z.effect() == ZoneEffect.SLOW_FALLING
                        ? PotionEffectType.SLOW_FALLING
                        : PotionEffectType.LEVITATION;
                p.addPotionEffect(new PotionEffect(type, 25, z.amplifier(), true, false, false));
            }
        }

        // 3. Оригинальный телепорт-пад и финиш Parkour Town
        if (map == ParkourMap.TOWN) {
            long now = System.currentTimeMillis();
            if (isTownTeleportPad(to.getX(), to.getY(), to.getZ()) && now - lastTpMs.getOrDefault(id, 0L) > 1000L) {
                lastTpMs.put(id, now);
                p.teleport(to.clone().add(-11, 12, 8));
                p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.3f);
                return;
            }
            if (isTownFinish(to.getX(), to.getY(), to.getZ()) && now - lastWinMs.getOrDefault(id, 0L) > 10_000L) {
                lastWinMs.put(id, now);
                hub.recordWin(p);
                p.sendTitle("§6§l🏆 ПОБЕДА!", "§aВы прошли Parkour Town!", 5, 70, 15);
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                spawnVictoryFirework(p.getLocation());
            }
        }

        // 4. Автосохранение чекпоинтов на плитах / золотых и изумрудных блоках
        long now = System.currentTimeMillis();
        if (now - lastCpMs.getOrDefault(id, 0L) >= 1800L) {
            Material atFeet = to.getBlock().getType();
            Material below = to.clone().subtract(0, 0.25, 0).getBlock().getType();
            if (ParkourCheckpointStore.isCheckpointTriggerBlock(atFeet.name())
                    || ParkourCheckpointStore.isCheckpointTriggerBlock(below.name())) {
                lastCpMs.put(id, now);
                String key = cpKey(id, map);
                SavedCp prev = checkpoints.get(key);
                int deaths = prev != null ? prev.deaths() : 0;
                checkpoints.put(key, new SavedCp(to.getX(), to.getY(), to.getZ(), to.getYaw(), to.getPitch(), deaths));
                saveCheckpoints();
                p.playSound(to, Sound.BLOCK_NOTE_BLOCK_HARP, 0.5f, 2.0f);
                p.sendActionBar("§a✔ Чекпоинт " + map.displayName + " §aсохранён!");
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        UUID id = p.getUniqueId();
        if (hub.getPlayerMode(id) != MinigamesManager.Mode.EXTRA_PARKOUR) return;
        e.setCancelled(true);
        ParkourMap map = activeMap.get(id);
        if (map == null) return;
        EntityDamageEvent.DamageCause c = e.getCause();
        if (c == EntityDamageEvent.DamageCause.VOID || c == EntityDamageEvent.DamageCause.LAVA
                || c == EntityDamageEvent.DamageCause.FIRE || c == EntityDamageEvent.DamageCause.FIRE_TICK
                || c == EntityDamageEvent.DamageCause.FALL && e.getDamage() >= 18.0) {
            respawnWithDeathCount(p, map);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        if (hub.getPlayerMode(e.getPlayer().getUniqueId()) == MinigamesManager.Mode.EXTRA_PARKOUR) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        if (hub.getPlayerMode(e.getPlayer().getUniqueId()) == MinigamesManager.Mode.EXTRA_PARKOUR) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (hub.getPlayerMode(p.getUniqueId()) != MinigamesManager.Mode.EXTRA_PARKOUR) return;
        ItemStack item = e.getItem();
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return;
        String name = item.getItemMeta().getDisplayName();
        if (name.contains("На чекпоинт")) {
            e.setCancelled(true);
            handleCheckpointCommand(p, new String[0]);
        } else if (name.contains("Карты паркура")) {
            e.setCancelled(true);
            openParkourMenu(p);
        }
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!(e.getView().getTopInventory().getHolder() instanceof ParkourMenuHolder)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        int slot = e.getSlot();
        p.closeInventory();
        switch (slot) {
            case 10 -> hub.joinParkour(p, false);
            case 11 -> joinMap(p, ParkourMap.SPIRAL_3, false);
            case 12 -> joinMap(p, ParkourMap.TOWN, false);
            case 14 -> { if (dropper != null) dropper.joinEasyDropper(p); }
            case 15 -> { if (dropper != null) dropper.joinDropper(p); }
            case 22 -> hub.openGamesMenu(p);
        }
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof ParkourMenuHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        activeMap.remove(e.getPlayer().getUniqueId());
    }

    // ==================== Persistence ====================

    private void loadCheckpoints() {
        checkpoints.clear();
        if (!cpFile.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(cpFile);
        for (String key : yml.getKeys(false)) {
            SavedCp cp = SavedCp.deserialize(yml.getString(key));
            if (cp != null) checkpoints.put(key, cp);
        }
    }

    private void saveCheckpoints() {
        try {
            if (cpFile.getParentFile() != null && !cpFile.getParentFile().exists()) {
                cpFile.getParentFile().mkdirs();
            }
            YamlConfiguration yml = new YamlConfiguration();
            for (Map.Entry<String, SavedCp> e : checkpoints.entrySet()) {
                yml.set(e.getKey(), e.getValue().serialize());
            }
            yml.save(cpFile);
        } catch (IOException ignored) {
        }
    }

    private void spawnVictoryFirework(Location loc) {
        if (loc.getWorld() == null) return;
        Firework fw = (Firework) loc.getWorld().spawnEntity(loc.clone().add(0, 1.5, 0), EntityType.FIREWORK_ROCKET);
        FireworkMeta fm = fw.getFireworkMeta();
        fm.addEffect(FireworkEffect.builder()
                .withColor(Color.YELLOW, Color.AQUA, Color.LIME)
                .with(FireworkEffect.Type.BALL_LARGE)
                .withFlicker().withTrail().build());
        fm.setPower(1);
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
