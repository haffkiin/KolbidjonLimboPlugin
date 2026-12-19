package com.novisvet.limbo;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Difficulty;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Ghast;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Единый движок мини-игр на лимбо-сервере:
 * - SkyWars (CubeCraft-стиль: 2 карты, Basic/Normal/OP голосование, Double HP/Low Gravity, 6 китов, рефилл, авто-ресет)
 * - TNT Run (3 этажа, полноценные раунды, победитель, наблюдатели, двойной прыжок, анти-кемпинг стен)
 * - Sumo Knockback (скинь соперников в бездну, учёт киллов и серий)
 * - Mace + Wind Charge FFA (26.2 арена с батутами и башнями, учёт киллов в бездну)
 * - Spleef (2-этажная снежная арена, полноценные раунды, победитель, снежки ломают снег)
 * - Возврат в Паркур-Пирамиду
 */
public class MinigamesManager implements Listener {

    public enum Mode {
        PARKOUR, EXTRA_PARKOUR, DROPPER, SKYWARS, BEDWARS, TNTRUN, SUMO, MACE_FFA, SPLEEF,
        COOKIE_MILK, GRAVITY_SWAP, GIFT_HEIST, GLASS_BRIDGE, HIDE_SEEK
    }

    public enum MatchOutcome {
        CONTINUE, WINNER_FOUND, SOLO_FINISHED, DRAW
    }

    private enum RoundState {
        IDLE, COUNTDOWN, ACTIVE, ENDING
    }

    // Координаты арен в пустом мире world_minigames (разнесены далеко друг от друга)
    private static final int SW_OX = 0, SW_OZ = 0;
    private static final int TNT_OX = 500, TNT_OZ = 0;
    private static final int SUMO_OX = 1000, SUMO_OZ = 0;
    private static final int MACE_OX = 1500, MACE_OZ = 0;
    private static final int SPLEEF_OX = 2000, SPLEEF_OZ = 0;

    private static final long LAST_ATTACKER_WINDOW_MS = 8_000L;
    private static final double[][] FOOT_OFFSETS = {
            {0.0, 0.0},
            {0.28, 0.28},
            {0.28, -0.28},
            {-0.28, 0.28},
            {-0.28, -0.28}
    };

    private final KolbidjonLimboPlugin plugin;
    private final Random rnd = new Random();
    private World arenaWorld;

    private final Map<UUID, Mode> playerMode = new HashMap<>();
    private final Map<UUID, Integer> sessionWins = new HashMap<>();
    private final Map<UUID, Integer> ffaStreak = new HashMap<>();
    private final Map<UUID, UUID> lastDamager = new HashMap<>();
    private final Map<UUID, Long> lastDamagedAtMs = new HashMap<>();

    // --- SkyWars state ---
    private RoundState swState = RoundState.IDLE;
    private int swMatchToken = 0;
    private ArenaBuilder.SkyWarsTheme swTheme = ArenaBuilder.SkyWarsTheme.SAKURA;
    private ArenaBuilder.SkyWarsLayout swLayout;
    private final List<UUID> swParticipants = new ArrayList<>();
    private final Set<UUID> swAlive = new HashSet<>();
    private int swStartedCount = 0;
    private final Map<UUID, SkyWarsLootAndKits.LootTier> swLootVotes = new HashMap<>();
    private final Map<UUID, SkyWarsLootAndKits.GameModifier> swModVotes = new HashMap<>();
    private final Map<UUID, SkyWarsLootAndKits.Kit> swKits = new HashMap<>();
    private SkyWarsLootAndKits.LootTier swActiveTier = SkyWarsLootAndKits.LootTier.NORMAL;
    private SkyWarsLootAndKits.GameModifier swActiveMod = SkyWarsLootAndKits.GameModifier.STANDARD;
    private int swCountdown = 0;
    private int swElapsedSec = 0;
    private BukkitTask swTask;

    // --- TNT Run state ---
    private RoundState tntState = RoundState.IDLE;
    private int tntMatchToken = 0;
    private final List<UUID> tntParticipants = new ArrayList<>();
    private final Set<UUID> tntAlive = new HashSet<>();
    private final Set<Long> tntScheduledBlocks = new HashSet<>();
    private final Map<UUID, Integer> tntDoubleJumps = new HashMap<>();
    private final Map<UUID, Long> tntDoubleJumpCdMs = new HashMap<>();
    private int tntStartedCount = 0;
    private int tntCountdown = 0;
    private int tntElapsedSec = 0;
    private BukkitTask tntSecondTask;
    private BukkitTask tntFloorTask;

    // --- Spleef state ---
    private RoundState spleefState = RoundState.IDLE;
    private int spleefMatchToken = 0;
    private final List<UUID> spleefParticipants = new ArrayList<>();
    private final Set<UUID> spleefAlive = new HashSet<>();
    private int spleefStartedCount = 0;
    private int spleefCountdown = 0;
    private int spleefElapsedSec = 0;
    private BukkitTask spleefSecondTask;

    // --- FFA / Sumo built flags ---
    private boolean sumoBuilt = false;
    private boolean maceBuilt = false;

    // --- Parkour Checkpoints ---
    private final ParkourCheckpointStore checkpointStore;
    private final Map<UUID, Long> lastAutoCheckpointMs = new HashMap<>();
    private final Map<UUID, Integer> lastSeenParkourLevel = new HashMap<>();
    private BedWarsManager bedWars;
    private CookieMilkGame cookieMilk;
    private UniqueMinigamesManager uniqueGames;
    private DropperManager dropper;
    private ExtraParkourManager extraParkour;
    private final LobbyConfig lobbyConfig = new LobbyConfig();
    private final SkyWarsWorldManager swWorlds = new SkyWarsWorldManager(this);

    public void setBedWarsManager(BedWarsManager bw) {
        this.bedWars = bw;
    }

    public void setCookieMilkGame(CookieMilkGame cm) {
        this.cookieMilk = cm;
    }

    public void setUniqueMinigames(UniqueMinigamesManager ug) {
        this.uniqueGames = ug;
    }

    public void setDropperManager(DropperManager dr) {
        this.dropper = dr;
    }

    public void setExtraParkourManager(ExtraParkourManager ep) {
        this.extraParkour = ep;
    }

    public LobbyConfig getLobbyConfig() {
        return lobbyConfig;
    }

    public void setPlayerMode(UUID id, Mode mode) {
        playerMode.put(id, mode);
    }

    public Mode getPlayerMode(UUID id) {
        return playerMode.getOrDefault(id, Mode.PARKOUR);
    }

    public void resetPlayerClean(Player p, GameMode gm) {
        resetPlayerStats(p);
        p.setGameMode(gm);
        p.setAllowFlight(gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR);
        p.setFlying(false);
    }

    public World getOrCreateArenaWorldPublic() {
        return getOrCreateArenaWorld();
    }

    public void prepareJoinBedWars(Player p) {
        leaveCurrentMode(p);
        playerMode.put(p.getUniqueId(), Mode.BEDWARS);
        resetPlayerStats(p);
    }

    // Custom InventoryHolders for safe GUI handling
    private static class GamesMenuHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
    private static class SwMapHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
    private static class BwMapHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
    private static class SwVoteHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
    private static class SwKitHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public MinigamesManager(KolbidjonLimboPlugin plugin) {
        this.plugin = plugin;
        this.checkpointStore = new ParkourCheckpointStore(plugin.getDataFolder());
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickClassicScoreboards, 20L, 20L);
    }

    private void tickClassicScoreboards() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            Mode m = playerMode.getOrDefault(id, Mode.PARKOUR);
            if (m == Mode.DROPPER) {
                if (dropper != null) dropper.updateScoreboard(p);
                continue;
            }
            if (m == Mode.EXTRA_PARKOUR) {
                if (extraParkour != null) extraParkour.updateScoreboard(p);
                continue;
            }
            if (m == Mode.PARKOUR || m == Mode.COOKIE_MILK || m == Mode.GRAVITY_SWAP
                    || m == Mode.GIFT_HEIST || m == Mode.GLASS_BRIDGE || m == Mode.HIDE_SEEK) {
                continue;
            }
            List<String> lines = new ArrayList<>();
            lines.add("§8§m------------------");
            int wins = sessionWins.getOrDefault(id, 0);
            switch (m) {
                case SKYWARS -> {
                    lines.add("§fКарта: " + SkyWarsWorldManager.mapDisplayName(swTheme));
                    lines.add("§fЛут: " + swActiveTier.displayName);
                    lines.add("§fЖивых: §a" + swAlive.size() + "§7/§f" + swParticipants.size());
                    lines.add("§fПобед: §e" + wins);
                    lines.add("§8§m------------------");
                    GameScoreboardManager.show(p, "§d§l🏝 SKYWARS", lines);
                }
                case BEDWARS -> {
                    int cnt = bedWars != null ? bedWars.getParticipantCount() : 0;
                    if (bedWars != null && bedWars.isMatchActive()) {
                        lines.add("§fКарта: " + bedWars.getCurrentTheme().displayName);
                        for (BedWarsManager.BwTeam t : BedWarsManager.BwTeam.values()) {
                            if (!bedWars.isTeamInMatch(t)) continue;
                            String st = bedWars.isBedAlive(t)
                                    ? "§a✔"
                                    : (bedWars.getTeamAliveCount(t) > 0 ? "§e" + bedWars.getTeamAliveCount(t) : "§c☠");
                            lines.add(t.displayName + "§7: " + st);
                        }
                    } else {
                        lines.add("§fРежим: §c4 Команды");
                        lines.add("§fИгроков: §a" + cnt + "/8");
                        lines.add("§7Магазин: ПКМ по жителю");
                    }
                    lines.add("§fПобед: §e" + wins);
                    lines.add("§8§m------------------");
                    GameScoreboardManager.show(p, "§c§l🛏 BEDWARS", lines);
                }
                case TNTRUN -> {
                    lines.add("§fЖивых: §a" + tntAlive.size() + "§7/§f" + tntParticipants.size());
                    lines.add("§fДвойных прыжков: §b" + tntDoubleJumps.getOrDefault(id, 0));
                    lines.add("§fПобед: §e" + wins);
                    lines.add("§8§m------------------");
                    GameScoreboardManager.show(p, "§c§l💣 TNT RUN", lines);
                }
                case SPLEEF -> {
                    lines.add("§fЖивых: §a" + spleefAlive.size() + "§7/§f" + spleefParticipants.size());
                    lines.add("§fПобед: §e" + wins);
                    lines.add("§8§m------------------");
                    GameScoreboardManager.show(p, "§f§l❄ SPLEEF", lines);
                }
                case SUMO -> {
                    lines.add("§fИгроков: §a" + countInMode(Mode.SUMO));
                    lines.add("§fСерия киллов: §6" + ffaStreak.getOrDefault(id, 0));
                    lines.add("§fПобед: §e" + wins);
                    lines.add("§8§m------------------");
                    GameScoreboardManager.show(p, "§6§l🥊 SUMO", lines);
                }
                case MACE_FFA -> {
                    lines.add("§fИгроков: §a" + countInMode(Mode.MACE_FFA));
                    lines.add("§fСерия киллов: §b" + ffaStreak.getOrDefault(id, 0));
                    lines.add("§fПобед: §e" + wins);
                    lines.add("§8§m------------------");
                    GameScoreboardManager.show(p, "§b§l🔨 MACE FFA", lines);
                }
                default -> {}
            }
        }
    }

    public ParkourCheckpointStore getCheckpointStore() {
        return checkpointStore;
    }

    // ==================== Pure Testable Helpers ====================

    public static MatchOutcome evaluateEliminationOutcome(int startedPlayers, int aliveCount) {
        if (startedPlayers >= 2) {
            if (aliveCount >= 2) return MatchOutcome.CONTINUE;
            if (aliveCount == 1) return MatchOutcome.WINNER_FOUND;
            return MatchOutcome.DRAW;
        }
        if (startedPlayers == 1) {
            return aliveCount >= 1 ? MatchOutcome.CONTINUE : MatchOutcome.SOLO_FINISHED;
        }
        return MatchOutcome.DRAW;
    }

    public static double[][] collectFootBlockOffsets() {
        return FOOT_OFFSETS;
    }

    public static boolean isTntRunBreakableFloor(Material mat) {
        return mat == Material.SAND || mat == Material.RED_SAND || mat == Material.GRAVEL;
    }

    public static boolean shouldCreditLastAttacker(long nowMs, long lastHitMs, long windowMs) {
        return lastHitMs > 0L && nowMs >= lastHitMs && (nowMs - lastHitMs) <= windowMs;
    }

    public static boolean shouldBlockMobSpawn(CreatureSpawnEvent.SpawnReason reason) {
        if (reason == null) return true;
        return reason != CreatureSpawnEvent.SpawnReason.CUSTOM && reason != CreatureSpawnEvent.SpawnReason.COMMAND;
    }

    public static boolean shouldBlockParkourEffectInMode(Mode mode) {
        return mode != null && mode != Mode.PARKOUR;
    }

    public static boolean needsSafeJoinRecovery(String worldName, boolean isSpectator) {
        if (isSpectator) return true;
        if (worldName == null || worldName.isBlank()) return false;
        return !worldName.equalsIgnoreCase("world_parkour") && !worldName.equalsIgnoreCase("world");
    }

    public static ArenaBuilder.SkyWarsTheme parseSkyWarsTheme(String arg) {
        if (arg == null || arg.isBlank()) return ArenaBuilder.SkyWarsTheme.SAKURA;
        String low = arg.trim().toLowerCase(java.util.Locale.ROOT);
        if (low.startsWith("b") || low.startsWith("v") || low.contains("кост") || low.contains("вулк")) {
            return ArenaBuilder.SkyWarsTheme.VOLCANO;
        }
        if (low.startsWith("sp") || low.startsWith("f") || low.contains("шпил") || low.contains("лед")) {
            return ArenaBuilder.SkyWarsTheme.FROST_PALACE;
        }
        if (low.startsWith("c") || low.startsWith("g") || low.contains("клас")) {
            return ArenaBuilder.SkyWarsTheme.SKY_GARDENS;
        }
        if (low.startsWith("m") || low.contains("мари")) {
            return ArenaBuilder.SkyWarsTheme.MARIO;
        }
        return ArenaBuilder.SkyWarsTheme.SAKURA;
    }

    public void configureNoMobsWorld(World w) {
        if (w == null) return;
        try { w.setPVP(true); } catch (Throwable ignored) {}
        try { w.setDifficulty(Difficulty.NORMAL); } catch (Throwable ignored) {}
        try { w.setGameRule(GameRule.DO_MOB_SPAWNING, false); } catch (Throwable ignored) {}
        try { w.setGameRule(GameRule.DO_INSOMNIA, false); } catch (Throwable ignored) {}
        try { w.setGameRule(GameRule.DO_PATROL_SPAWNING, false); } catch (Throwable ignored) {}
        try { w.setGameRule(GameRule.DO_TRADER_SPAWNING, false); } catch (Throwable ignored) {}
        try { w.setGameRule(GameRule.DO_WEATHER_CYCLE, false); } catch (Throwable ignored) {}
        try { w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false); } catch (Throwable ignored) {}
        if (w.getEnvironment() == World.Environment.NORMAL) {
            try {
                w.setStorm(false);
                w.setThundering(false);
                w.setTime(6000L);
            } catch (Throwable ignored) {}
        }
        for (LivingEntity ent : w.getLivingEntities()) {
            if (isHostileMob(ent)) {
                ent.remove();
            }
        }
    }

    private static boolean isHostileMob(LivingEntity ent) {
        return ent instanceof Monster
                || ent instanceof Phantom
                || ent instanceof Slime
                || ent instanceof MagmaCube
                || ent instanceof Ghast
                || ent instanceof Hoglin
                || ent instanceof Shulker;
    }

    private static long packBlockCoords(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
    }

    public boolean isInActiveCompetitiveMatch(UUID playerId) {
        Mode m = playerMode.getOrDefault(playerId, Mode.PARKOUR);
        if (m == Mode.SKYWARS && (swState == RoundState.ACTIVE || swState == RoundState.COUNTDOWN)) return true;
        if (m == Mode.BEDWARS && bedWars != null && bedWars.isMatchActiveOrCountdown() && bedWars.isParticipant(playerId)) return true;
        if (m == Mode.TNTRUN && (tntState == RoundState.ACTIVE || tntState == RoundState.COUNTDOWN) && tntAlive.contains(playerId)) return true;
        if (m == Mode.SPLEEF && (spleefState == RoundState.ACTIVE || spleefState == RoundState.COUNTDOWN) && spleefAlive.contains(playerId)) return true;
        if (m == Mode.COOKIE_MILK && cookieMilk != null && cookieMilk.isActiveMatch() && cookieMilk.isParticipant(playerId)) return true;
        if ((m == Mode.GRAVITY_SWAP || m == Mode.GIFT_HEIST || m == Mode.GLASS_BRIDGE || m == Mode.HIDE_SEEK)
                && uniqueGames != null && uniqueGames.isInActiveMatch(playerId)) return true;
        return false;
    }

    public boolean isPvpAllowedHere(Player p) {
        Mode m = playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR);
        if (m == Mode.SKYWARS) return swState == RoundState.ACTIVE && swAlive.contains(p.getUniqueId());
        if (m == Mode.BEDWARS) return bedWars != null && bedWars.isMatchActiveOrCountdown() && bedWars.isParticipant(p.getUniqueId());
        if (m == Mode.SUMO || m == Mode.MACE_FFA) return true;
        if (uniqueGames != null && uniqueGames.isPvpAllowed(p.getUniqueId())) return true;
        return false;
    }

    private int countInMode(Mode mode) {
        int count = 0;
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (playerMode.getOrDefault(pl.getUniqueId(), Mode.PARKOUR) == mode) {
                count++;
            }
        }
        return count;
    }

    public World getOrCreateArenaWorld() {
        if (arenaWorld != null) return arenaWorld;
        arenaWorld = Bukkit.getWorld("world_minigames");
        if (arenaWorld == null) {
            WorldCreator wc = new WorldCreator("world_minigames");
            wc.generator(new VoidChunkGenerator());
            wc.generateStructures(false);
            arenaWorld = wc.createWorld();
            if (arenaWorld != null) {
                arenaWorld.setKeepSpawnInMemory(false);
                arenaWorld.setAutoSave(false);
                configureNoMobsWorld(arenaWorld);
            }
        } else {
            configureNoMobsWorld(arenaWorld);
        }
        return arenaWorld;
    }

    // ==================== GUI /games ====================

    public void openGamesMenu(Player p) {
        int wins = sessionWins.getOrDefault(p.getUniqueId(), 0);
        Inventory inv = Bukkit.createInventory(new GamesMenuHolder(), 45, "§6§l✦ Мини-игры Novi Svet ✦");

        ItemStack border = menuItem(Material.GRAY_STAINED_GLASS_PANE, "§8");
        for (int i = 0; i < 45; i++) {
            if (i < 9 || i >= 36 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, border);
        }

        int bwCount = bedWars != null ? bedWars.getParticipantCount() : 0;
        int cmCount = cookieMilk != null ? cookieMilk.getParticipantCount() : 0;
        int gravCount = uniqueGames != null ? uniqueGames.getGravityCount() : 0;
        int giftCount = uniqueGames != null ? uniqueGames.getGiftCount() : 0;
        int brCount = uniqueGames != null ? uniqueGames.getBridgeCount() : 0;
        int hsCount = uniqueGames != null ? uniqueGames.getHideSeekCount() : 0;

        // Ряд 2: Главные режимы (настоящие карты!)
        inv.setItem(10, menuItem(Material.ENDER_EYE, "§d§l🏝 SkyWars §7(5 карт)",
                "§75 скачанных карт: Oriental, Bones,",
                "§7Spire, Classic и Super Mario!",
                "§7Голосование Basic/Normal/OP + 8 китов",
                "§7Игроков сейчас: §f" + swParticipants.size(), "", "§a▸ Нажмите — выбрать карту (/sw)"));
        inv.setItem(11, menuItem(Material.RED_BED, "§c§l🛏 BedWars §7(3 темы)",
                "§74 команды, магазин, улучшения, фаерболы,",
                "§7мгновенный TNT, алмазная кирка, Булава!",
                "§7Игроков сейчас: §f" + bwCount + "/8", "", "§a▸ Нажмите — выбрать карту (/bw)"));
        inv.setItem(12, menuItem(Material.COMPASS, "§e§l🕵 Прятки §7(Зимний город)",
                "§725 сек на прятки в большом зимнем городе!",
                "§7Радар-компас, дразнилки-салюты, заражение!",
                "§7Игроков: §f" + hsCount + " §8| §7Мин: §e" + lobbyConfig.getMinPlayers("hideseek"), "", "§a▸ Нажмите, чтобы играть (/hs)"));
        inv.setItem(13, menuItem(Material.RED_SHULKER_BOX, "§c§l🎁 Охота за Подарками",
                "§7Ищи подарки по Зимнему городу за 90 сек!",
                "§7Обычные +1, Ледяные +2 + Скорость, Золотые +3!",
                "§7Игроков: §f" + giftCount + " §8| §7Мин: §e" + lobbyConfig.getMinPlayers("gifts"), "", "§a▸ Нажмите, чтобы играть (/gifts)"));
        inv.setItem(14, menuItem(Material.LADDER, "§e§l🏔 Паркур §7(3 реальные карты)",
                "§7Пирамида, Spiral 3 и Parkour Town!",
                "§7Каждая карта изолирована без конфликтов.",
                "§7Игроков: §f" + (countInMode(Mode.PARKOUR) + countInMode(Mode.EXTRA_PARKOUR)), "", "§a▸ Нажмите — выбрать карту (/parkour menu)"));
        inv.setItem(15, menuItem(Material.COOKIE, "§6§l🍪 Новогодняя Печенька",
                "§7Пряничная Деревня! Дёргай рычаг и успей",
                "§7набрать 100% молока! 🎅 Замри / ☕ Какао x2!",
                "§7Игроков: §f" + cmCount + " §8| §7Мин: §e" + lobbyConfig.getMinPlayers("cookie"), "", "§a▸ Нажмите, чтобы играть (/cookie)"));
        inv.setItem(16, menuItem(Material.LIGHT_BLUE_STAINED_GLASS, "§b§l🧊 Хрустальный Мост",
                "§716 рядов стекла (крепкое / хрупкое)!",
                "§7Снежок-ОТК + Толчок соседа + Сгущёнка!",
                "§7Игроков: §f" + brCount + " §8| §7Мин: §e" + lobbyConfig.getMinPlayers("bridge"), "", "§a▸ Нажмите, чтобы играть (/bridge)"));

        // Ряд 3: Быстрые аркады и PvP
        inv.setItem(20, menuItem(Material.TNT, "§c§l💣 TNT Run",
                "§73 этажа, исчезающий пол, 3 двойных прыжка!",
                "§7Игроков: §f" + countInMode(Mode.TNTRUN), "", "§a▸ Нажмите, чтобы играть (/tntrun)"));
        inv.setItem(21, menuItem(Material.DIAMOND_SHOVEL, "§f§l❄ Spleef",
                "§72 снежных этажа, снежки ломают снег!",
                "§7Игроков: §f" + countInMode(Mode.SPLEEF), "", "§a▸ Нажмите, чтобы играть (/spleef)"));
        inv.setItem(22, menuItem(Material.BLAZE_ROD, "§b§l🌌 Грави-Шторм",
                "§7Каждые 9с смена гравитации, лёд, метеориты!",
                "§7Грави-Пушка + 3 Грави-Рывка + Обмен местами!",
                "§7Игроков: §f" + gravCount + " §8| §7Мин: §e" + lobbyConfig.getMinPlayers("gravity"), "", "§a▸ Нажмите, чтобы играть (/gravity)"));
        inv.setItem(23, menuItem(Material.STICK, "§6§l🥊 Sumo Knockback",
                "§7Палка Отдача III + Wind Charges!",
                "§7Игроков: §f" + countInMode(Mode.SUMO), "", "§a▸ Нажмите, чтобы играть (/sumo)"));
        inv.setItem(24, menuItem(Material.MACE, "§b§l🔨 Mace + Wind Charge FFA",
                "§7Арена 26.2 с батутами и башнями!",
                "§7Игроков: §f" + countInMode(Mode.MACE_FFA), "", "§a▸ Нажмите, чтобы играть (/mace)"));
        inv.setItem(25, menuItem(Material.WATER_BUCKET, "§b§l⬇ The Drop 2 §7(Дроппер, 10 ур.)",
                "§7Реальная карта Chocobodo (Y=313 → -63)!",
                "§7Полностью изолирована от Пирамиды.",
                "§7Игроков: §f" + countInMode(Mode.DROPPER), "", "§a▸ Нажмите, чтобы прыгнуть (/dropper)"));

        // Нижний ряд: Профиль и Возврат
        inv.setItem(39, menuItem(Material.NETHER_STAR, "§e★ Ваши победы за сессию: §f" + wins,
                "§7Все мини-игры изолированы и не сбивают", "§7ваш прогресс в Паркур-Пирамиде!"));
        inv.setItem(40, menuItem(Material.ENDER_PEARL, "§a🏠 Вернуться на основной сервер",
                "§7Перенесёт вас обратно на выживание (/back)"));
        if (p.isOp()) {
            inv.setItem(41, menuItem(Material.COMPARATOR, "§b⚙ [OP] Соло-старт (мин. 1 игрок)",
                    "§7Клик — выставить 1 игрока для всех пати-игр"));
        }
        p.openInventory(inv);
    }

    public void openSwMapMenu(Player p) {
        Inventory inv = Bukkit.createInventory(new SwMapHolder(), 27, "§d§l🏝 Выбор карты SkyWars");
        ItemStack border = menuItem(Material.GRAY_STAINED_GLASS_PANE, "§8");
        for (int i = 0; i < 27; i++) {
            if (i < 9 || i >= 18) inv.setItem(i, border);
        }
        inv.setItem(10, menuItem(Material.CHERRY_SAPLING, "§d🌸 Oriental (HiveMC)", "§7Восточные острова HiveMC", "", "§a▸ Играть"));
        inv.setItem(11, menuItem(Material.BONE, "§f☠ Bones (HiveMC)", "§7Костяные острова HiveMC", "", "§a▸ Играть"));
        inv.setItem(12, menuItem(Material.QUARTZ_PILLAR, "§b🗼 Spire (HiveMC)", "§7Высокий небесный шпиль HiveMC", "", "§a▸ Играть"));
        inv.setItem(13, menuItem(Material.GRASS_BLOCK, "§a🏝 Classic SkyWars", "§7Классические небесные острова", "", "§a▸ Играть"));
        inv.setItem(14, menuItem(Material.RED_MUSHROOM_BLOCK, "§c🍄 Super Mario", "§7Грибные острова и замок Пич", "", "§a▸ Играть"));
        inv.setItem(16, menuItem(Material.NETHER_STAR, "§e🎲 Случайная карта", "§7Выберет случайную из 5 карт", "", "§a▸ Быстрый старт"));
        inv.setItem(22, menuItem(Material.ARROW, "§7← Назад в /games"));
        p.openInventory(inv);
    }

    public void openBwMapMenu(Player p) {
        Inventory inv = Bukkit.createInventory(new BwMapHolder(), 27, "§c§l🛏 Выбор темы BedWars");
        ItemStack border = menuItem(Material.GRAY_STAINED_GLASS_PANE, "§8");
        for (int i = 0; i < 27; i++) {
            if (i < 9 || i >= 18) inv.setItem(i, border);
        }
        inv.setItem(11, menuItem(Material.SNOW_BLOCK, "§b❄ Зимняя Деревня", "§7Снежные острова, ель и лёд", "", "§a▸ Играть"));
        inv.setItem(13, menuItem(Material.QUARTZ_BLOCK, "§e☁ Небесные Замки", "§7Кварцевые бастионы и золото", "", "§a▸ Играть"));
        inv.setItem(15, menuItem(Material.POLISHED_BLACKSTONE_BRICKS, "§c🌋 Вулканические Бастионы", "§7Чернокамень, базальт и багровое дерево", "", "§a▸ Играть"));
        inv.setItem(22, menuItem(Material.ARROW, "§7← Назад в /games"));
        p.openInventory(inv);
    }

    public void openSwVoteMenu(Player p) {
        Inventory inv = Bukkit.createInventory(new SwVoteHolder(), 27, "§6§lГолосование SkyWars (CubeCraft)");
        inv.setItem(10, menuItem(SkyWarsLootAndKits.LootTier.BASIC.icon, SkyWarsLootAndKits.LootTier.BASIC.displayName,
                "§7Кожа/кольчуга, каменные мечи,", "§7хардкорное выживание."));
        inv.setItem(11, menuItem(SkyWarsLootAndKits.LootTier.NORMAL.icon, SkyWarsLootAndKits.LootTier.NORMAL.displayName,
                "§7Железо/алмаз, золотые яблоки,", "§7жемчуг и зелья."));
        inv.setItem(12, menuItem(SkyWarsLootAndKits.LootTier.OVERPOWERED.icon, SkyWarsLootAndKits.LootTier.OVERPOWERED.displayName,
                "§7Незерит Защита IV, Булава, тотемы,", "§7палки на отдачу и море Wind Charges!"));

        inv.setItem(14, menuItem(SkyWarsLootAndKits.GameModifier.STANDARD.icon, SkyWarsLootAndKits.GameModifier.STANDARD.displayName,
                "§7Обычные 20 HP и физика."));
        inv.setItem(15, menuItem(SkyWarsLootAndKits.GameModifier.DOUBLE_HEALTH.icon, SkyWarsLootAndKits.GameModifier.DOUBLE_HEALTH.displayName,
                "§7Как на CubeCraft: §c40 HP §7у всех!"));
        inv.setItem(16, menuItem(SkyWarsLootAndKits.GameModifier.LOW_GRAVITY.icon, SkyWarsLootAndKits.GameModifier.LOW_GRAVITY.displayName,
                "§7Прыгучесть III + Плавное падение!"));
        p.openInventory(inv);
    }

    public void openSwKitMenu(Player p) {
        Inventory inv = Bukkit.createInventory(new SwKitHolder(), 27, "§b§lВыбор кита SkyWars (8 китов)");
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 22};
        SkyWarsLootAndKits.Kit[] kits = SkyWarsLootAndKits.Kit.values();
        for (int i = 0; i < kits.length && i < slots.length; i++) {
            inv.setItem(slots[i], menuItem(kits[i].icon, kits[i].displayName, kits[i].lore, "", "§a▸ Выбрать кит"));
        }
        p.openInventory(inv);
    }

    // ==================== Joining Modes ====================

    public void joinParkour(Player p) {
        joinParkour(p, false);
    }

    public void joinParkour(Player p, boolean resetProgress) {
        Mode previousMode = playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR);
        if (previousMode != Mode.PARKOUR) {
            leaveCurrentMode(p);
        }
        playerMode.put(p.getUniqueId(), Mode.PARKOUR);
        if (resetProgress) {
            checkpointStore.clearCheckpoint(p.getUniqueId());
            lastSeenParkourLevel.remove(p.getUniqueId());
        }
        resetPlayerStats(p);
        p.setGameMode(GameMode.ADVENTURE);
        GameScoreboardManager.restoreParkourScoreboard(p);

        ParkourCheckpointStore.CheckpointData cp = checkpointStore.getCheckpoint(p.getUniqueId());
        Location savedLoc = (!resetProgress && cp != null) ? cp.toLocation() : null;
        if (savedLoc != null) {
            p.teleport(savedLoc);
            checkpointStore.restoreParkourInventory(p);
            String lvlText = cp.level() > 0 ? " §7(Уровень: §e" + cp.level() + "§7)" : "";
            p.playSound(savedLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.2f);
            p.sendMessage("§a✔ Вы вернулись в §6Паркур-Пирамиду §aна свой чекпоинт!" + lvlText
                    + " §7| Сбросить: §f/parkour reset §7| Игры: §f/games");
        } else {
            World parkour = Bukkit.getWorld("world_parkour");
            if (parkour == null && !Bukkit.getWorlds().isEmpty()) parkour = Bukkit.getWorlds().get(0);
            if (parkour != null) {
                p.teleport(parkour.getSpawnLocation());
            }
            p.sendMessage("§e🏔 Вы в §6Паркур-Пирамиде§e! Чекпоинт сохраняется автоматически (ручной: §f/cp set§e). Игры: §f/games");
        }
    }

    private static boolean isParkourWorld(World w) {
        if (w == null) return false;
        String n = w.getName();
        return n.equalsIgnoreCase("world_parkour") || n.equalsIgnoreCase("world");
    }

    public void handleCheckpointCommand(Player p, String[] args) {
        if (extraParkour != null && extraParkour.handleCheckpointCommand(p, args)) {
            return;
        }
        String sub = args.length > 0 ? args[0].toLowerCase(java.util.Locale.ROOT) : "back";
        if (sub.equals("reset") || sub.equals("сброс") || sub.equals("clear")) {
            joinParkour(p, true);
            p.sendMessage("§e↺ Чекпоинт Паркура сброшен — вы на старте!");
            return;
        }
        if (sub.equals("set") || sub.equals("save") || sub.equals("сохранить")) {
            if (playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR) != Mode.PARKOUR
                    || !isParkourWorld(p.getWorld())) {
                p.sendMessage("§cСохранять чекпоинт можно только находясь в Паркур-Пирамиде!");
                return;
            }
            checkpointStore.saveCheckpoint(p, true);
            ParkourCheckpointStore.CheckpointData cp = checkpointStore.getCheckpoint(p.getUniqueId());
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
            p.sendMessage("§a✔ Чекпоинт сохранён! §7(" + (int) cp.x() + ", " + (int) cp.y() + ", " + (int) cp.z()
                    + (cp.level() > 0 ? ", ур. " + cp.level() : "") + ") — вернуться: §f/cp");
            return;
        }
        // По умолчанию (/cp или /cp back) — телепорт на сохранённый чекпоинт
        ParkourCheckpointStore.CheckpointData cp = checkpointStore.getCheckpoint(p.getUniqueId());
        if (cp == null || cp.toLocation() == null) {
            p.sendMessage("§eУ вас пока нет сохранённого чекпоинта. Сохраните текущую точку: §f/cp set §7или наступите на плиту/блок чекпоинта.");
            return;
        }
        joinParkour(p, false);
    }

    // ==================== SkyWars ====================

    public void joinSkyWars(Player p, ArenaBuilder.SkyWarsTheme requestedTheme) {
        World w = getOrCreateArenaWorld();
        if (w == null) {
            p.sendMessage("§cНе удалось создать мир мини-игр.");
            return;
        }
        if (swState == RoundState.ACTIVE || swState == RoundState.ENDING) {
            leaveCurrentMode(p);
            playerMode.put(p.getUniqueId(), Mode.SKYWARS);
            resetPlayerStats(p);
            p.setGameMode(GameMode.SPECTATOR);
            if (swLayout != null) p.teleport(swLayout.spectatorSpawn);
            p.sendMessage("§e🏝 Матч SkyWars уже идёт! Вы наблюдаете за игрой. Выйти: §f/games");
            return;
        }
        leaveCurrentMode(p);
        if (swState == RoundState.IDLE) {
            swTheme = requestedTheme != null ? requestedTheme : ArenaBuilder.SkyWarsTheme.SAKURA;
            swParticipants.clear();
            swAlive.clear();
            swLootVotes.clear();
            swModVotes.clear();
            if (swWorlds.hasDownloadedWorld(swTheme)) {
                swLayout = swWorlds.prepareMap(swTheme);
            } else {
                swLayout = ArenaBuilder.buildSkyWarsMap(w, SW_OX, SW_OZ, swTheme);
            }
            swState = RoundState.COUNTDOWN;
            swCountdown = 15;
            startSkyWarsLoop();
        }
        if (swParticipants.size() >= swLayout.spawnCages.size()) {
            p.sendMessage("§cВсе 8 островов заняты! Вы зашли как наблюдатель.");
            playerMode.put(p.getUniqueId(), Mode.SKYWARS);
            p.setGameMode(GameMode.SPECTATOR);
            p.teleport(swLayout.spectatorSpawn);
            return;
        }
        playerMode.put(p.getUniqueId(), Mode.SKYWARS);
        swParticipants.add(p.getUniqueId());
        swAlive.add(p.getUniqueId());
        resetPlayerStats(p);
        p.setGameMode(GameMode.ADVENTURE);
        p.teleport(swLayout.spawnCages.get(swParticipants.size() - 1));
        giveCageItems(p);
        p.sendMessage("§6§l🏝 SkyWars (" + SkyWarsWorldManager.mapDisplayName(swTheme) + "§6§l) §8| §fВы в клетке! Голосуйте за §eлут (OP/Normal/Basic) §fи §bкит§f!");
        p.sendMessage("§7Старт через §e" + swCountdown + " сек§7 (или напишите §a/sw start§7 чтобы начать прямо сейчас).");
        tickClassicScoreboards();
    }

    public void forceStartSkyWars(Player requester) {
        if (swState != RoundState.COUNTDOWN) {
            requester.sendMessage("§eСейчас нет активного набора в SkyWars. Зайдите через §f/games");
            return;
        }
        swCountdown = Math.min(swCountdown, 3);
        broadcastSw("§a⚡ " + requester.getName() + " ускорил старт SkyWars — поехали через " + swCountdown + " сек!");
    }

    private void giveCageItems(Player p) {
        p.getInventory().clear();
        p.getInventory().setItem(0, menuItem(Material.CHEST, "§6§lГолосование за лут (OP / Normal / Basic)", "§7ПКМ — открыть голосование"));
        p.getInventory().setItem(1, menuItem(Material.BOW, "§b§lВыбор кита", "§7ПКМ — выбрать набор"));
        p.getInventory().setItem(4, menuItem(Material.LIME_DYE, "§a§lНачать сейчас!", "§7ПКМ — ускорить старт до 3 сек"));
        p.getInventory().setItem(8, menuItem(Material.RED_BED, "§cВыйти в меню (/games)", "§7ПКМ — открыть список режимов"));
    }

    private void startSkyWarsLoop() {
        if (swTask != null) swTask.cancel();
        swTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (swState == RoundState.COUNTDOWN) {
                swParticipants.removeIf(id -> Bukkit.getPlayer(id) == null);
                swAlive.retainAll(swParticipants);
                if (swParticipants.isEmpty()) {
                    resetSkyWarsToIdle();
                    return;
                }
                swCountdown--;
                if (swCountdown <= 0) {
                    beginSkyWarsMatch();
                } else if (swCountdown <= 5 || swCountdown == 10) {
                    broadcastSw("§e⏳ Старт SkyWars через §f" + swCountdown + " сек§e!");
                    for (UUID id : swParticipants) {
                        Player pl = Bukkit.getPlayer(id);
                        if (pl != null) {
                            pl.sendTitle("§6§lSkyWars", "§eСтарт через §f" + swCountdown, 0, 22, 5);
                            pl.playSound(pl.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f);
                        }
                    }
                }
            } else if (swState == RoundState.ACTIVE) {
                swElapsedSec++;
                if (swElapsedSec == 120) {
                    fillAllSkyWarsChests();
                    broadcastSw("§6§l✦ ВСЕ СУНДУКИ ОБНОВЛЕНЫ (REFILL)! ✦");
                    for (UUID id : swParticipants) {
                        Player pl = Bukkit.getPlayer(id);
                        if (pl != null) pl.playSound(pl.getLocation(), Sound.BLOCK_CHEST_OPEN, 1.0f, 1.2f);
                    }
                }
                swAlive.removeIf(id -> Bukkit.getPlayer(id) == null);
                MatchOutcome outcome = evaluateEliminationOutcome(swStartedCount, swAlive.size());
                if (outcome != MatchOutcome.CONTINUE) {
                    finishSkyWarsMatch(outcome);
                }
            }
        }, 20L, 20L);
    }

    private void beginSkyWarsMatch() {
        swState = RoundState.ACTIVE;
        swElapsedSec = 0;
        swStartedCount = swAlive.size();
        swActiveTier = SkyWarsLootAndKits.resolveLootVote(swLootVotes);
        swActiveMod = SkyWarsLootAndKits.resolveModifierVote(swModVotes);

        fillAllSkyWarsChests();

        if (swWorlds.isManagedWorld(swLayout.spectatorSpawn.getWorld())) {
            swWorlds.openCages(swLayout);
        } else {
            World w = getOrCreateArenaWorld();
            for (Location cage : swLayout.spawnCages) {
                ArenaBuilder.buildGlassCage(w, cage.getBlockX(), cage.getBlockY() - 1, cage.getBlockZ(), false);
            }
        }

        for (UUID id : swParticipants) {
            Player pl = Bukkit.getPlayer(id);
            if (pl == null) continue;
            resetPlayerStats(pl);
            pl.setGameMode(GameMode.SURVIVAL);
            pl.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 4, true, false));
            SkyWarsLootAndKits.giveKit(pl, swKits.getOrDefault(id, SkyWarsLootAndKits.Kit.WARRIOR));
            if (swActiveMod == SkyWarsLootAndKits.GameModifier.DOUBLE_HEALTH) {
                AttributeInstance attr = pl.getAttribute(Attribute.MAX_HEALTH);
                if (attr != null) attr.setBaseValue(40.0);
                pl.setHealth(40.0);
            } else if (swActiveMod == SkyWarsLootAndKits.GameModifier.LOW_GRAVITY) {
                pl.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 20 * 600, 2, false, false));
                pl.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 20 * 600, 0, false, false));
            }
            pl.sendTitle("§a§lВ БОЙ!", swActiveTier.displayName + " §8| " + swActiveMod.displayName, 5, 45, 10);
            pl.playSound(pl.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.3f);
        }
        broadcastSw("§6§l🏝 SkyWars начался! §7Лут: " + swActiveTier.displayName + " §8| §7Режим: " + swActiveMod.displayName);
    }

    private void fillAllSkyWarsChests() {
        if (swLayout == null) return;
        for (Location loc : swLayout.islandChests) {
            if (loc.getBlock().getState() instanceof Chest c) {
                SkyWarsLootAndKits.fillChest(c.getBlockInventory(), swActiveTier, false, rnd);
            }
        }
        for (Location loc : swLayout.midChests) {
            if (loc.getBlock().getState() instanceof Chest c) {
                SkyWarsLootAndKits.fillChest(c.getBlockInventory(), swActiveTier, true, rnd);
            }
        }
    }

    private void finishSkyWarsMatch(MatchOutcome outcome) {
        if (swState == RoundState.ENDING) return;
        swState = RoundState.ENDING;
        final int token = ++swMatchToken;
        if (outcome == MatchOutcome.WINNER_FOUND) {
            UUID winnerId = swAlive.isEmpty() ? null : swAlive.iterator().next();
            Player winner = winnerId != null ? Bukkit.getPlayer(winnerId) : null;
            String winName = winner != null ? winner.getName() : "Ничья";
            broadcastSw("§6§l🏆 ПОБЕДИТЕЛЬ SKYWARS: §e§l" + winName + "§6§l!");
            if (winner != null) {
                recordWin(winner);
                winner.sendTitle("§6§l🏆 ПОБЕДА!", "§eТы лучший в SkyWars!", 5, 60, 15);
                winner.playSound(winner.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                spawnFirework(winner.getLocation());
                spawnFirework(winner.getLocation().add(2, 1, 2));
            }
        } else if (outcome == MatchOutcome.SOLO_FINISHED) {
            broadcastSw("§e🏝 Тренировка SkyWars завершена (§f" + swElapsedSec + " сек§e)!");
        } else {
            broadcastSw("§e🤝 Ничья в SkyWars!");
        }
        List<UUID> snapshot = new ArrayList<>(swParticipants);
        long delayTicks = outcome == MatchOutcome.SOLO_FINISHED ? 60L : 90L;
        ArenaBuilder.SkyWarsTheme[] allThemes = ArenaBuilder.SkyWarsTheme.values();
        ArenaBuilder.SkyWarsTheme nextTheme = allThemes[(swTheme.ordinal() + 1) % allThemes.length];
        broadcastSw("§b🔄 Следующая карта SkyWars: " + SkyWarsWorldManager.mapDisplayName(nextTheme) + " §7(выход: /games)");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (token != swMatchToken) return;
            resetSkyWarsToIdle();
            for (UUID id : snapshot) {
                Player pl = Bukkit.getPlayer(id);
                if (pl != null && pl.isOnline() && playerMode.get(id) == Mode.SKYWARS) {
                    joinSkyWars(pl, nextTheme);
                }
            }
        }, delayTicks);
    }

    private void resetSkyWarsToIdle() {
        swMatchToken++;
        swState = RoundState.IDLE;
        swCountdown = 0;
        swElapsedSec = 0;
        swStartedCount = 0;
        if (swTask != null) {
            swTask.cancel();
            swTask = null;
        }
        swWorlds.rollbackActiveWorld();
        swParticipants.clear();
        swAlive.clear();
        swLootVotes.clear();
        swModVotes.clear();
    }

    private void broadcastSw(String msg) {
        for (UUID id : swParticipants) {
            Player pl = Bukkit.getPlayer(id);
            if (pl != null) pl.sendMessage(msg);
        }
    }

    // ==================== TNT Run (полноценные раунды, победитель, двойной прыжок) ====================

    public void joinTntRun(Player p) {
        World w = getOrCreateArenaWorld();
        if (w == null) return;
        leaveCurrentMode(p);
        playerMode.put(p.getUniqueId(), Mode.TNTRUN);
        if (!tntParticipants.contains(p.getUniqueId())) {
            tntParticipants.add(p.getUniqueId());
        }

        if (tntState == RoundState.ACTIVE || tntState == RoundState.ENDING) {
            resetPlayerStats(p);
            p.setGameMode(GameMode.SPECTATOR);
            p.teleport(tntSpectatorLocation(w));
            p.sendMessage("§e💣 Раунд TNT Run уже идёт! Вы наблюдаете — в следующем раунде начнёте автоматически. Выйти: §f/games");
            return;
        }

        if (tntState == RoundState.IDLE) {
            tntScheduledBlocks.clear();
            ArenaBuilder.buildTntRunArena(w, TNT_OX, TNT_OZ);
            tntState = RoundState.COUNTDOWN;
            tntCountdown = 10;
            startTntSecondLoop();
        }

        tntAlive.add(p.getUniqueId());
        placeTntParticipantForCountdown(p, w, tntAlive.size() - 1);
        broadcastTnt("§c💣 §f" + p.getName() + " §7зашёл в TNT Run! §8(Игроков: §e" + tntAlive.size() + "§8, старт через §e" + tntCountdown + "с§8)");
    }

    public void forceStartTntRun(Player requester) {
        if (tntState != RoundState.COUNTDOWN) {
            requester.sendMessage("§eСейчас нет отсчёта в TNT Run. Зайдите через §f/games");
            return;
        }
        tntCountdown = Math.min(tntCountdown, 3);
        broadcastTnt("§a⚡ " + requester.getName() + " ускорил старт TNT Run — побежали через " + tntCountdown + " сек!");
    }

    private Location tntSpectatorLocation(World w) {
        return new Location(w, TNT_OX + 0.5, 103.5, TNT_OZ + 0.5, 0f, 55f);
    }

    private void placeTntParticipantForCountdown(Player p, World w, int index) {
        resetPlayerStats(p);
        p.setGameMode(GameMode.ADVENTURE);
        double angle = (Math.PI * 2.0 * (index % 8)) / 8.0;
        double r = (index == 0) ? 0.0 : 4.5;
        p.teleport(new Location(w, TNT_OX + 0.5 + Math.cos(angle) * r, 97.2, TNT_OZ + 0.5 + Math.sin(angle) * r));
        p.getInventory().setItem(4, menuItem(Material.LIME_DYE, "§a§lНачать сейчас!", "§7ПКМ — ускорить старт до 3 сек"));
        p.getInventory().setItem(8, menuItem(Material.RED_BED, "§cВыйти в меню (/games)", "§7ПКМ — выбор режимов"));
    }

    private void startTntSecondLoop() {
        if (tntSecondTask != null) tntSecondTask.cancel();
        tntSecondTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            tntParticipants.removeIf(id -> {
                Player pl = Bukkit.getPlayer(id);
                return pl == null || playerMode.get(id) != Mode.TNTRUN;
            });
            tntAlive.retainAll(tntParticipants);

            if (tntParticipants.isEmpty()) {
                resetTntToIdle();
                return;
            }

            if (tntState == RoundState.COUNTDOWN) {
                tntCountdown--;
                if (tntCountdown <= 0) {
                    beginTntRunRound();
                } else {
                    for (UUID id : tntParticipants) {
                        Player pl = Bukkit.getPlayer(id);
                        if (pl == null) continue;
                        sendActionBar(pl, "§c💣 TNT Run §8| §eСтарт через §f" + tntCountdown + "с §8| §7Игроков: §f" + tntAlive.size());
                        if (tntCountdown <= 5 || tntCountdown == 10) {
                            pl.sendTitle("§c§lTNT Run", "§eСтарт через §f" + tntCountdown, 0, 22, 4);
                            pl.playSound(pl.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f);
                        }
                    }
                }
            } else if (tntState == RoundState.ACTIVE) {
                tntElapsedSec++;
                for (UUID id : tntParticipants) {
                    Player pl = Bukkit.getPlayer(id);
                    if (pl == null) continue;
                    int dj = tntDoubleJumps.getOrDefault(id, 0);
                    String status = tntAlive.contains(id)
                            ? "§c💣 TNT Run §8| §aЖивых: §f" + tntAlive.size() + " §8| §eВремя: §f" + tntElapsedSec + "с §8| §bПрыжки: §f" + dj
                            : "§7👁 Наблюдение TNT Run §8| §aЖивых: §f" + tntAlive.size() + " §8| §eВремя: §f" + tntElapsedSec + "с";
                    sendActionBar(pl, status);
                }
                checkTntRunOutcome();
            }
        }, 20L, 20L);
    }

    private void beginTntRunRound() {
        tntState = RoundState.ACTIVE;
        tntElapsedSec = 0;
        tntStartedCount = tntAlive.size();
        tntScheduledBlocks.clear();
        tntDoubleJumps.clear();
        tntDoubleJumpCdMs.clear();

        for (UUID id : tntAlive) {
            Player pl = Bukkit.getPlayer(id);
            if (pl == null) continue;
            tntDoubleJumps.put(id, 3);
            pl.getInventory().clear();
            pl.getInventory().setItem(0, createDoubleJumpFeather(3));
            pl.getInventory().setItem(8, menuItem(Material.RED_BED, "§cВыйти в меню (/games)", "§7ПКМ — выбор режимов"));
            pl.sendTitle("§c§lБЕГИ!", "§7Пол исчезает под ногами • Перо = Двойной прыжок", 4, 35, 8);
            pl.playSound(pl.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.4f);
        }
        broadcastTnt("§c§l💣 TNT Run начался! §fУчастников: §e" + tntStartedCount + "§f. Беги и используй §bПеро (двойной прыжок)§f!");
        startTntFloorTask();
    }

    private void startTntFloorTask() {
        if (tntFloorTask != null) tntFloorTask.cancel();
        tntFloorTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (tntState != RoundState.ACTIVE) return;
            for (UUID id : new ArrayList<>(tntAlive)) {
                Player pl = Bukkit.getPlayer(id);
                if (pl == null || playerMode.get(id) != Mode.TNTRUN) {
                    tntAlive.remove(id);
                    continue;
                }
                Location loc = pl.getLocation();
                // Мягкий анти-выход на бортик/стену
                double dx = loc.getX() - (TNT_OX + 0.5);
                double dz = loc.getZ() - (TNT_OZ + 0.5);
                double dist = Math.hypot(dx, dz);
                if (dist > ArenaBuilder.TNT_PLAYABLE_RADIUS + 0.05) {
                    double scale = (ArenaBuilder.TNT_PLAYABLE_RADIUS - 0.6) / dist;
                    Location nudged = loc.clone();
                    nudged.setX(TNT_OX + 0.5 + dx * scale);
                    nudged.setZ(TNT_OZ + 0.5 + dz * scale);
                    pl.teleport(nudged);
                    loc = nudged;
                }
                // Ломаем блоки под всеми 4 углами хитбокса игрока (даже если стоит на месте!)
                scheduleTntBlocksUnder(loc);
            }
        }, 2L, 2L);
    }

    private void scheduleTntBlocksUnder(Location loc) {
        World w = loc.getWorld();
        if (w == null) return;
        for (double[] off : collectFootBlockOffsets()) {
            Block under = w.getBlockAt(
                    (int) Math.floor(loc.getX() + off[0]),
                    (int) Math.floor(loc.getY() - 0.15),
                    (int) Math.floor(loc.getZ() + off[1])
            );
            if (!isTntRunBreakableFloor(under.getType())) continue;
            long key = packBlockCoords(under.getX(), under.getY(), under.getZ());
            if (!tntScheduledBlocks.add(key)) continue;

            Block tnt = under.getRelative(0, -1, 0);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (tntState != RoundState.ACTIVE) return;
                if (isTntRunBreakableFloor(under.getType())) {
                    under.setType(Material.AIR, false);
                }
                if (tnt.getType() == Material.TNT) {
                    tnt.setType(Material.AIR, false);
                }
            }, 8L);
        }
    }

    private void eliminateTntPlayer(Player p) {
        if (!tntAlive.remove(p.getUniqueId())) return;
        World w = getOrCreateArenaWorld();
        resetPlayerStats(p);
        p.setGameMode(GameMode.SPECTATOR);
        if (w != null) p.teleport(tntSpectatorLocation(w));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.9f, 0.9f);
        p.sendTitle("§c☠ ВЫБЫЛ!", "§7Осталось игроков: §e" + tntAlive.size(), 5, 40, 10);
        broadcastTnt("§c💥 §f" + p.getName() + " §7упал в TNT Run! §8(Осталось: §e" + tntAlive.size() + "§8)");
        checkTntRunOutcome();
    }

    private void checkTntRunOutcome() {
        if (tntState != RoundState.ACTIVE) return;
        MatchOutcome outcome = evaluateEliminationOutcome(tntStartedCount, tntAlive.size());
        if (outcome == MatchOutcome.CONTINUE) return;

        tntState = RoundState.ENDING;
        final int token = ++tntMatchToken;
        if (tntFloorTask != null) {
            tntFloorTask.cancel();
            tntFloorTask = null;
        }

        long restartDelayTicks;
        if (outcome == MatchOutcome.WINNER_FOUND) {
            UUID winId = tntAlive.iterator().next();
            Player winner = Bukkit.getPlayer(winId);
            String winName = winner != null ? winner.getName() : "Победитель";
            broadcastTnt("§6§l🏆 ПОБЕДИТЕЛЬ TNT RUN: §e§l" + winName + "§6§l! §7(Время: §f" + tntElapsedSec + "с§7 | Новый раунд через 5с)");
            if (winner != null) {
                recordWin(winner);
                winner.sendTitle("§6§l🏆 ПОБЕДА!", "§eТы выиграл TNT Run за " + tntElapsedSec + "с!", 5, 65, 15);
                winner.playSound(winner.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                spawnFirework(winner.getLocation());
                spawnFirework(winner.getLocation().add(2, 1, 2));
            }
            restartDelayTicks = 100L;
        } else if (outcome == MatchOutcome.SOLO_FINISHED) {
            broadcastTnt("§e⏱ Раунд завершён! Ты продержался §f" + tntElapsedSec + " сек§e. Новый раунд через 3 сек...");
            restartDelayTicks = 60L;
        } else {
            broadcastTnt("§e🤝 Ничья в TNT Run! Новый раунд через 4 сек...");
            restartDelayTicks = 80L;
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (token != tntMatchToken) return;
            restartTntRunWithParticipants();
        }, restartDelayTicks);
    }

    private void restartTntRunWithParticipants() {
        tntParticipants.removeIf(id -> {
            Player pl = Bukkit.getPlayer(id);
            return pl == null || playerMode.get(id) != Mode.TNTRUN;
        });
        if (tntParticipants.isEmpty()) {
            resetTntToIdle();
            return;
        }
        World w = getOrCreateArenaWorld();
        if (w == null) {
            resetTntToIdle();
            return;
        }
        tntScheduledBlocks.clear();
        tntAlive.clear();
        ArenaBuilder.buildTntRunArena(w, TNT_OX, TNT_OZ);
        tntState = RoundState.COUNTDOWN;
        tntCountdown = 7;
        for (int i = 0; i < tntParticipants.size(); i++) {
            Player pl = Bukkit.getPlayer(tntParticipants.get(i));
            if (pl == null) continue;
            tntAlive.add(pl.getUniqueId());
            placeTntParticipantForCountdown(pl, w, i);
        }
        broadcastTnt("§c§l💣 Новый раунд TNT Run! §fСтарт через §e" + tntCountdown + " сек§f (игроков: §e" + tntAlive.size() + "§f).");
    }

    private void resetTntToIdle() {
        tntMatchToken++;
        tntState = RoundState.IDLE;
        tntCountdown = 0;
        tntElapsedSec = 0;
        tntStartedCount = 0;
        if (tntSecondTask != null) {
            tntSecondTask.cancel();
            tntSecondTask = null;
        }
        if (tntFloorTask != null) {
            tntFloorTask.cancel();
            tntFloorTask = null;
        }
        tntParticipants.clear();
        tntAlive.clear();
        tntScheduledBlocks.clear();
        tntDoubleJumps.clear();
        tntDoubleJumpCdMs.clear();
    }

    private void broadcastTnt(String msg) {
        for (UUID id : tntParticipants) {
            Player pl = Bukkit.getPlayer(id);
            if (pl != null) pl.sendMessage(msg);
        }
    }

    private ItemStack createDoubleJumpFeather(int uses) {
        ItemStack stack = menuItem(Material.FEATHER, "§b§lДвойной прыжок §7(" + uses + ")",
                "§7ПКМ — подпрыгнуть вверх и вперёд!", "§7Спасает при падении между этажами.");
        stack.setAmount(Math.max(1, uses));
        return stack;
    }

    private void triggerTntDoubleJump(Player p) {
        if (tntState != RoundState.ACTIVE || !tntAlive.contains(p.getUniqueId())) return;
        long now = System.currentTimeMillis();
        long cd = tntDoubleJumpCdMs.getOrDefault(p.getUniqueId(), 0L);
        if (now - cd < 550L) return;
        int left = tntDoubleJumps.getOrDefault(p.getUniqueId(), 0);
        if (left <= 0) return;

        tntDoubleJumpCdMs.put(p.getUniqueId(), now);
        left--;
        tntDoubleJumps.put(p.getUniqueId(), left);

        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() > 0.01) dir.normalize().multiply(0.55);
        p.setVelocity(new Vector(dir.getX(), 0.9, dir.getZ()));
        p.playSound(p.getLocation(), Sound.ENTITY_BAT_TAKEOFF, 0.9f, 1.35f);
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 12, 0.3, 0.1, 0.3, 0.05);

        if (left > 0) {
            p.getInventory().setItem(0, createDoubleJumpFeather(left));
        } else {
            p.getInventory().setItem(0, null);
        }
    }

    // ==================== Sumo Knockback ====================

    public void joinSumo(Player p) {
        World w = getOrCreateArenaWorld();
        if (w == null) return;
        leaveCurrentMode(p);
        if (!sumoBuilt) {
            ArenaBuilder.buildSumoArena(w, SUMO_OX, SUMO_OZ);
            sumoBuilt = true;
        }
        playerMode.put(p.getUniqueId(), Mode.SUMO);
        ffaStreak.put(p.getUniqueId(), 0);
        lastDamager.remove(p.getUniqueId());
        lastDamagedAtMs.remove(p.getUniqueId());
        spawnInSumo(p, w);
        p.sendMessage("§6§l🥊 Sumo Knockback! §fСкидывай всех с платформы! Выйти: §e/games");
    }

    private void spawnInSumo(Player p, World w) {
        resetPlayerStats(p);
        p.setGameMode(GameMode.ADVENTURE);
        double angle = rnd.nextDouble() * Math.PI * 2;
        p.teleport(new Location(w, SUMO_OX + Math.cos(angle) * 5.0, 91.5, SUMO_OZ + Math.sin(angle) * 5.0));
        ItemStack stick = SkyWarsLootAndKits.enchant(new ItemStack(Material.STICK), Enchantment.KNOCKBACK, 3);
        ItemMeta meta = stick.getItemMeta();
        if (meta != null) { meta.setDisplayName("§6§lПалка Сумо (Отдача III)"); stick.setItemMeta(meta); }
        p.getInventory().setItem(0, stick);
        p.getInventory().setItem(1, new ItemStack(Material.WIND_CHARGE, 16));
        p.getInventory().setItem(8, menuItem(Material.RED_BED, "§cВыйти в меню (/games)", "§7ПКМ — выбор режимов"));
    }

    // ==================== Mace + Wind Charge FFA ====================

    public void joinMaceFfa(Player p) {
        World w = getOrCreateArenaWorld();
        if (w == null) return;
        leaveCurrentMode(p);
        if (!maceBuilt) {
            ArenaBuilder.buildMaceArena(w, MACE_OX, MACE_OZ);
            maceBuilt = true;
        }
        playerMode.put(p.getUniqueId(), Mode.MACE_FFA);
        ffaStreak.put(p.getUniqueId(), 0);
        lastDamager.remove(p.getUniqueId());
        lastDamagedAtMs.remove(p.getUniqueId());
        spawnInMaceFfa(p, w);
        p.sendMessage("§b§l🔨 Mace + Wind Charge FFA! §fПрыгай с батутов и башен и бей булавой! Выйти: §e/games");
    }

    private void spawnInMaceFfa(Player p, World w) {
        resetPlayerStats(p);
        p.setGameMode(GameMode.ADVENTURE);
        double angle = rnd.nextDouble() * Math.PI * 2;
        p.teleport(new Location(w, MACE_OX + Math.cos(angle) * 8.0, 91.5, MACE_OZ + Math.sin(angle) * 8.0));

        ItemStack mace = SkyWarsLootAndKits.enchant(new ItemStack(Material.MACE), Enchantment.DENSITY, 2);
        mace = SkyWarsLootAndKits.enchant(mace, Enchantment.WIND_BURST, 1);
        p.getInventory().setItem(0, mace);
        p.getInventory().setItem(1, new ItemStack(Material.WIND_CHARGE, 64));
        p.getInventory().setItem(2, new ItemStack(Material.GOLDEN_APPLE, 8));
        p.getInventory().setItem(8, menuItem(Material.RED_BED, "§cВыйти в меню (/games)", "§7ПКМ — выбор режимов"));
        p.getInventory().setHelmet(new ItemStack(Material.DIAMOND_HELMET));
        p.getInventory().setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
        p.getInventory().setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS));
        p.getInventory().setBoots(SkyWarsLootAndKits.enchant(new ItemStack(Material.DIAMOND_BOOTS), Enchantment.FEATHER_FALLING, 4));
    }

    // ==================== Spleef (полноценные раунды, победитель, снежки ломают снег) ====================

    public void joinSpleef(Player p) {
        World w = getOrCreateArenaWorld();
        if (w == null) return;
        leaveCurrentMode(p);
        playerMode.put(p.getUniqueId(), Mode.SPLEEF);
        if (!spleefParticipants.contains(p.getUniqueId())) {
            spleefParticipants.add(p.getUniqueId());
        }

        if (spleefState == RoundState.ACTIVE || spleefState == RoundState.ENDING) {
            resetPlayerStats(p);
            p.setGameMode(GameMode.SPECTATOR);
            p.teleport(spleefSpectatorLocation(w));
            p.sendMessage("§b❄ Раунд Spleef уже идёт! Вы наблюдаете — в следующем раунде сыграете автоматически. Выйти: §f/games");
            return;
        }

        if (spleefState == RoundState.IDLE) {
            ArenaBuilder.buildSpleefArena(w, SPLEEF_OX, SPLEEF_OZ);
            spleefState = RoundState.COUNTDOWN;
            spleefCountdown = 10;
            startSpleefSecondLoop();
        }

        spleefAlive.add(p.getUniqueId());
        placeSpleefParticipantForCountdown(p, w, spleefAlive.size() - 1);
        broadcastSpleef("§b❄ §f" + p.getName() + " §7зашёл в Spleef! §8(Игроков: §e" + spleefAlive.size() + "§8, старт через §e" + spleefCountdown + "с§8)");
    }

    public void forceStartSpleef(Player requester) {
        if (spleefState != RoundState.COUNTDOWN) {
            requester.sendMessage("§eСейчас нет отсчёта в Spleef. Зайдите через §f/games");
            return;
        }
        spleefCountdown = Math.min(spleefCountdown, 3);
        broadcastSpleef("§a⚡ " + requester.getName() + " ускорил старт Spleef — начинаем через " + spleefCountdown + " сек!");
    }

    private Location spleefSpectatorLocation(World w) {
        return new Location(w, SPLEEF_OX + 0.5, 101.5, SPLEEF_OZ + 0.5, 0f, 55f);
    }

    private void placeSpleefParticipantForCountdown(Player p, World w, int index) {
        resetPlayerStats(p);
        p.setGameMode(GameMode.SURVIVAL);
        double angle = (Math.PI * 2.0 * (index % 8)) / 8.0;
        double r = (index == 0) ? 0.0 : 4.5;
        p.teleport(new Location(w, SPLEEF_OX + 0.5 + Math.cos(angle) * r, 95.2, SPLEEF_OZ + 0.5 + Math.sin(angle) * r));
        p.getInventory().setItem(4, menuItem(Material.LIME_DYE, "§a§lНачать сейчас!", "§7ПКМ — ускорить старт до 3 сек"));
        p.getInventory().setItem(8, menuItem(Material.RED_BED, "§cВыйти в меню (/games)", "§7ПКМ — выбор режимов"));
    }

    private void startSpleefSecondLoop() {
        if (spleefSecondTask != null) spleefSecondTask.cancel();
        spleefSecondTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            spleefParticipants.removeIf(id -> {
                Player pl = Bukkit.getPlayer(id);
                return pl == null || playerMode.get(id) != Mode.SPLEEF;
            });
            spleefAlive.retainAll(spleefParticipants);

            if (spleefParticipants.isEmpty()) {
                resetSpleefToIdle();
                return;
            }

            if (spleefState == RoundState.COUNTDOWN) {
                spleefCountdown--;
                if (spleefCountdown <= 0) {
                    beginSpleefRound();
                } else {
                    for (UUID id : spleefParticipants) {
                        Player pl = Bukkit.getPlayer(id);
                        if (pl == null) continue;
                        sendActionBar(pl, "§f❄ Spleef §8| §eСтарт через §f" + spleefCountdown + "с §8| §7Игроков: §f" + spleefAlive.size());
                        if (spleefCountdown <= 5 || spleefCountdown == 10) {
                            pl.sendTitle("§b§lSpleef", "§eСтарт через §f" + spleefCountdown, 0, 22, 4);
                            pl.playSound(pl.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f);
                        }
                    }
                }
            } else if (spleefState == RoundState.ACTIVE) {
                spleefElapsedSec++;
                for (UUID id : spleefParticipants) {
                    Player pl = Bukkit.getPlayer(id);
                    if (pl == null) continue;
                    String status = spleefAlive.contains(id)
                            ? "§f❄ Spleef §8| §aЖивых: §f" + spleefAlive.size() + " §8| §eВремя: §f" + spleefElapsedSec + "с"
                            : "§7👁 Наблюдение Spleef §8| §aЖивых: §f" + spleefAlive.size() + " §8| §eВремя: §f" + spleefElapsedSec + "с";
                    sendActionBar(pl, status);
                }
                checkSpleefOutcome();
            }
        }, 20L, 20L);
    }

    private void beginSpleefRound() {
        spleefState = RoundState.ACTIVE;
        spleefElapsedSec = 0;
        spleefStartedCount = spleefAlive.size();
        for (UUID id : spleefAlive) {
            Player pl = Bukkit.getPlayer(id);
            if (pl == null) continue;
            pl.getInventory().clear();
            pl.getInventory().setItem(0, SkyWarsLootAndKits.enchant(new ItemStack(Material.DIAMOND_SHOVEL), Enchantment.EFFICIENCY, 5));
            pl.getInventory().setItem(1, new ItemStack(Material.SNOWBALL, 16));
            pl.getInventory().setItem(2, new ItemStack(Material.WIND_CHARGE, 6));
            pl.getInventory().setItem(8, menuItem(Material.RED_BED, "§cВыйти в меню (/games)", "§7ПКМ — выбор режимов"));
            pl.sendTitle("§b§lКОПАЙ!", "§7Сломай снег под соперниками!", 4, 35, 8);
            pl.playSound(pl.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.4f);
        }
        broadcastSpleef("§f§l❄ Spleef начался! §7Участников: §e" + spleefStartedCount + "§7. Снежки тоже ломают снег!");
    }

    private void eliminateSpleefPlayer(Player p) {
        if (!spleefAlive.remove(p.getUniqueId())) return;
        World w = getOrCreateArenaWorld();
        resetPlayerStats(p);
        p.setGameMode(GameMode.SPECTATOR);
        if (w != null) p.teleport(spleefSpectatorLocation(w));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.9f, 0.9f);
        p.sendTitle("§c☠ ВЫБЫЛ!", "§7Осталось игроков: §e" + spleefAlive.size(), 5, 40, 10);
        broadcastSpleef("§b❄ §f" + p.getName() + " §7провалился в Spleef! §8(Осталось: §e" + spleefAlive.size() + "§8)");
        checkSpleefOutcome();
    }

    private void checkSpleefOutcome() {
        if (spleefState != RoundState.ACTIVE) return;
        MatchOutcome outcome = evaluateEliminationOutcome(spleefStartedCount, spleefAlive.size());
        if (outcome == MatchOutcome.CONTINUE) return;

        spleefState = RoundState.ENDING;
        final int token = ++spleefMatchToken;
        long restartDelayTicks;
        if (outcome == MatchOutcome.WINNER_FOUND) {
            UUID winId = spleefAlive.iterator().next();
            Player winner = Bukkit.getPlayer(winId);
            String winName = winner != null ? winner.getName() : "Победитель";
            broadcastSpleef("§6§l🏆 ПОБЕДИТЕЛЬ SPLEEF: §e§l" + winName + "§6§l! §7(Время: §f" + spleefElapsedSec + "с§7 | Новый раунд через 5с)");
            if (winner != null) {
                recordWin(winner);
                winner.sendTitle("§6§l🏆 ПОБЕДА!", "§eТы выиграл Spleef!", 5, 65, 15);
                winner.playSound(winner.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                spawnFirework(winner.getLocation());
                spawnFirework(winner.getLocation().add(2, 1, 2));
            }
            restartDelayTicks = 100L;
        } else if (outcome == MatchOutcome.SOLO_FINISHED) {
            broadcastSpleef("§e⏱ Раунд Spleef завершён (§f" + spleefElapsedSec + " сек§e). Новый раунд через 3 сек...");
            restartDelayTicks = 60L;
        } else {
            broadcastSpleef("§e🤝 Ничья в Spleef! Новый раунд через 4 сек...");
            restartDelayTicks = 80L;
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (token != spleefMatchToken) return;
            restartSpleefWithParticipants();
        }, restartDelayTicks);
    }

    private void restartSpleefWithParticipants() {
        spleefParticipants.removeIf(id -> {
            Player pl = Bukkit.getPlayer(id);
            return pl == null || playerMode.get(id) != Mode.SPLEEF;
        });
        if (spleefParticipants.isEmpty()) {
            resetSpleefToIdle();
            return;
        }
        World w = getOrCreateArenaWorld();
        if (w == null) {
            resetSpleefToIdle();
            return;
        }
        spleefAlive.clear();
        ArenaBuilder.buildSpleefArena(w, SPLEEF_OX, SPLEEF_OZ);
        spleefState = RoundState.COUNTDOWN;
        spleefCountdown = 7;
        for (int i = 0; i < spleefParticipants.size(); i++) {
            Player pl = Bukkit.getPlayer(spleefParticipants.get(i));
            if (pl == null) continue;
            spleefAlive.add(pl.getUniqueId());
            placeSpleefParticipantForCountdown(pl, w, i);
        }
        broadcastSpleef("§f§l❄ Новый раунд Spleef! §7Старт через §e" + spleefCountdown + " сек§7 (игроков: §e" + spleefAlive.size() + "§7).");
    }

    private void resetSpleefToIdle() {
        spleefMatchToken++;
        spleefState = RoundState.IDLE;
        spleefCountdown = 0;
        spleefElapsedSec = 0;
        spleefStartedCount = 0;
        if (spleefSecondTask != null) {
            spleefSecondTask.cancel();
            spleefSecondTask = null;
        }
        spleefParticipants.clear();
        spleefAlive.clear();
    }

    private void broadcastSpleef(String msg) {
        for (UUID id : spleefParticipants) {
            Player pl = Bukkit.getPlayer(id);
            if (pl != null) pl.sendMessage(msg);
        }
    }

    // ==================== Shared Lifecycle Helpers ====================

    public void leaveCurrentMode(Player p) {
        UUID id = p.getUniqueId();
        // Если игрок уходит из Паркур-Пирамиды в SkyWars/другой режим или выходит с сервера — сохраняем чекпоинт и инвентарь!
        if (playerMode.getOrDefault(id, Mode.PARKOUR) == Mode.PARKOUR && isParkourWorld(p.getWorld())) {
            checkpointStore.saveCheckpoint(p, true);
        }
        if (bedWars != null && bedWars.isParticipant(id)) {
            bedWars.removePlayer(p);
        }
        if (cookieMilk != null && cookieMilk.isParticipant(id)) {
            cookieMilk.leave(p);
        }
        if (uniqueGames != null) {
            uniqueGames.leaveAll(p);
        }
        if (dropper != null) {
            dropper.leavePlayer(p);
        }
        if (extraParkour != null) {
            extraParkour.leavePlayer(p);
        }
        boolean wasInTnt = tntAlive.remove(id);
        tntParticipants.remove(id);
        boolean wasInSpleef = spleefAlive.remove(id);
        spleefParticipants.remove(id);
        boolean wasInSw = swParticipants.remove(id);
        boolean wasSwAlive = swAlive.remove(id);
        lastDamager.remove(id);
        lastDamagedAtMs.remove(id);
        ffaStreak.remove(id);

        if (wasInSw) {
            if (swParticipants.isEmpty()) {
                resetSkyWarsToIdle();
            } else if (wasSwAlive && swState == RoundState.ACTIVE) {
                MatchOutcome out = evaluateEliminationOutcome(swStartedCount, swAlive.size());
                if (out != MatchOutcome.CONTINUE) finishSkyWarsMatch(out);
            }
        }
        if (wasInTnt && tntState == RoundState.ACTIVE) {
            checkTntRunOutcome();
        }
        if (wasInSpleef && spleefState == RoundState.ACTIVE) {
            checkSpleefOutcome();
        }
    }

    private void resetPlayerStats(Player p) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        for (PotionEffect pe : p.getActivePotionEffects()) {
            p.removePotionEffect(pe.getType());
        }
        AttributeInstance attr = p.getAttribute(Attribute.MAX_HEALTH);
        if (attr != null) attr.setBaseValue(20.0);
        p.setHealth(20.0);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFallDistance(0f);
        p.setFireTicks(0);
    }

    public void recordWin(Player winner) {
        if (winner != null) {
            sessionWins.merge(winner.getUniqueId(), 1, Integer::sum);
        }
    }

    private void sendActionBar(Player p, String msg) {
        p.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(msg));
    }

    private Player resolveRecentAttacker(UUID victimId) {
        UUID attackerId = lastDamager.get(victimId);
        Long hitTime = lastDamagedAtMs.get(victimId);
        if (attackerId == null || hitTime == null) return null;
        if (!shouldCreditLastAttacker(System.currentTimeMillis(), hitTime, LAST_ATTACKER_WINDOW_MS)) return null;
        Player attacker = Bukkit.getPlayer(attackerId);
        return (attacker != null && !attacker.getUniqueId().equals(victimId)) ? attacker : null;
    }

    private void broadcastMode(Mode mode, String msg) {
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (playerMode.getOrDefault(pl.getUniqueId(), Mode.PARKOUR) == mode) {
                pl.sendMessage(msg);
            }
        }
    }

    // ==================== Event Handlers ====================

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (holder instanceof GamesMenuHolder) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            int slot = e.getSlot();
            p.closeInventory();
            switch (slot) {
                case 10 -> openSwMapMenu(p);
                case 11 -> openBwMapMenu(p);
                case 12 -> { if (uniqueGames != null) uniqueGames.joinHideSeek(p); }
                case 13 -> { if (uniqueGames != null) uniqueGames.joinGiftHeist(p); }
                case 14 -> { if (extraParkour != null) extraParkour.openParkourMenu(p); else joinParkour(p); }
                case 15 -> { if (cookieMilk != null) cookieMilk.join(p); }
                case 16 -> { if (uniqueGames != null) uniqueGames.joinGlassBridge(p); }
                case 20 -> joinTntRun(p);
                case 21 -> joinSpleef(p);
                case 22 -> { if (uniqueGames != null) uniqueGames.joinGravity(p); }
                case 23 -> joinSumo(p);
                case 24 -> joinMaceFfa(p);
                case 25 -> { if (dropper != null) dropper.joinDropper(p); }
                case 40 -> p.performCommand("back");
                case 41 -> {
                    if (!p.isOp()) return;
                    for (String k : new String[]{"cookie", "gravity", "gifts", "bridge", "hideseek", "skywars", "bedwars"}) {
                        lobbyConfig.setMinPlayers(k, 1);
                    }
                    p.sendMessage("§a✔ [OP] Минимум игроков выставлен на §e1 §aдля всех игр!");
                    p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                }
            }
        } else if (holder instanceof SwMapHolder) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            int slot = e.getSlot();
            p.closeInventory();
            switch (slot) {
                case 10 -> joinSkyWars(p, ArenaBuilder.SkyWarsTheme.SAKURA);
                case 11 -> joinSkyWars(p, ArenaBuilder.SkyWarsTheme.VOLCANO);
                case 12 -> joinSkyWars(p, ArenaBuilder.SkyWarsTheme.FROST_PALACE);
                case 13 -> joinSkyWars(p, ArenaBuilder.SkyWarsTheme.SKY_GARDENS);
                case 14 -> joinSkyWars(p, ArenaBuilder.SkyWarsTheme.MARIO);
                case 16 -> {
                    ArenaBuilder.SkyWarsTheme[] all = ArenaBuilder.SkyWarsTheme.values();
                    joinSkyWars(p, all[rnd.nextInt(all.length)]);
                }
                case 22 -> openGamesMenu(p);
            }
        } else if (holder instanceof BwMapHolder) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            int slot = e.getSlot();
            p.closeInventory();
            switch (slot) {
                case 11 -> { if (bedWars != null) bedWars.joinBedWars(p, BedWarsArenaBuilder.BedWarsTheme.WINTER_VILLAGE); }
                case 13 -> { if (bedWars != null) bedWars.joinBedWars(p, BedWarsArenaBuilder.BedWarsTheme.SKY_CASTLES); }
                case 15 -> { if (bedWars != null) bedWars.joinBedWars(p, BedWarsArenaBuilder.BedWarsTheme.MAGMA_BASTIONS); }
                case 22 -> openGamesMenu(p);
            }
        } else if (holder instanceof SwVoteHolder) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            switch (e.getSlot()) {
                case 10 -> { swLootVotes.put(p.getUniqueId(), SkyWarsLootAndKits.LootTier.BASIC); p.sendMessage("§a✔ Вы проголосовали за лут: " + SkyWarsLootAndKits.LootTier.BASIC.displayName); }
                case 11 -> { swLootVotes.put(p.getUniqueId(), SkyWarsLootAndKits.LootTier.NORMAL); p.sendMessage("§a✔ Вы проголосовали за лут: " + SkyWarsLootAndKits.LootTier.NORMAL.displayName); }
                case 12 -> { swLootVotes.put(p.getUniqueId(), SkyWarsLootAndKits.LootTier.OVERPOWERED); p.sendMessage("§a✔ Вы проголосовали за лут: " + SkyWarsLootAndKits.LootTier.OVERPOWERED.displayName); }
                case 14 -> { swModVotes.put(p.getUniqueId(), SkyWarsLootAndKits.GameModifier.STANDARD); p.sendMessage("§a✔ Вы проголосовали за режим: " + SkyWarsLootAndKits.GameModifier.STANDARD.displayName); }
                case 15 -> { swModVotes.put(p.getUniqueId(), SkyWarsLootAndKits.GameModifier.DOUBLE_HEALTH); p.sendMessage("§a✔ Вы проголосовали за режим: " + SkyWarsLootAndKits.GameModifier.DOUBLE_HEALTH.displayName); }
                case 16 -> { swModVotes.put(p.getUniqueId(), SkyWarsLootAndKits.GameModifier.LOW_GRAVITY); p.sendMessage("§a✔ Вы проголосовали за режим: " + SkyWarsLootAndKits.GameModifier.LOW_GRAVITY.displayName); }
            }
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            p.closeInventory();
        } else if (holder instanceof SwKitHolder) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            int[] slots = {10, 11, 12, 13, 14, 15, 16, 22};
            SkyWarsLootAndKits.Kit[] kits = SkyWarsLootAndKits.Kit.values();
            for (int i = 0; i < slots.length && i < kits.length; i++) {
                if (e.getSlot() == slots[i]) {
                    swKits.put(p.getUniqueId(), kits[i]);
                    p.sendMessage("§b✔ Выбран кит: " + kits[i].displayName);
                    p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                    p.closeInventory();
                    break;
                }
            }
        }
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getView().getTopInventory().getHolder();
        if (h instanceof GamesMenuHolder || h instanceof SwMapHolder || h instanceof BwMapHolder
                || h instanceof SwVoteHolder || h instanceof SwKitHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = e.getItem();
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return;
        String name = item.getItemMeta().getDisplayName();
        Player p = e.getPlayer();
        Mode m = playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR);
        if (name.contains("Выйти в меню")) {
            e.setCancelled(true);
            openGamesMenu(p);
        } else if (name.contains("Голосование за лут")) {
            e.setCancelled(true);
            openSwVoteMenu(p);
        } else if (name.contains("Выбор кита")) {
            e.setCancelled(true);
            openSwKitMenu(p);
        } else if (name.contains("Начать сейчас")) {
            e.setCancelled(true);
            if (m == Mode.SKYWARS) forceStartSkyWars(p);
            else if (m == Mode.TNTRUN) forceStartTntRun(p);
            else if (m == Mode.SPLEEF) forceStartSpleef(p);
        } else if (name.contains("Двойной прыжок") && m == Mode.TNTRUN) {
            e.setCancelled(true);
            triggerTntDoubleJump(p);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        Mode m = playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR);
        Location to = e.getTo();
        if (to == null) return;
        if (m == Mode.PARKOUR) {
            if (isParkourWorld(p.getWorld())) {
                long now = System.currentTimeMillis();
                long last = lastAutoCheckpointMs.getOrDefault(p.getUniqueId(), 0L);
                if (now - last >= 2000L) {
                    Material atFeet = to.getBlock().getType();
                    Material below = to.clone().subtract(0, 0.25, 0).getBlock().getType();
                    int currentLvl = ParkourCheckpointStore.detectParkourLevel(p);
                    int prevLvl = lastSeenParkourLevel.getOrDefault(p.getUniqueId(), 0);
                    boolean leveledUp = currentLvl > prevLvl;
                    boolean hitTrigger = ParkourCheckpointStore.isCheckpointTriggerBlock(atFeet.name())
                            || ParkourCheckpointStore.isCheckpointTriggerBlock(below.name());
                    if (leveledUp || hitTrigger) {
                        lastAutoCheckpointMs.put(p.getUniqueId(), now);
                        if (leveledUp) lastSeenParkourLevel.put(p.getUniqueId(), currentLvl);
                        checkpointStore.saveCheckpoint(p, true);
                        p.sendActionBar("§a✔ Чекпоинт Паркура сохранён!"
                                + (currentLvl > 0 ? " §eУровень " + currentLvl : "") + " §7(/cp — вернуться)");
                    }
                }
            }
            return;
        }

        // 1. TNT Run
        if (m == Mode.TNTRUN) {
            if (tntState == RoundState.ACTIVE && tntAlive.contains(p.getUniqueId())) {
                scheduleTntBlocksUnder(to);
                if (to.getY() < 68) {
                    eliminateTntPlayer(p);
                }
            }
            return;
        }

        // 2. Падение в бездну в SkyWars / Sumo / Mace / Spleef
        if (m == Mode.SKYWARS && swState == RoundState.ACTIVE && swAlive.contains(p.getUniqueId())
                && swLayout != null && to.getY() < swLayout.voidY) {
            Player attacker = resolveRecentAttacker(p.getUniqueId());
            eliminateSkyWarsPlayer(p, attacker != null ? "скинут в бездну игроком §e" + attacker.getName() : "упал в бездну");
        } else if (m == Mode.SUMO && to.getY() < 80) {
            Player attacker = resolveRecentAttacker(p.getUniqueId());
            ffaStreak.put(p.getUniqueId(), 0);
            if (attacker != null && playerMode.get(attacker.getUniqueId()) == Mode.SUMO) {
                int streak = ffaStreak.merge(attacker.getUniqueId(), 1, Integer::sum);
                broadcastMode(Mode.SUMO, "§6🥊 §f" + p.getName() + " §7скинут игроком §e" + attacker.getName() + "§7! §8(Серия: §6" + streak + "§8)");
                attacker.playSound(attacker.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.3f);
                attacker.getInventory().addItem(new ItemStack(Material.WIND_CHARGE, 4));
                sendActionBar(attacker, "§6🥊 Скинул §f" + p.getName() + " §8| §eСерия: §f" + streak);
            } else {
                p.sendMessage("§c🥊 Вы упали с арены Sumo! Респавн...");
            }
            lastDamager.remove(p.getUniqueId());
            lastDamagedAtMs.remove(p.getUniqueId());
            World w = getOrCreateArenaWorld();
            if (w != null) spawnInSumo(p, w);
        } else if (m == Mode.MACE_FFA) {
            Block under = to.clone().subtract(0, 0.3, 0).getBlock();
            if (under.getType() == Material.SLIME_BLOCK) {
                p.setVelocity(new Vector(p.getVelocity().getX(), 1.65, p.getVelocity().getZ()));
                p.playSound(p.getLocation(), Sound.ENTITY_SLIME_JUMP, 0.9f, 1.2f);
            }
            if (to.getY() < 75) {
                Player attacker = resolveRecentAttacker(p.getUniqueId());
                ffaStreak.put(p.getUniqueId(), 0);
                if (attacker != null && playerMode.get(attacker.getUniqueId()) == Mode.MACE_FFA) {
                    int streak = ffaStreak.merge(attacker.getUniqueId(), 1, Integer::sum);
                    broadcastMode(Mode.MACE_FFA, "§b🔨 §f" + p.getName() + " §7вылетел в бездну от §e" + attacker.getName() + "§7! §8(Серия: §b" + streak + "§8)");
                    attacker.setHealth(Math.min(20.0, attacker.getHealth() + 8.0));
                    attacker.getInventory().addItem(new ItemStack(Material.WIND_CHARGE, 8));
                    attacker.playSound(attacker.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.3f);
                }
                lastDamager.remove(p.getUniqueId());
                lastDamagedAtMs.remove(p.getUniqueId());
                World w = getOrCreateArenaWorld();
                if (w != null) spawnInMaceFfa(p, w);
            }
        } else if (m == Mode.SPLEEF && spleefState == RoundState.ACTIVE && spleefAlive.contains(p.getUniqueId()) && to.getY() < 76) {
            eliminateSpleefPlayer(p);
        }
    }

    @EventHandler
    public void onDamageByEntity(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (e.getDamager() instanceof Player p) {
            attacker = p;
        } else if (e.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
        }
        if (attacker != null && !attacker.getUniqueId().equals(victim.getUniqueId())) {
            lastDamager.put(victim.getUniqueId(), attacker.getUniqueId());
            lastDamagedAtMs.put(victim.getUniqueId(), System.currentTimeMillis());
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Mode m = playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR);
        if (m == Mode.SUMO) {
            e.setDamage(0.0);
        } else if (m == Mode.TNTRUN || m == Mode.SPLEEF) {
            e.setCancelled(true);
        } else if (m == Mode.SKYWARS && swState != RoundState.ACTIVE) {
            e.setCancelled(true);
        } else if (m == Mode.MACE_FFA && e.getCause() == EntityDamageEvent.DamageCause.FALL) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof Snowball ball)) return;
        if (!(ball.getShooter() instanceof Player shooter)) return;
        if (playerMode.getOrDefault(shooter.getUniqueId(), Mode.PARKOUR) != Mode.SPLEEF) return;
        if (spleefState != RoundState.ACTIVE) return;
        Block hit = e.getHitBlock();
        if (hit != null && hit.getType() == Material.SNOW_BLOCK) {
            hit.setType(Material.AIR, false);
            hit.getWorld().spawnParticle(Particle.SNOWFLAKE, hit.getLocation().add(0.5, 0.5, 0.5), 6, 0.25, 0.25, 0.25, 0.02);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        Mode m = playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR);
        if (m == Mode.SKYWARS) {
            e.setCancelled(true);
            Player killer = p.getKiller() != null ? p.getKiller() : resolveRecentAttacker(p.getUniqueId());
            eliminateSkyWarsPlayer(p, killer != null ? "повержен игроком §e" + killer.getName() : "погиб");
        } else if (m == Mode.MACE_FFA) {
            e.setCancelled(true);
            Player killer = p.getKiller() != null ? p.getKiller() : resolveRecentAttacker(p.getUniqueId());
            ffaStreak.put(p.getUniqueId(), 0);
            if (killer != null) {
                int streak = ffaStreak.merge(killer.getUniqueId(), 1, Integer::sum);
                broadcastMode(Mode.MACE_FFA, "§b🔨 §e" + killer.getName() + " §7уничтожил §f" + p.getName() + "§7! §8(Серия: §b" + streak + "§8)");
                killer.setHealth(Math.min(20.0, killer.getHealth() + 8.0));
                killer.getInventory().addItem(new ItemStack(Material.WIND_CHARGE, 8));
                killer.playSound(killer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.3f);
            }
            World w = getOrCreateArenaWorld();
            if (w != null) spawnInMaceFfa(p, w);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Mode m = playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR);
        if (m == Mode.SPLEEF) {
            if (spleefState == RoundState.ACTIVE && e.getBlock().getType() == Material.SNOW_BLOCK) {
                e.setDropItems(false);
                p.getInventory().addItem(new ItemStack(Material.SNOWBALL, 1));
            } else {
                e.setCancelled(true);
            }
        } else if (m == Mode.SKYWARS) {
            if (swState != RoundState.ACTIVE) {
                e.setCancelled(true);
            } else {
                swWorlds.recordOriginalBlock(e.getBlock());
            }
        } else if (m == Mode.TNTRUN || m == Mode.SUMO || m == Mode.MACE_FFA) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        Mode m = playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR);
        if (m == Mode.SKYWARS) {
            if (swState != RoundState.ACTIVE) {
                e.setCancelled(true);
            } else {
                swWorlds.recordOriginalBlockData(e.getBlockPlaced(), e.getBlockReplacedState().getBlockData());
            }
        } else if (m == Mode.SPLEEF || m == Mode.TNTRUN || m == Mode.SUMO || m == Mode.MACE_FFA) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onSkyWarsExplode(EntityExplodeEvent e) {
        if (swWorlds.isManagedWorld(e.getLocation().getWorld())) {
            for (Block b : e.blockList()) {
                swWorlds.recordOriginalBlock(b);
            }
        }
    }

    @EventHandler
    public void onSkyWarsBucketEmpty(PlayerBucketEmptyEvent e) {
        Player p = e.getPlayer();
        if (playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR) != Mode.SKYWARS) return;
        if (swState != RoundState.ACTIVE) {
            e.setCancelled(true);
            return;
        }
        Block target = e.getBlockClicked().getRelative(e.getBlockFace());
        if (swWorlds.isManagedWorld(target.getWorld())) {
            swWorlds.recordOriginalBlock(target);
        }
    }

    @EventHandler
    public void onSkyWarsLiquidFlow(BlockFromToEvent e) {
        Block to = e.getToBlock();
        if (swWorlds.isManagedWorld(to.getWorld())) {
            swWorlds.recordOriginalBlock(to);
        }
    }

    @EventHandler
    public void onSkyWarsBlockBurn(BlockBurnEvent e) {
        if (swWorlds.isManagedWorld(e.getBlock().getWorld())) {
            swWorlds.recordOriginalBlock(e.getBlock());
        }
    }

    @EventHandler
    public void onSkyWarsBlockIgnite(BlockIgniteEvent e) {
        if (swWorlds.isManagedWorld(e.getBlock().getWorld())) {
            swWorlds.recordOriginalBlock(e.getBlock());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        playerMode.put(p.getUniqueId(), Mode.PARKOUR);
        String worldName = p.getWorld() != null ? p.getWorld().getName() : "";
        boolean isSpec = p.getGameMode() == GameMode.SPECTATOR;
        if (needsSafeJoinRecovery(worldName, isSpec)) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR) == Mode.PARKOUR) {
                    joinParkour(p, false);
                }
            }, 2L);
        }
    }

    @EventHandler
    public void onCreatureSpawn(CreatureSpawnEvent e) {
        if (shouldBlockMobSpawn(e.getSpawnReason())) {
            e.setCancelled(true);
        }
    }

    /**
     * Блокирует бесконечный Saturation 10 от датапака Parkour Pyramid внутри мини-игр
     * (иначе Saturation 10 хилит +10 HP каждый тик и делает игроков бессмертными в SkyWars/Mace!).
     */
    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = true)
    public void onParkourEffectLeak(EntityPotionEffectEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getModifiedType() != PotionEffectType.SATURATION) return;
        Mode m = playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR);
        if (shouldBlockParkourEffectInMode(m)) {
            e.setCancelled(true);
        }
    }

    /**
     * Не даёт датапаку Parkour Pyramid сбрасывать SURVIVAL обратно в ADVENTURE во время активного SkyWars/Spleef!
     */
    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDatapackGamemodeOverride(PlayerGameModeChangeEvent e) {
        Player p = e.getPlayer();
        if (e.getNewGameMode() != GameMode.ADVENTURE) return;
        Mode m = playerMode.getOrDefault(p.getUniqueId(), Mode.PARKOUR);
        if (m != Mode.PARKOUR && p.getGameMode() == GameMode.SPECTATOR) {
            e.setCancelled(true);
            return;
        }
        if (m == Mode.SKYWARS && swState == RoundState.ACTIVE && swAlive.contains(p.getUniqueId())) {
            e.setCancelled(true);
        } else if (m == Mode.BEDWARS && bedWars != null && bedWars.isMatchActiveOrCountdown() && bedWars.isParticipant(p.getUniqueId())) {
            e.setCancelled(true);
        } else if (m == Mode.SPLEEF && spleefState == RoundState.ACTIVE && spleefAlive.contains(p.getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        leaveCurrentMode(e.getPlayer());
        playerMode.remove(e.getPlayer().getUniqueId());
    }

    private void eliminateSkyWarsPlayer(Player p, String reason) {
        swAlive.remove(p.getUniqueId());
        double minDropY = swLayout != null ? swLayout.voidY + 2 : 62;
        if (p.getLocation().getY() > minDropY) {
            for (ItemStack it : p.getInventory().getContents()) {
                if (it != null && it.getType() != Material.AIR) {
                    p.getWorld().dropItemNaturally(p.getLocation(), it);
                }
            }
        }
        resetPlayerStats(p);
        p.setGameMode(GameMode.SPECTATOR);
        if (swLayout != null) p.teleport(swLayout.spectatorSpawn);
        broadcastSw("§c☠ §f" + p.getName() + " §7" + reason + "! §8(Осталось: §e" + swAlive.size() + "§8)");
        p.sendTitle("§c☠ ВЫБЫЛ", "§7Осталось игроков: §e" + swAlive.size(), 5, 45, 10);
    }

    private void spawnFirework(Location loc) {
        if (loc.getWorld() == null) return;
        Firework fw = (Firework) loc.getWorld().spawnEntity(loc, EntityType.FIREWORK_ROCKET);
        FireworkMeta fm = fw.getFireworkMeta();
        fm.addEffect(FireworkEffect.builder()
                .withColor(Color.AQUA, Color.YELLOW, Color.FUCHSIA)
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
