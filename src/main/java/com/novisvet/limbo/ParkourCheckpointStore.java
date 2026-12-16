package com.novisvet.limbo;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Постоянное хранилище чекпоинтов и инвентаря Паркур-Пирамиды.
 * Сохраняет прогресс игрока при переходе в SkyWars / TNT Run / Sumo / Mace / Spleef,
 * при возврате на основной сервер и даже при перезапуске лимбо-сервера!
 */
public class ParkourCheckpointStore {

    public record CheckpointData(String world, double x, double y, double z, float yaw, float pitch, int level) {
        public String serialize() {
            return String.format(Locale.US, "%s;%.2f;%.2f;%.2f;%.1f;%.1f;%d", world, x, y, z, yaw, pitch, level);
        }

        public static CheckpointData deserialize(String raw) {
            if (raw == null || raw.isBlank()) return null;
            String[] p = raw.split(";");
            if (p.length < 6) return null;
            try {
                String w = p[0];
                double x = Double.parseDouble(p[1]);
                double y = Double.parseDouble(p[2]);
                double z = Double.parseDouble(p[3]);
                float yaw = Float.parseFloat(p[4]);
                float pitch = Float.parseFloat(p[5]);
                int lvl = p.length >= 7 ? Integer.parseInt(p[6]) : 0;
                return new CheckpointData(w, x, y, z, yaw, pitch, lvl);
            } catch (NumberFormatException ex) {
                return null;
            }
        }

        public Location toLocation() {
            World w = Bukkit.getWorld(world);
            if (w == null) return null;
            return new Location(w, x, y, z, yaw, pitch);
        }
    }

    private final File file;
    private final Map<UUID, CheckpointData> checkpoints = new HashMap<>();
    private final Map<UUID, ItemStack[]> savedParkourInventories = new HashMap<>();

    public ParkourCheckpointStore(File dataFolder) {
        this.file = new File(dataFolder, "parkour_checkpoints.yml");
        load();
    }

    public static boolean isCheckpointTriggerBlock(String materialName) {
        if (materialName == null || materialName.isBlank()) return false;
        String n = materialName.toUpperCase(Locale.ROOT);
        return n.endsWith("_PRESSURE_PLATE")
                || n.equals("EMERALD_BLOCK")
                || n.equals("GOLD_BLOCK")
                || n.equals("DIAMOND_BLOCK")
                || n.equals("BEACON");
    }

    public static boolean isSafeGroundName(String materialName) {
        if (materialName == null || materialName.isBlank()) return false;
        String n = materialName.toUpperCase(Locale.ROOT);
        if (n.equals("AIR") || n.equals("CAVE_AIR") || n.equals("VOID_AIR")
                || n.equals("WATER") || n.equals("LAVA") || n.equals("FIRE")
                || n.equals("SOUL_FIRE") || n.equals("CACTUS") || n.equals("MAGMA_BLOCK")
                || n.equals("POWDER_SNOW") || n.equals("COBWEB")) {
            return false;
        }
        return true;
    }

    public static int detectParkourLevel(Player p) {
        if (p == null) return 0;
        try {
            Scoreboard sb = p.getScoreboard();
            if (sb == null) sb = Bukkit.getScoreboardManager().getMainScoreboard();
            if (sb == null) return 0;
            for (Objective obj : sb.getObjectives()) {
                String name = obj.getName().toLowerCase(Locale.ROOT);
                String disp = obj.getDisplayName().toLowerCase(Locale.ROOT);
                if (name.contains("level") || disp.contains("level") || name.contains("stage") || name.contains("cp")) {
                    Score sc = obj.getScore(p.getName());
                    if (sc.isScoreSet() && sc.getScore() > 0) {
                        return sc.getScore();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    public void saveCheckpoint(Player p, boolean saveInventory) {
        if (p == null) return;
        Location loc = p.getLocation();
        if (loc.getWorld() == null || !loc.getWorld().getName().equalsIgnoreCase("world_parkour")) {
            return;
        }
        // Сохраняем только если под ногами безопасный блок (не в воздухе и не в воде)
        Material below = loc.clone().subtract(0, 0.25, 0).getBlock().getType();
        Material atFeet = loc.getBlock().getType();
        if (!isSafeGroundName(below.name()) || atFeet == Material.WATER || atFeet == Material.LAVA) {
            // Если игрок в воздухе/воде, но у него ещё нет сохранённого чекпоинта, не перезаписываем хороший!
            if (checkpoints.containsKey(p.getUniqueId())) {
                if (saveInventory) saveParkourInventory(p);
                return;
            }
        }
        int detectedLvl = detectParkourLevel(p);
        CheckpointData prev = checkpoints.get(p.getUniqueId());
        int bestLvl = prev != null ? Math.max(prev.level(), detectedLvl) : detectedLvl;

        CheckpointData data = new CheckpointData(
                loc.getWorld().getName(),
                loc.getX(), loc.getY(), loc.getZ(),
                loc.getYaw(), loc.getPitch(),
                bestLvl
        );
        checkpoints.put(p.getUniqueId(), data);
        if (saveInventory) {
            saveParkourInventory(p);
        }
        saveToDisk();
    }

    public void saveParkourInventory(Player p) {
        if (p == null) return;
        ItemStack[] contents = p.getInventory().getContents();
        ItemStack[] copy = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) {
            copy[i] = contents[i] == null ? null : contents[i].clone();
        }
        savedParkourInventories.put(p.getUniqueId(), copy);
    }

    public boolean restoreParkourInventory(Player p) {
        ItemStack[] saved = savedParkourInventories.get(p.getUniqueId());
        if (saved == null) return false;
        ItemStack[] copy = new ItemStack[saved.length];
        for (int i = 0; i < saved.length; i++) {
            copy[i] = saved[i] == null ? null : saved[i].clone();
        }
        p.getInventory().setContents(copy);
        return true;
    }

    public CheckpointData getCheckpoint(UUID id) {
        return checkpoints.get(id);
    }

    public void clearCheckpoint(UUID id) {
        checkpoints.remove(id);
        savedParkourInventories.remove(id);
        saveToDisk();
    }

    public void load() {
        checkpoints.clear();
        if (!file.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        for (String key : yml.getKeys(false)) {
            try {
                UUID id = UUID.fromString(key);
                CheckpointData cp = CheckpointData.deserialize(yml.getString(key));
                if (cp != null) checkpoints.put(id, cp);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void saveToDisk() {
        try {
            if (file.getParentFile() != null && !file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            YamlConfiguration yml = new YamlConfiguration();
            for (Map.Entry<UUID, CheckpointData> e : checkpoints.entrySet()) {
                yml.set(e.getKey().toString(), e.getValue().serialize());
            }
            yml.save(file);
        } catch (IOException ignored) {
        }
    }
}
