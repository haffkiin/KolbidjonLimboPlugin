package com.novisvet.limbo;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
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
import org.bukkit.block.Skull;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 3 совершенно новые уникальные мини-игры для KolbidjonLimboPlugin v3.0:
 * 1. 🌌 Грави-Шторм (Gravity Swap) — OX=3500: смена гравитации, ледяной пол, метеориты, обмен местами, Грави-Пушка!
 * 2. 🎁 Охота за Подарками (Gift Heist) — OX=4000: новогодняя деревня, сбор/воровство подарков к своей ёлке!
 * 3. 🧊 Хрустальный Мост (Glass Bridge Royale) — OX=4500: 16 рядов стекла, Снежок-проверка, Толчок соседа!
 */
public class UniqueMinigamesManager implements Listener {

    public static final int GRAV_OX = 3500, GRAV_OZ = 0, GRAV_Y = 90;
    public static final int GIFT_OX = 4000, GIFT_OZ = 0, GIFT_Y = 90;
    public static final int GIFT_CITY_X = -1529, GIFT_CITY_Z = 879;
    public static final int BRIDGE_OX = 4500, BRIDGE_OZ = 0, BRIDGE_Y = 90;

    // Проверенные текстуры голов-подарков (Mojang textures.minecraft.net)
    private static final String TEX_GIFT_RED = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNmNlZjlhYTE0ZTg4NDc3M2VhYzEzNGE0ZWU4OTcyMDYzZjQ2NmRlNjc4MzYzY2Y3YjFhMjFhODViNyJ9fX0=";
    private static final String TEX_GIFT_GOLD = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZDA4Y2U3ZGViYTU2YjcyNmE4MzJjZjc5NjI5YmI1NTE1M2I3MzJkOTRhZDI1OTM0OTM2YmQ2OGM5ZTAyIn19fQ==";
    private static final String TEX_GIFT_BLUE = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYjBhZGFkYjY1NGM2NjVmODQ4NDNmM2U1YzE4Njk0YjMyY2YxZDI3OWRmYjE3MTQ0ZTM3MWUyYzI3In19fQ==";

    public enum GravityEvent {
        LOW_GRAVITY("§b🪶 Лунная Гравитация", "§fВысокие прыжки и плавное падение!"),
        TURBO_KB("§e⚡ Турбо-Импульс", "§fСкорость III и двойная отдача!"),
        ICE_FLOOR("§3❄ Ледяной Пол", "§fАрена превратилась в скользкий лёд!"),
        METEOR_SHOWER("§c☄ Метеоритный Дождь", "§fС неба падают огненные метеориты!"),
        SWAP_POSITIONS("§d🌀 Обмен Местами", "§fВсе игроки поменялись позициями!");

        public final String title;
        public final String subtitle;

        GravityEvent(String title, String subtitle) {
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    private enum State { IDLE, WAITING, COUNTDOWN, ACTIVE, ENDING }

    private final KolbidjonLimboPlugin plugin;
    private final MinigamesManager hub;
    private final Random rnd = new Random();

    // --- 1. Gravity Swap ---
    private State gravState = State.IDLE;
    private int gravToken = 0;
    private final List<UUID> gravPlayers = new ArrayList<>();
    private final Set<UUID> gravAlive = new HashSet<>();
    private final Map<UUID, Long> gravPulseCd = new HashMap<>();
    private final Map<UUID, Integer> gravHooks = new HashMap<>();
    private GravityEvent gravCurrentEvent = GravityEvent.LOW_GRAVITY;
    private int gravCountdown = 0;
    private int gravEventTimer = 0;
    private BukkitTask gravTask;

    // --- 2. Gift Heist ---
    private State giftState = State.IDLE;
    private int giftToken = 0;
    private World giftWorld;
    private final List<UUID> giftPlayers = new ArrayList<>();
    private final Map<UUID, Integer> giftScore = new HashMap<>();
    private final Map<Long, Integer> activeGifts = new HashMap<>(); // packedXZ -> points (1, 2, 3)
    private final Map<Long, Integer> activeGiftY = new HashMap<>(); // packedXZ -> surface Y
    private final Map<Location, org.bukkit.block.data.BlockData> collectedMapHeadsData = new HashMap<>();
    private final Map<Location, PlayerProfile> collectedMapHeadsProfile = new HashMap<>();
    private int giftCountdown = 0;
    private int giftTimeLeft = 90;
    private BukkitTask giftTask;

    // --- 3. Glass Bridge Royale ---
    private State bridgeState = State.IDLE;
    private int bridgeToken = 0;
    private final List<UUID> bridgePlayers = new ArrayList<>();
    private final Set<UUID> bridgeAlive = new HashSet<>();
    private final Map<UUID, Long> bridgeShoveCd = new HashMap<>();
    private boolean[] bridgeLeftSafe = new boolean[16];
    private int bridgeCountdown = 0;
    private int bridgeEventTimer = 12;
    private BukkitTask bridgeTask;

    // --- 4. Hide & Seek (Прятки в Зимнем городе world_gifts) ---
    private State hideState = State.IDLE;
    private int hideToken = 0;
    private final List<UUID> hidePlayers = new ArrayList<>();
    private final Set<UUID> hideHiders = new HashSet<>();
    private final Set<UUID> hideSeekers = new HashSet<>();
    private final Map<UUID, Long> hideTauntCd = new HashMap<>();
    private int hideCountdown = 0;
    private int hidePhaseSec = 0; // >0 = фаза пряток (25с), <=0 = фаза поиска
    private int hideTimeLeft = 150;
    private BukkitTask hideTask;

    private static final String[] SOVIET_FALL_MEMES = {
            "§c☠ %s §7провалился! §e«Шеф, всё пропало! Гипс снимают, клиент уезжает!»",
            "§c☠ %s §7выбрал брак! §e«Какая гадость эта ваша заливная плитка!»",
            "§c☠ %s §7улетел в бездну! §e«Эх, Семён Семёныч!..»",
            "§c☠ %s §7упал! §e«Птичку... жалко!»",
            "§c☠ %s §7не прошёл ОТК! §e«Наши люди на хрупком стекле не ездят!»",
            "§c☠ %s §7сорвался! §e«Огласите весь список, пожалуйста!»",
            "§c☠ %s §7исчез! §e«И тишина...»"
    };

    public UniqueMinigamesManager(KolbidjonLimboPlugin plugin, MinigamesManager hub) {
        this.plugin = plugin;
        this.hub = hub;
    }

    // --- Чистые тестируемые методы ---

    public static boolean[] generateGlassBridge(int rows, Random random) {
        boolean[] safe = new boolean[Math.max(1, rows)];
        for (int i = 0; i < safe.length; i++) {
            safe[i] = random.nextBoolean();
        }
        return safe;
    }

    public static int giftCarrySlownessLevel(int carrying) {
        if (carrying >= 4) return 2;
        if (carrying >= 2) return 1;
        return 0;
    }

    public static int giftTerrainOffset(int dx, int dz) {
        double dist = Math.hypot(dx, dz);
        if (dist <= 4.5) return 0; // Ровная центральная площадь у Ёлки
        double wave = Math.sin(dx * 0.28) * Math.cos(dz * 0.28) + 0.5 * Math.sin((dx + dz) * 0.18);
        int h = (int) Math.round((wave + 1.2) * 1.15);
        return Math.max(0, Math.min(3, h));
    }

    public static boolean isWithinGiftPickup(double px, double py, double pz, int gx, int gy, int gz) {
        return Math.hypot(px - (gx + 0.5), pz - (gz + 0.5)) <= 1.85 && Math.abs(py - gy) <= 2.2;
    }

    public static int glassBridgeRow(int blockZ) {
        int rel = blockZ - (BRIDGE_OZ + 2);
        if (rel < 0) return -1;
        int mod = rel % 3;
        if (mod == 2) return -1; // Пролёт между рядами
        int row = rel / 3;
        return (row >= 0 && row < 16) ? row : -1;
    }

    public static Vector safeKnockbackVector(double fromX, double fromY, double fromZ,
                                             double toX, double toY, double toZ, double mult) {
        double dx = toX - fromX;
        double dz = toZ - fromZ;
        double lenSq = dx * dx + dz * dz;
        if (lenSq < 1e-4) {
            return new Vector(0.0, 0.55, 0.0);
        }
        double inv = mult / Math.sqrt(lenSq);
        return new Vector(dx * inv, 0.55, dz * inv);
    }

    public static int computeInitialSeekerCount(int playerCount) {
        if (playerCount <= 0) return 0;
        return playerCount >= 6 ? 2 : 1;
    }

    public static String formatRadarHint(double distance) {
        if (distance <= 8.0) return "§c🔥 ОЧЕНЬ ГОРЯЧО!";
        if (distance <= 18.0) return "§6☀ Горячо";
        if (distance <= 35.0) return "§e🌤 Тепло";
        return "§b❄ Холодно";
    }

    // --- Проверки участия ---

    public boolean isInActiveMatch(UUID id) {
        return (gravState == State.ACTIVE && gravAlive.contains(id))
                || (giftState == State.ACTIVE && giftPlayers.contains(id))
                || (bridgeState == State.ACTIVE && bridgeAlive.contains(id))
                || (hideState == State.ACTIVE && hidePlayers.contains(id));
    }

    public boolean isPvpAllowed(UUID id) {
        return (gravState == State.ACTIVE && gravAlive.contains(id))
                || (bridgeState == State.ACTIVE && bridgeAlive.contains(id))
                || (hideState == State.ACTIVE && hidePhaseSec <= 0 && hidePlayers.contains(id));
    }

    public int getGravityCount() { return gravPlayers.size(); }
    public int getGiftCount() { return giftPlayers.size(); }
    public int getBridgeCount() { return bridgePlayers.size(); }
    public int getHideSeekCount() { return hidePlayers.size(); }

    public void leaveAll(Player p) {
        UUID id = p.getUniqueId();
        if (gravPlayers.remove(id)) {
            gravAlive.remove(id);
            if (gravPlayers.isEmpty()) stopGravity();
            else if (gravState == State.ACTIVE) checkGravityEnd();
        }
        if (giftPlayers.remove(id)) {
            giftScore.remove(id);
            if (giftPlayers.isEmpty()) stopGift();
        }
        if (bridgePlayers.remove(id)) {
            bridgeAlive.remove(id);
            if (bridgePlayers.isEmpty()) stopBridge();
            else if (bridgeState == State.ACTIVE) checkBridgeEnd();
        }
        if (hidePlayers.remove(id)) {
            hideHiders.remove(id);
            hideSeekers.remove(id);
            hideTauntCd.remove(id);
            if (hidePlayers.isEmpty()) stopHideSeek();
            else if (hideState == State.ACTIVE) checkHideSeekEnd();
        }
    }

    // =========================================================================
    // 1. 🌌 GRAVITY SWAP (Грави-Шторм)
    // =========================================================================

    public void joinGravity(Player p) {
        hub.leaveCurrentMode(p);
        hub.setPlayerMode(p.getUniqueId(), MinigamesManager.Mode.GRAVITY_SWAP);
        World w = hub.getOrCreateArenaWorld();
        if (gravState == State.IDLE) buildGravityArena(w, false);
        if (!gravPlayers.contains(p.getUniqueId())) gravPlayers.add(p.getUniqueId());
        if (gravState == State.ACTIVE || gravState == State.ENDING) {
            hub.resetPlayerClean(p, GameMode.SPECTATOR);
            p.teleport(new Location(w, GRAV_OX + 0.5, GRAV_Y + 9.0, GRAV_OZ + 0.5));
            p.sendMessage("§b🌌 Раунд Грави-Шторма уже идёт! Вы наблюдаете — в следующем раунде сыграете автоматически. Меню: §f/games");
            updateGravityScoreboards();
            return;
        }
        hub.resetPlayerClean(p, GameMode.ADVENTURE);
        p.teleport(new Location(w, GRAV_OX + 0.5, GRAV_Y + 1.5, GRAV_OZ + 0.5));
        giveLobbyItems(p, "gravity");
        p.sendMessage("§b§l🌌 Грави-Шторм §8| §fКаждые 9с меняется гравитация и физика арены! Скидывай врагов Грави-Пушкой!");
        if (gravState == State.IDLE) {
            gravState = State.WAITING;
            gravTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickGravity, 20L, 20L);
        }
        checkGravityStart();
    }

    public void forceStartGravity(Player p) {
        if (!gravPlayers.contains(p.getUniqueId())) joinGravity(p);
        if (gravState == State.WAITING || gravState == State.COUNTDOWN) {
            gravState = State.COUNTDOWN;
            gravCountdown = 3;
            broadcast(gravPlayers, "§a⚡ " + p.getName() + " §fзапустил Грави-Шторм! Старт через §e3 сек§f!");
        }
    }

    private void checkGravityStart() {
        if (gravState != State.WAITING) return;
        int min = hub.getLobbyConfig().getMinPlayers("gravity");
        if (LobbyConfig.canStart(gravPlayers.size(), min)) {
            gravState = State.COUNTDOWN;
            gravCountdown = 8;
        }
    }

    private void tickGravity() {
        if (gravPlayers.isEmpty()) { stopGravity(); return; }
        if (gravState == State.WAITING) {
            int min = hub.getLobbyConfig().getMinPlayers("gravity");
            if (LobbyConfig.canStart(gravPlayers.size(), min)) { checkGravityStart(); return; }
            sendActionBar(gravPlayers, LobbyConfig.formatWaitingBar("🌌 Грави-Шторм", gravPlayers.size(), min));
            updateGravityScoreboards();
            return;
        }
        if (gravState == State.COUNTDOWN) {
            gravCountdown--;
            if (gravCountdown <= 0) startGravityMatch();
            else {
                sendActionBar(gravPlayers, "§b🌌 Старт Грави-Шторма через §e" + gravCountdown + " сек§b!");
                updateGravityScoreboards();
            }
            return;
        }
        if (gravState == State.ACTIVE) {
            gravEventTimer--;
            if (gravEventTimer <= 0) {
                triggerGravityEvent();
                gravEventTimer = 9;
            }
            sendActionBar(gravPlayers, gravCurrentEvent.title + " §8| §7Следующая смена: §e" + gravEventTimer + "с §8| §aЖивых: §f" + gravAlive.size());
            updateGravityScoreboards();
        }
    }

    private void updateGravityScoreboards() {
        for (UUID id : gravPlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            List<String> lines = new ArrayList<>();
            lines.add("§8§m------------------");
            if (gravState == State.ACTIVE) {
                lines.add("§fИвент: " + gravCurrentEvent.title);
                lines.add("§fСмена через: §e" + gravEventTimer + "с");
                lines.add("§fЖивых: §a" + gravAlive.size() + "§7/§f" + gravPlayers.size());
                lines.add("§fГрави-Рывков: §b" + gravHooks.getOrDefault(id, 0));
            } else {
                lines.add("§fСтатус: §eОжидание");
                lines.add("§fИгроков: §a" + gravPlayers.size() + "§7/§f" + hub.getLobbyConfig().getMinPlayers("gravity"));
            }
            lines.add("§8§m------------------");
            GameScoreboardManager.show(p, "§b§l🌌 ГРАВИ-ШТОРМ", lines);
        }
    }

    private void startGravityMatch() {
        gravState = State.ACTIVE;
        gravAlive.clear();
        gravAlive.addAll(gravPlayers);
        gravPulseCd.clear();
        gravHooks.clear();
        gravEventTimer = 7;
        World w = hub.getOrCreateArenaWorld();
        buildGravityArena(w, false);

        int n = gravPlayers.size();
        for (int i = 0; i < n; i++) {
            Player p = Bukkit.getPlayer(gravPlayers.get(i));
            if (p == null) continue;
            double ang = (2.0 * Math.PI * i) / Math.max(1, n);
            Location sp = new Location(w, GRAV_OX + Math.cos(ang) * 9 + 0.5, GRAV_Y + 1.5, GRAV_OZ + Math.sin(ang) * 9 + 0.5);
            hub.resetPlayerClean(p, GameMode.ADVENTURE);
            p.teleport(sp);
            gravHooks.put(p.getUniqueId(), 3);
            p.getInventory().setItem(0, makeItem(Material.BLAZE_ROD, "§b§l⚡ Грави-Пушка", "§7ПКМ — импульс отталкивания (КД 3с)"));
            p.getInventory().setItem(1, makeItem(Material.FISHING_ROD, "§e🪝 Грави-Рывок (3 заряда)", "§7ПКМ — рывок вперёд и вверх!"));
            p.sendTitle("§b§l🌌 ГРАВИ-ШТОРМ!", "§fВыживи на парящей арене!", 5, 40, 10);
        }
    }

    private void triggerGravityEvent() {
        GravityEvent[] all = GravityEvent.values();
        gravCurrentEvent = all[rnd.nextInt(all.length)];
        World w = hub.getOrCreateArenaWorld();

        for (UUID id : gravAlive) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            p.removePotionEffect(PotionEffectType.JUMP_BOOST);
            p.removePotionEffect(PotionEffectType.SLOW_FALLING);
            p.removePotionEffect(PotionEffectType.SPEED);
            p.sendTitle(gravCurrentEvent.title, gravCurrentEvent.subtitle, 5, 45, 10);
            p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.2f);
        }

        switch (gravCurrentEvent) {
            case LOW_GRAVITY -> {
                for (UUID id : gravAlive) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 200, 3));
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 200, 0));
                    }
                }
            }
            case TURBO_KB -> {
                for (UUID id : gravAlive) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 200, 2));
                }
            }
            case ICE_FLOOR -> turnExistingGravityFloorToIce(w);
            case METEOR_SHOWER -> {
                for (int i = 0; i < 6; i++) {
                    int mx = GRAV_OX + rnd.nextInt(25) - 12;
                    int mz = GRAV_OZ + rnd.nextInt(25) - 12;
                    Location impact = new Location(w, mx + 0.5, GRAV_Y + 1.0, mz + 0.5);
                    w.spawnParticle(Particle.EXPLOSION, impact, 2);
                    w.playSound(impact, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.3f);
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            if (rnd.nextBoolean()) w.getBlockAt(mx + dx, GRAV_Y, mz + dz).setType(Material.AIR);
                        }
                    }
                }
            }
            case SWAP_POSITIONS -> {
                List<Player> aliveList = new ArrayList<>();
                for (UUID id : gravAlive) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null) aliveList.add(p);
                }
                if (aliveList.size() >= 2) {
                    List<Location> locs = new ArrayList<>();
                    for (Player p : aliveList) locs.add(p.getLocation().clone());
                    Collections.rotate(locs, 1);
                    for (int i = 0; i < aliveList.size(); i++) {
                        aliveList.get(i).teleport(locs.get(i));
                    }
                }
            }
        }
    }

    private void checkGravityEnd() {
        if (gravState != State.ACTIVE) return;
        if ((gravPlayers.size() == 1 && gravAlive.isEmpty()) || (gravPlayers.size() > 1 && gravAlive.size() <= 1)) {
            gravState = State.ENDING;
            final int token = ++gravToken;
            String winner = "Никто";
            if (gravAlive.size() == 1) {
                Player wp = Bukkit.getPlayer(gravAlive.iterator().next());
                if (wp != null) {
                    winner = wp.getName();
                    hub.recordWin(wp);
                    wp.sendTitle("§b§l🏆 ПОБЕДА!", "§eТы покорил Грави-Шторм!", 5, 60, 15);
                    wp.playSound(wp.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                    spawnFirework(wp.getLocation(), Color.AQUA, Color.PURPLE);
                }
            }
            broadcast(gravPlayers, "§b§l🌌 Грави-Шторм завершён! Победитель: §e" + winner);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (token != gravToken) return;
                if (gravPlayers.isEmpty()) { stopGravity(); return; }
                gravState = State.WAITING;
                World w = hub.getOrCreateArenaWorld();
                buildGravityArena(w, false);
                for (UUID id : gravPlayers) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null) {
                        hub.resetPlayerClean(p, GameMode.ADVENTURE);
                        p.teleport(new Location(w, GRAV_OX + 0.5, GRAV_Y + 1.5, GRAV_OZ + 0.5));
                        giveLobbyItems(p, "gravity");
                    }
                }
                checkGravityStart();
            }, 80L);
        }
    }

    private void turnExistingGravityFloorToIce(World w) {
        for (int dx = -19; dx <= 19; dx++) {
            for (int dz = -19; dz <= 19; dz++) {
                for (int dy = 0; dy <= 2; dy++) {
                    Block b = w.getBlockAt(GRAV_OX + dx, GRAV_Y + dy, GRAV_OZ + dz);
                    Material m = b.getType();
                    if (m == Material.QUARTZ_BLOCK) {
                        b.setType(Material.BLUE_ICE, false);
                    } else if (m == Material.AMETHYST_BLOCK) {
                        b.setType(Material.PACKED_ICE, false);
                    }
                }
            }
        }
    }

    private void buildGravityArena(World w, boolean ice) {
        Material mainMat = ice ? Material.BLUE_ICE : Material.QUARTZ_BLOCK;
        Material accentMat = ice ? Material.PACKED_ICE : Material.AMETHYST_BLOCK;
        for (int dx = -19; dx <= 19; dx++) {
            for (int dz = -19; dz <= 19; dz++) {
                double d = Math.hypot(dx, dz);
                for (int dy = -2; dy <= 7; dy++) {
                    w.getBlockAt(GRAV_OX + dx, GRAV_Y + dy, GRAV_OZ + dz).setType(Material.AIR);
                }
                if (d <= 12.5) {
                    // Центральный рельефный остров с коническим дном
                    w.getBlockAt(GRAV_OX + dx, GRAV_Y, GRAV_OZ + dz).setType(((dx + dz) & 3) == 0 ? accentMat : mainMat);
                    if (d <= 10.0) w.getBlockAt(GRAV_OX + dx, GRAV_Y - 1, GRAV_OZ + dz).setType(Material.DEEPSLATE_BRICKS);
                    if (d <= 6.5) w.getBlockAt(GRAV_OX + dx, GRAV_Y - 2, GRAV_OZ + dz).setType(Material.OBSIDIAN);
                }
            }
        }
        // 4 приподнятых парящих мини-острова (+2 блока) с мостиками и кристальными колоннами
        int[][] islands = {{15, 0}, {-15, 0}, {0, 15}, {0, -15}};
        for (int[] isl : islands) {
            int ix = GRAV_OX + isl[0], iz = GRAV_OZ + isl[1];
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (Math.hypot(dx, dz) <= 3.2) {
                        w.getBlockAt(ix + dx, GRAV_Y + 2, iz + dz).setType(mainMat);
                        w.getBlockAt(ix + dx, GRAV_Y + 1, iz + dz).setType(Material.DEEPSLATE_BRICKS);
                    }
                }
            }
            w.getBlockAt(ix, GRAV_Y + 3, iz).setType(Material.AMETHYST_BLOCK);
            w.getBlockAt(ix, GRAV_Y + 4, iz).setType(Material.SEA_LANTERN);
            // Ступенчатый мостик к центру
            int stepX = Integer.compare(isl[0], 0);
            int stepZ = Integer.compare(isl[1], 0);
            for (int s = 11; s <= 13; s++) {
                int by = GRAV_Y + (s >= 12 ? 1 : 0);
                w.getBlockAt(GRAV_OX + stepX * s, by, GRAV_OZ + stepZ * s).setType(accentMat);
            }
        }
        // Центральный маяк и аметистовые арки
        w.getBlockAt(GRAV_OX, GRAV_Y, GRAV_OZ).setType(Material.SEA_LANTERN);
        for (int[] p : new int[][]{{5, 5}, {-5, 5}, {5, -5}, {-5, -5}}) {
            for (int dy = 1; dy <= 3; dy++) w.getBlockAt(GRAV_OX + p[0], GRAV_Y + dy, GRAV_OZ + p[1]).setType(Material.QUARTZ_PILLAR);
            w.getBlockAt(GRAV_OX + p[0], GRAV_Y + 4, GRAV_OZ + p[1]).setType(Material.LANTERN);
        }
    }

    private void stopGravity() {
        gravToken++;
        if (gravTask != null) { gravTask.cancel(); gravTask = null; }
        gravState = State.IDLE;
        gravAlive.clear();
    }

    // =========================================================================
    // 2. 🎁 GIFT HEIST (Охота за Подарками)
    // =========================================================================

    private World getOrCreateGiftWorld() {
        if (giftWorld != null) return giftWorld;
        giftWorld = Bukkit.getWorld("world_gifts");
        if (giftWorld == null) {
            WorldCreator wc = new WorldCreator("world_gifts");
            wc.generateStructures(false);
            giftWorld = wc.createWorld();
            if (giftWorld != null) {
                giftWorld.setKeepSpawnInMemory(false);
                giftWorld.setAutoSave(false);
                hub.configureNoMobsWorld(giftWorld);
            }
        } else {
            hub.configureNoMobsWorld(giftWorld);
        }
        return giftWorld != null ? giftWorld : hub.getOrCreateArenaWorld();
    }

    private Location getGiftSafeSpawn(World w) {
        int sx = GIFT_CITY_X;
        int sz = GIFT_CITY_Z;
        int topY = w.getHighestBlockYAt(sx, sz);
        if (topY < 10) {
            Location sp = w.getSpawnLocation().clone();
            sx = sp.getBlockX();
            sz = sp.getBlockZ();
            topY = w.getHighestBlockYAt(sx, sz);
        }
        return new Location(w, sx + 0.5, topY + 1.1, sz + 0.5);
    }

    public void joinGiftHeist(Player p) {
        hub.leaveCurrentMode(p);
        hub.setPlayerMode(p.getUniqueId(), MinigamesManager.Mode.GIFT_HEIST);
        World w = getOrCreateGiftWorld();
        if (!giftPlayers.contains(p.getUniqueId())) giftPlayers.add(p.getUniqueId());
        if (giftState == State.ACTIVE) {
            giftScore.putIfAbsent(p.getUniqueId(), 0);
            hub.resetPlayerClean(p, GameMode.ADVENTURE);
            p.teleport(getGiftSafeSpawn(w));
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Math.max(40, giftTimeLeft * 20), 0, true, false));
            p.sendMessage("§c§l🎁 Охота за Подарками уже идёт! §fПодключайтесь — ищите подарки и жмите §eПКМ§f!");
            updateGiftScoreboards();
            return;
        }
        hub.resetPlayerClean(p, GameMode.ADVENTURE);
        p.teleport(getGiftSafeSpawn(w));
        if (giftState != State.ENDING) {
            giveLobbyItems(p, "gifts");
        }
        updateGiftScoreboards();
        p.sendMessage("§c§l🎁 Охота за Подарками §8| §fИщи по Зимнему городу новогодние подарки и жми по ним §eПКМ§f за 90 сек!");
        if (giftState == State.IDLE) {
            giftState = State.WAITING;
            giftTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickGift, 20L, 20L);
        }
        checkGiftStart();
    }

    public void forceStartGiftHeist(Player p) {
        if (!giftPlayers.contains(p.getUniqueId())) joinGiftHeist(p);
        if (giftState == State.WAITING || giftState == State.COUNTDOWN) {
            giftState = State.COUNTDOWN;
            giftCountdown = 3;
            broadcast(giftPlayers, "§a⚡ " + p.getName() + " §fзапустил Охоту за Подарками! Старт через §e3 сек§f!");
        }
    }

    private void checkGiftStart() {
        if (giftState != State.WAITING) return;
        int min = hub.getLobbyConfig().getMinPlayers("gifts");
        if (LobbyConfig.canStart(giftPlayers.size(), min)) {
            giftState = State.COUNTDOWN;
            giftCountdown = 8;
        }
    }

    private void tickGift() {
        if (giftPlayers.isEmpty()) { stopGift(); return; }
        if (giftState == State.WAITING) {
            int min = hub.getLobbyConfig().getMinPlayers("gifts");
            if (LobbyConfig.canStart(giftPlayers.size(), min)) { checkGiftStart(); return; }
            sendActionBar(giftPlayers, LobbyConfig.formatWaitingBar("🎁 Охота за Подарками", giftPlayers.size(), min));
            updateGiftScoreboards();
            return;
        }
        if (giftState == State.COUNTDOWN) {
            giftCountdown--;
            if (giftCountdown <= 0) startGiftMatch();
            else {
                sendActionBar(giftPlayers, "§c🎁 Старт Охоты за Подарками через §e" + giftCountdown + " сек§c!");
                updateGiftScoreboards();
            }
            return;
        }
        if (giftState == State.ACTIVE) {
            giftTimeLeft--;
            World w = getOrCreateGiftWorld();
            if (activeGifts.size() < 26) spawnRandomGift(w);
            // Подсвечиваем заспавненные подарки партиклами, чтобы их было легко и красиво находить!
            for (Map.Entry<Long, Integer> entry : activeGifts.entrySet()) {
                int gx = (int) (entry.getKey() >> 32);
                int gz = (int) (long) entry.getKey();
                int gy = activeGiftY.getOrDefault(entry.getKey(), 72);
                w.spawnParticle(Particle.END_ROD, new Location(w, gx + 0.5, gy + 0.8, gz + 0.5), 2, 0.15, 0.2, 0.15, 0.01);
            }
            updateGiftScoreboards();
            for (UUID id : giftPlayers) {
                Player p = Bukkit.getPlayer(id);
                if (p == null) continue;
                int score = giftScore.getOrDefault(id, 0);
                p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(
                        "§c🎁 Подарки: §e" + score + " §8| §7На карте: §f" + activeGifts.size() + " §8| §bВремя: §f" + giftTimeLeft + "с"));
            }

            if (giftTimeLeft <= 0) finishGiftMatch();
        }
    }

    private void startGiftMatch() {
        giftState = State.ACTIVE;
        giftTimeLeft = 90;
        giftScore.clear();
        World w = getOrCreateGiftWorld();
        clearGifts(w);
        for (int i = 0; i < 24; i++) spawnRandomGift(w);
        Location sp = getGiftSafeSpawn(w);

        for (UUID id : giftPlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            giftScore.put(id, 0);
            hub.resetPlayerClean(p, GameMode.ADVENTURE);
            p.teleport(sp);
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 95, 0, true, false));
            p.sendTitle("§c§l🎁 ОХОТА ЗА ПОДАРКАМИ!", "§fИщи подарки по городу и жми ПКМ!", 5, 45, 10);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.3f);
        }
        updateGiftScoreboards();
    }

    private void spawnRandomGift(World w) {
        int dx = rnd.nextInt(111) - 55;
        int dz = rnd.nextInt(111) - 55;
        if (Math.hypot(dx, dz) < 4.0) return;
        int gx = GIFT_CITY_X + dx, gz = GIFT_CITY_Z + dz;
        long key = pack(gx, gz);
        if (activeGifts.containsKey(key)) return;
        int topY = w.getHighestBlockYAt(gx, gz);
        // Спавним только на уровне улиц и площадей (Y 68..82), не на крышах и не на потолке!
        if (topY < 68 || topY > 82) return;
        Block ground = w.getBlockAt(gx, topY, gz);
        if (!ground.getType().isSolid() || ground.getType().name().contains("LEAVES")) return;
        int gy = topY + 1;
        Block target = w.getBlockAt(gx, gy, gz);
        if (target.getType() != Material.AIR) return;

        int roll = rnd.nextInt(10);
        int pts = roll < 2 ? 3 : (roll < 5 ? 2 : 1);
        String tex = pts == 3 ? TEX_GIFT_GOLD : (pts == 2 ? TEX_GIFT_BLUE : TEX_GIFT_RED);
        placePresentHead(target, tex);
        activeGifts.put(key, pts);
        activeGiftY.put(key, gy);
    }

    private void placePresentHead(Block b, String base64Texture) {
        b.setType(Material.PLAYER_HEAD, false);
        if (b.getState() instanceof Skull skull) {
            try {
                PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID(), "Present");
                profile.setProperty(new ProfileProperty("textures", base64Texture));
                skull.setPlayerProfile(profile);
                skull.update(true, false);
            } catch (Throwable ignored) {
            }
        }
    }

    private void updateGiftScoreboards() {
        List<Map.Entry<UUID, Integer>> sorted = new ArrayList<>(giftScore.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));

        for (UUID id : giftPlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            List<String> lines = new ArrayList<>();
            lines.add("§8§m------------------");
            if (giftState == State.ACTIVE) {
                lines.add("§f⏱ Время: §e" + giftTimeLeft + "с");
                lines.add("§f🎁 На карте: §a" + activeGifts.size());
                lines.add("§f★ Твои очки: §6§l" + giftScore.getOrDefault(id, 0));
                lines.add("");
                lines.add("§e§lТоп охотников:");
                int shown = 0;
                for (Map.Entry<UUID, Integer> e : sorted) {
                    if (shown++ >= 5) break;
                    Player pl = Bukkit.getPlayer(e.getKey());
                    String name = pl != null ? pl.getName() : "Игрок";
                    lines.add("§7" + shown + ". §f" + name + " §8- §6" + e.getValue());
                }
            } else {
                int min = hub.getLobbyConfig().getMinPlayers("gifts");
                lines.add("§fСтатус: §eОжидание");
                lines.add("§fИгроков: §a" + giftPlayers.size() + "§7/§f" + min);
                lines.add("");
                lines.add("§7Тыкай §eПКМ §7по");
                lines.add("§7головам-подаркам!");
            }
            lines.add("§8§m------------------");
            GameScoreboardManager.show(p, "§c§l🎁 ОХОТА ЗА ПОДАРКАМИ", lines);
        }
    }

    private void clearGifts(World w) {
        for (long key : activeGifts.keySet()) {
            int gx = (int) (key >> 32);
            int gz = (int) key;
            int gy = activeGiftY.getOrDefault(key, GIFT_Y + 1);
            w.getBlockAt(gx, gy, gz).setType(Material.AIR);
        }
        activeGifts.clear();
        activeGiftY.clear();
        // Восстанавливаем все родные подарки-головы карты, собранные за раунд!
        for (Map.Entry<Location, org.bukkit.block.data.BlockData> e : collectedMapHeadsData.entrySet()) {
            Block b = e.getKey().getBlock();
            b.setBlockData(e.getValue(), false);
            PlayerProfile prof = collectedMapHeadsProfile.get(e.getKey());
            if (prof != null && b.getState() instanceof Skull sk) {
                try {
                    sk.setPlayerProfile(prof);
                    sk.update(true, false);
                } catch (Throwable ignored) {}
            }
        }
        collectedMapHeadsData.clear();
        collectedMapHeadsProfile.clear();
    }

    private void finishGiftMatch() {
        if (giftState == State.ENDING) return;
        giftState = State.ENDING;
        final int token = ++giftToken;
        UUID bestId = null;
        int bestScore = -1;
        for (Map.Entry<UUID, Integer> e : giftScore.entrySet()) {
            if (e.getValue() > bestScore) { bestScore = e.getValue(); bestId = e.getKey(); }
        }
        Player wp = bestId != null ? Bukkit.getPlayer(bestId) : null;
        String wName = wp != null ? wp.getName() : "Никто";
        if (wp != null && bestScore > 0) {
            hub.recordWin(wp);
            wp.sendTitle("§6§l🏆 ПОБЕДА!", "§eТы собрал больше всех подарков (" + bestScore + ")!", 5, 60, 15);
            wp.playSound(wp.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
            spawnFirework(wp.getLocation(), Color.RED, Color.LIME);
        }
        broadcast(giftPlayers, "§c§l🎁 Охота за Подарками завершена! Победитель: §e" + wName + " §f(" + Math.max(0, bestScore) + " очков)!");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (token != giftToken) return;
            if (giftPlayers.isEmpty()) { stopGift(); return; }
            giftState = State.WAITING;
            World w = getOrCreateGiftWorld();
            clearGifts(w);
            Location sp = getGiftSafeSpawn(w);
            for (UUID id : giftPlayers) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    hub.resetPlayerClean(p, GameMode.ADVENTURE);
                    p.teleport(sp);
                    giveLobbyItems(p, "gifts");
                }
            }
            checkGiftStart();
        }, 80L);
    }

    private void stopGift() {
        giftToken++;
        if (giftTask != null) { giftTask.cancel(); giftTask = null; }
        if (giftWorld != null) {
            clearGifts(giftWorld);
        }
        giftState = State.IDLE;
        activeGifts.clear();
    }

    // =========================================================================
    // 3. 🧊 GLASS BRIDGE ROYALE (Хрустальный Мост)
    // =========================================================================

    public void joinGlassBridge(Player p) {
        hub.leaveCurrentMode(p);
        hub.setPlayerMode(p.getUniqueId(), MinigamesManager.Mode.GLASS_BRIDGE);
        World w = hub.getOrCreateArenaWorld();
        if (bridgeState == State.IDLE) buildGlassBridgeArena(w);
        if (!bridgePlayers.contains(p.getUniqueId())) bridgePlayers.add(p.getUniqueId());
        if (bridgeState == State.ACTIVE || bridgeState == State.ENDING) {
            hub.resetPlayerClean(p, GameMode.SPECTATOR);
            p.teleport(new Location(w, BRIDGE_OX + 0.5, BRIDGE_Y + 9.0, BRIDGE_OZ + 16.0));
            p.sendMessage("§b🧊 Раунд Хрустального Моста уже идёт! Вы наблюдаете — в следующем раунде сыграете автоматически. Меню: §f/games");
            updateBridgeScoreboards();
            return;
        }
        hub.resetPlayerClean(p, GameMode.ADVENTURE);
        p.teleport(new Location(w, BRIDGE_OX + 0.5, BRIDGE_Y + 1.5, BRIDGE_OZ - 2.5, 0, 0));
        giveLobbyItems(p, "bridge");
        p.sendMessage("§b§l🧊 Хрустальный Мост §8| §f16 рядов стекла! Снежок-ОТК проверяет брак, Толчок сбивает соседа, Сгущёнка даёт супер-прыжок!");
        if (bridgeState == State.IDLE) {
            bridgeState = State.WAITING;
            bridgeTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickBridge, 20L, 20L);
        }
        checkBridgeStart();
    }

    public void forceStartGlassBridge(Player p) {
        if (!bridgePlayers.contains(p.getUniqueId())) joinGlassBridge(p);
        if (bridgeState == State.WAITING || bridgeState == State.COUNTDOWN) {
            bridgeState = State.COUNTDOWN;
            bridgeCountdown = 3;
            broadcast(bridgePlayers, "§a⚡ " + p.getName() + " §fзапустил Хрустальный Мост! Старт через §e3 сек§f!");
        }
    }

    private void checkBridgeStart() {
        if (bridgeState != State.WAITING) return;
        int min = hub.getLobbyConfig().getMinPlayers("bridge");
        if (LobbyConfig.canStart(bridgePlayers.size(), min)) {
            bridgeState = State.COUNTDOWN;
            bridgeCountdown = 8;
        }
    }

    private void tickBridge() {
        if (bridgePlayers.isEmpty()) { stopBridge(); return; }
        if (bridgeState == State.WAITING) {
            int min = hub.getLobbyConfig().getMinPlayers("bridge");
            if (LobbyConfig.canStart(bridgePlayers.size(), min)) { checkBridgeStart(); return; }
            sendActionBar(bridgePlayers, LobbyConfig.formatWaitingBar("🧊 Хрустальный Мост", bridgePlayers.size(), min));
            updateBridgeScoreboards();
            return;
        }
        if (bridgeState == State.COUNTDOWN) {
            bridgeCountdown--;
            if (bridgeCountdown <= 0) startBridgeMatch();
            else {
                sendActionBar(bridgePlayers, "§b🧊 Старт Хрустального Моста через §e" + bridgeCountdown + " сек§b!");
                updateBridgeScoreboards();
            }
            return;
        }
        if (bridgeState == State.ACTIVE) {
            bridgeEventTimer--;
            if (bridgeEventTimer <= 0) {
                bridgeEventTimer = 12;
                int roll = rnd.nextInt(3);
                World w = hub.getOrCreateArenaWorld();
                if (roll == 0) {
                    broadcast(bridgePlayers, "§e📢 «ПЕРЕУЧЁТ НА СКЛАДЕ!» §fХрупкий брак подсвечен красными искрами на 1 сек!");
                    for (int row = 0; row < bridgeLeftSafe.length; row++) {
                        int rz = BRIDGE_OZ + 2 + row * 3;
                        int bx = bridgeLeftSafe[row] ? (BRIDGE_OX + 1) : (BRIDGE_OX - 2);
                        w.spawnParticle(Particle.FLAME, new Location(w, bx + 1.0, BRIDGE_Y + 1.2, rz + 1.0), 8, 0.4, 0.1, 0.4, 0.01);
                    }
                } else if (roll == 1) {
                    broadcast(bridgePlayers, "§b📢 «ЧАС ПИК В АВТОБУСЕ!» §fВсем выдано Ускорение II на 4 сек!");
                    for (UUID id : bridgeAlive) {
                        Player pl = Bukkit.getPlayer(id);
                        if (pl != null) pl.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1, true, false));
                    }
                } else {
                    broadcast(bridgePlayers, "§6📢 «ЭТО НЕ НА НОВЫЙ ГОД!» §fПраздничный салют над мостом!");
                    spawnFirework(new Location(w, BRIDGE_OX + 0.5, BRIDGE_Y + 6, BRIDGE_OZ + 26), Color.RED, Color.YELLOW);
                }
            }
            sendActionBar(bridgePlayers, "§c★ Хрустальный Мост СССР §8| §aЖивых: §f" + bridgeAlive.size() + " §8| §e«Надо, Федя, надо!»");
            updateBridgeScoreboards();
        }
    }

    private void updateBridgeScoreboards() {
        for (UUID id : bridgePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            List<String> lines = new ArrayList<>();
            lines.add("§8§m------------------");
            if (bridgeState == State.ACTIVE) {
                int curRow = Math.max(0, Math.min(16, (p.getLocation().getBlockZ() - BRIDGE_OZ) / 3));
                lines.add("§fЖивых: §a" + bridgeAlive.size() + "§7/§f" + bridgePlayers.size());
                lines.add("§fПройдено: §e" + curRow + " §7/ 16");
                lines.add("§fИвент через: §b" + bridgeEventTimer + "с");
                lines.add("§7❄ ОТК | 💨 Очередь | 🥫 Сгущёнка");
            } else {
                lines.add("§fСтатус: §eОжидание");
                lines.add("§fИгроков: §a" + bridgePlayers.size() + "§7/§f" + hub.getLobbyConfig().getMinPlayers("bridge"));
            }
            lines.add("§8§m------------------");
            GameScoreboardManager.show(p, "§c§l★ МОСТ ГОСТ-77 ★", lines);
        }
    }

    private void startBridgeMatch() {
        bridgeState = State.ACTIVE;
        bridgeAlive.clear();
        bridgeAlive.addAll(bridgePlayers);
        bridgeShoveCd.clear();
        bridgeEventTimer = 10;
        bridgeLeftSafe = generateGlassBridge(16, rnd);
        World w = hub.getOrCreateArenaWorld();
        buildGlassBridgeArena(w);

        for (UUID id : bridgePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            hub.resetPlayerClean(p, GameMode.ADVENTURE);
            p.teleport(new Location(w, BRIDGE_OX + 0.5, BRIDGE_Y + 1.5, BRIDGE_OZ - 2.5, 0, 0));
            ItemStack snowballs = makeItem(Material.SNOWBALL, "§f❄ Снежок-ОТК (3 шт)", "§7Проверено Госстандартом!", "§7Кинь в стекло — брак разобьётся!");
            snowballs.setAmount(3);
            p.getInventory().setItem(0, snowballs);
            p.getInventory().setItem(1, makeItem(Material.FEATHER, "§e💨 «Вас тут не стояло!»", "§7ПКМ рядом с соседом — толкнуть (КД 5с)"));
            p.getInventory().setItem(2, makeItem(Material.HONEY_BOTTLE, "§6🥫 Сгущёнка СССР (1 шт)", "§7ПКМ — супер-прыжок + Ускорение на 4с!"));
            p.sendTitle("§c§l★ ХРУСТАЛЬНЫЙ МОСТ ★", "§e«Надо, Федя, надо! Пройди по ГОСТу!»", 5, 45, 10);
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.4f);
        }
        updateBridgeScoreboards();
    }

    private void buildGlassBridgeArena(World w) {
        // Стартовый ледяной портал (Z = -5..-1)
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -5; dz <= -1; dz++) {
                w.getBlockAt(BRIDGE_OX + dx, BRIDGE_Y, BRIDGE_OZ + dz).setType((dx + dz) % 2 == 0 ? Material.QUARTZ_BLOCK : Material.PACKED_ICE);
                for (int dy = 1; dy <= 6; dy++) w.getBlockAt(BRIDGE_OX + dx, BRIDGE_Y + dy, BRIDGE_OZ + dz).setType(Material.AIR);
            }
        }
        for (int dy = 1; dy <= 5; dy++) {
            w.getBlockAt(BRIDGE_OX - 4, BRIDGE_Y + dy, BRIDGE_OZ - 1).setType(Material.QUARTZ_PILLAR);
            w.getBlockAt(BRIDGE_OX + 4, BRIDGE_Y + dy, BRIDGE_OZ - 1).setType(Material.QUARTZ_PILLAR);
        }
        for (int dx = -4; dx <= 4; dx++) w.getBlockAt(BRIDGE_OX + dx, BRIDGE_Y + 6, BRIDGE_OZ - 1).setType(Material.BLUE_ICE);

        // 16 рядов стекла (шаг 3 блока по Z: Z = 2, 5, 8 ... 47) + парящие ледяные арки с фонарями по бокам
        for (int row = 0; row < 16; row++) {
            int rz = BRIDGE_OZ + 2 + row * 3;
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    w.getBlockAt(BRIDGE_OX + dx, BRIDGE_Y, rz + dz).setType(Material.AIR);
                }
            }
            for (int dz = 0; dz <= 1; dz++) {
                w.getBlockAt(BRIDGE_OX - 2, BRIDGE_Y, rz + dz).setType(Material.LIGHT_BLUE_STAINED_GLASS);
                w.getBlockAt(BRIDGE_OX - 1, BRIDGE_Y, rz + dz).setType(Material.LIGHT_BLUE_STAINED_GLASS);
                w.getBlockAt(BRIDGE_OX + 1, BRIDGE_Y, rz + dz).setType(Material.LIGHT_BLUE_STAINED_GLASS);
                w.getBlockAt(BRIDGE_OX + 2, BRIDGE_Y, rz + dz).setType(Material.LIGHT_BLUE_STAINED_GLASS);
            }
            if (row % 3 == 0) {
                for (int dy = 0; dy <= 5; dy++) {
                    w.getBlockAt(BRIDGE_OX - 6, BRIDGE_Y + dy, rz).setType(Material.PACKED_ICE);
                    w.getBlockAt(BRIDGE_OX + 6, BRIDGE_Y + dy, rz).setType(Material.PACKED_ICE);
                }
                w.getBlockAt(BRIDGE_OX - 6, BRIDGE_Y + 6, rz).setType(Material.SEA_LANTERN);
                w.getBlockAt(BRIDGE_OX + 6, BRIDGE_Y + 6, rz).setType(Material.SEA_LANTERN);
            }
        }
        // Финишный Новогодний Тронный Зал (Z = 50..57)
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = 50; dz <= 57; dz++) {
                boolean carpet = Math.abs(dx) <= 1;
                w.getBlockAt(BRIDGE_OX + dx, BRIDGE_Y, BRIDGE_OZ + dz).setType(carpet ? Material.RED_WOOL : Material.GOLD_BLOCK);
                for (int dy = 1; dy <= 6; dy++) w.getBlockAt(BRIDGE_OX + dx, BRIDGE_Y + dy, BRIDGE_OZ + dz).setType(Material.AIR);
            }
        }
        w.getBlockAt(BRIDGE_OX, BRIDGE_Y + 1, BRIDGE_OZ + 55).setType(Material.BEACON);
        w.getBlockAt(BRIDGE_OX - 3, BRIDGE_Y + 1, BRIDGE_OZ + 54).setType(Material.SPRUCE_LOG);
        w.getBlockAt(BRIDGE_OX - 3, BRIDGE_Y + 2, BRIDGE_OZ + 54).setType(Material.SPRUCE_LEAVES);
        w.getBlockAt(BRIDGE_OX + 3, BRIDGE_Y + 1, BRIDGE_OZ + 54).setType(Material.SPRUCE_LOG);
        w.getBlockAt(BRIDGE_OX + 3, BRIDGE_Y + 2, BRIDGE_OZ + 54).setType(Material.SPRUCE_LEAVES);
    }

    private void checkBridgeEnd() {
        if (bridgeState != State.ACTIVE) return;
        if (bridgeAlive.isEmpty()) {
            finishBridgeMatch(null);
        }
    }

    private void finishBridgeMatch(Player winner) {
        if (bridgeState == State.ENDING) return;
        bridgeState = State.ENDING;
        final int token = ++bridgeToken;
        String wName = winner != null ? winner.getName() : "Никто";
        if (winner != null) {
            hub.recordWin(winner);
            spawnFirework(winner.getLocation(), Color.RED, Color.YELLOW);
            winner.playSound(winner.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
            winner.sendTitle("§6§l★ ГЕРОЙ СОЦТРУДА! ★", "§e«Танцуют все! Путёвка в санаторий твоя!»", 5, 65, 15);
            broadcast(bridgePlayers, "§6§l★ ПОБЕДА! §e" + wName + " §fпокорил Хрустальный Мост! §7«Жить, как говорится, хорошо! А хорошо жить — ещё лучше!»");
        } else {
            broadcast(bridgePlayers, "§c★ Все сорвались! §7«Замуровали, демоны!» Новый забег через 4 сек...");
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (token != bridgeToken) return;
            if (bridgePlayers.isEmpty()) { stopBridge(); return; }
            bridgeState = State.WAITING;
            World w = hub.getOrCreateArenaWorld();
            buildGlassBridgeArena(w);
            for (UUID id : bridgePlayers) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    hub.resetPlayerClean(p, GameMode.ADVENTURE);
                    p.teleport(new Location(w, BRIDGE_OX + 0.5, BRIDGE_Y + 1.5, BRIDGE_OZ - 2.5, 0, 0));
                    giveLobbyItems(p, "bridge");
                }
            }
            checkBridgeStart();
        }, 80L);
    }

    private void stopBridge() {
        bridgeToken++;
        if (bridgeTask != null) { bridgeTask.cancel(); bridgeTask = null; }
        bridgeState = State.IDLE;
        bridgeAlive.clear();
    }

    // =========================================================================
    // 4. 🕵 HIDE & SEEK (Прятки в Зимнем городе world_gifts)
    // =========================================================================

    public void joinHideSeek(Player p) {
        hub.leaveCurrentMode(p);
        hub.setPlayerMode(p.getUniqueId(), MinigamesManager.Mode.HIDE_SEEK);
        World w = getOrCreateGiftWorld();
        if (!hidePlayers.contains(p.getUniqueId())) hidePlayers.add(p.getUniqueId());
        if (hideState == State.ACTIVE || hideState == State.ENDING) {
            hub.resetPlayerClean(p, GameMode.SPECTATOR);
            p.teleport(getGiftSafeSpawn(w).add(0, 12, 0));
            p.sendMessage("§e🕵 Прятки уже идут! Вы наблюдаете — в следующем раунде сыграете автоматически. Меню: §f/games");
            updateHideSeekScoreboards();
            return;
        }
        hub.resetPlayerClean(p, GameMode.ADVENTURE);
        p.teleport(getGiftSafeSpawn(w));
        giveLobbyItems(p, "hideseek");
        updateHideSeekScoreboards();
        p.sendMessage("§e§l🕵 Прятки в Зимнем городе §8| §f25 сек на прятки, затем Искатель с Радар-Компасом ищет всех! Найденные помогают искать!");
        if (hideState == State.IDLE) {
            hideState = State.WAITING;
            hideTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickHideSeek, 20L, 20L);
        }
        checkHideSeekStart();
    }

    public void forceStartHideSeek(Player p) {
        if (!hidePlayers.contains(p.getUniqueId())) joinHideSeek(p);
        if (hideState == State.WAITING || hideState == State.COUNTDOWN) {
            hideState = State.COUNTDOWN;
            hideCountdown = 3;
            broadcast(hidePlayers, "§a⚡ " + p.getName() + " §fзапустил Прятки! Старт через §e3 сек§f!");
        }
    }

    private void checkHideSeekStart() {
        if (hideState != State.WAITING) return;
        int min = hub.getLobbyConfig().getMinPlayers("hideseek");
        if (LobbyConfig.canStart(hidePlayers.size(), min)) {
            hideState = State.COUNTDOWN;
            hideCountdown = 8;
        }
    }

    private void tickHideSeek() {
        if (hidePlayers.isEmpty()) { stopHideSeek(); return; }
        if (hideState == State.WAITING) {
            int min = hub.getLobbyConfig().getMinPlayers("hideseek");
            if (LobbyConfig.canStart(hidePlayers.size(), min)) { checkHideSeekStart(); return; }
            sendActionBar(hidePlayers, LobbyConfig.formatWaitingBar("🕵 Прятки", hidePlayers.size(), min));
            updateHideSeekScoreboards();
            return;
        }
        if (hideState == State.COUNTDOWN) {
            hideCountdown--;
            if (hideCountdown <= 0) startHideSeekMatch();
            else {
                sendActionBar(hidePlayers, "§e🕵 Старт Пряток через §f" + hideCountdown + " сек§e!");
                updateHideSeekScoreboards();
            }
            return;
        }
        if (hideState == State.ACTIVE) {
            if (hidePhaseSec > 0) {
                hidePhaseSec--;
                if (hidePhaseSec == 0) {
                    releaseSeekers();
                } else {
                    for (UUID id : hidePlayers) {
                        Player pl = Bukkit.getPlayer(id);
                        if (pl == null) continue;
                        String msg = hideSeekers.contains(id)
                                ? "§c🕵 Вы Искатель! Выход через §e" + hidePhaseSec + "с §7(пока все прячутся...)"
                                : "§a🏃 Прячьтесь! Искатель выйдет через §e" + hidePhaseSec + "с§a!";
                        pl.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(msg));
                    }
                }
            } else {
                hideTimeLeft--;
                updateSeekerRadars();
                if (hideTimeLeft <= 0) {
                    finishHideSeekMatch(false);
                    return;
                }
            }
            updateHideSeekScoreboards();
        }
    }

    private void startHideSeekMatch() {
        hideState = State.ACTIVE;
        hideHiders.clear();
        hideSeekers.clear();
        hideTauntCd.clear();
        hidePhaseSec = 25;
        hideTimeLeft = 150;

        World w = getOrCreateGiftWorld();
        Location sp = getGiftSafeSpawn(w);

        List<UUID> shuffled = new ArrayList<>(hidePlayers);
        Collections.shuffle(shuffled, rnd);
        int seekerCount = shuffled.size() <= 1 ? 0 : computeInitialSeekerCount(shuffled.size());
        for (int i = 0; i < shuffled.size(); i++) {
            if (i < seekerCount) hideSeekers.add(shuffled.get(i));
            else hideHiders.add(shuffled.get(i));
        }

        for (UUID id : hidePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            hub.resetPlayerClean(p, GameMode.ADVENTURE);
            p.teleport(sp);
            if (hideSeekers.contains(id)) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20 * 26, 0, true, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 * 26, 10, true, false));
                p.sendTitle("§c§l🕵 ВЫ ИСКАТЕЛЬ!", "§7Ждите 25с пока все спрячутся...", 5, 60, 10);
                p.playSound(p.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 0.8f, 1.0f);
            } else {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 25, 1, true, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 20 * 5, 0, true, false));
                p.getInventory().setItem(0, makeItem(Material.FIREWORK_ROCKET, "§e🎆 Дразнилка (Салют)",
                        "§7ПКМ — запустить салют-подсказку", "§aДаёт Скорость II на 5 сек (КД 15с)!"));
                p.sendTitle("§a§l🏃 ПРЯЧЬСЯ!", "§fУ тебя 25 секунд! Спрячься в Зимнем городе!", 5, 50, 10);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.4f);
            }
        }
        broadcast(hidePlayers, "§e§l🕵 Прятки начались! §aПрячущихся: §f" + hideHiders.size() + " §8| §cИскателей: §f" + hideSeekers.size());
        updateHideSeekScoreboards();
    }

    private void releaseSeekers() {
        for (UUID id : hideSeekers) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            p.removePotionEffect(PotionEffectType.BLINDNESS);
            p.removePotionEffect(PotionEffectType.SLOWNESS);
            equipSeeker(p);
            p.sendTitle("§c§l🔍 НАЧИНАЙ ПОИСК!", "§fРадар-компас укажет ближайшего игрока!", 5, 45, 10);
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.2f);
        }
        broadcast(hidePlayers, "§c§l🔍 Искатели вышли на охоту! §fПрячущимся нужно продержаться §e" + hideTimeLeft + " сек§f!");
    }

    private void equipSeeker(Player p) {
        p.getInventory().clear();
        p.getInventory().setItem(0, makeItem(Material.IRON_SWORD, "§c§l🔍 Меч Искателя", "§7Ударь прячущегося, чтобы поймать его!"));
        p.getInventory().setItem(1, makeItem(Material.COMPASS, "§b🧭 Радар-Компас", "§7Указывает на ближайшего прячущегося"));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 200, 0, true, false));
    }

    private void updateSeekerRadars() {
        List<Player> aliveHiders = new ArrayList<>();
        for (UUID hid : hideHiders) {
            Player hp = Bukkit.getPlayer(hid);
            if (hp != null) aliveHiders.add(hp);
        }
        for (UUID sid : hideSeekers) {
            Player sp = Bukkit.getPlayer(sid);
            if (sp == null) continue;
            Player nearest = null;
            double bestDist = Double.MAX_VALUE;
            for (Player hp : aliveHiders) {
                if (!hp.getWorld().equals(sp.getWorld())) continue;
                double d = hp.getLocation().distance(sp.getLocation());
                if (d < bestDist) { bestDist = d; nearest = hp; }
            }
            if (nearest != null) {
                sp.setCompassTarget(nearest.getLocation());
                sp.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(
                        "§b🧭 Радар: " + formatRadarHint(bestDist) + " §8(" + (int) bestDist + "м) §8| §aПрячутся: §f" + aliveHiders.size()));
            }
        }
        for (Player hp : aliveHiders) {
            hp.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(
                    "§a🕵 Ты прячешься! §8| §eОсталось: §f" + hideTimeLeft + "с §8| §cИскателей: §f" + hideSeekers.size()));
        }
    }

    private void updateHideSeekScoreboards() {
        for (UUID id : hidePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            List<String> lines = new ArrayList<>();
            lines.add("§8§m------------------");
            if (hideState == State.ACTIVE) {
                lines.add("§fРоль: " + (hideSeekers.contains(id) ? "§c🕵 Искатель" : "§a🏃 Прячущийся"));
                if (hidePhaseSec > 0) {
                    lines.add("§fПрятки: §e" + hidePhaseSec + "с");
                } else {
                    lines.add("§fОсталось: §e" + hideTimeLeft + "с");
                }
                lines.add("§fСпрятались: §a" + hideHiders.size());
                lines.add("§fИщут: §c" + hideSeekers.size());
            } else {
                lines.add("§fСтатус: §eОжидание");
                lines.add("§fИгроков: §a" + hidePlayers.size() + "§7/§f" + hub.getLobbyConfig().getMinPlayers("hideseek"));
                lines.add("§7Карта: §bЗимний город");
            }
            lines.add("§8§m------------------");
            GameScoreboardManager.show(p, "§e§l🕵 ПРЯТКИ", lines);
        }
    }

    private void checkHideSeekEnd() {
        if (hideState != State.ACTIVE) return;
        if (hideHiders.isEmpty()) {
            finishHideSeekMatch(true);
        } else if (hideSeekers.isEmpty() && hidePlayers.size() >= 2) {
            finishHideSeekMatch(false);
        }
    }

    private void finishHideSeekMatch(boolean seekersWon) {
        if (hideState == State.ENDING) return;
        hideState = State.ENDING;
        final int token = ++hideToken;
        if (seekersWon) {
            broadcast(hidePlayers, "§c§l🏆 ИСКАТЕЛИ ПОБЕДИЛИ! §fВсе прячущиеся были найдены!");
            for (UUID sid : hideSeekers) {
                Player pl = Bukkit.getPlayer(sid);
                if (pl != null) {
                    hub.recordWin(pl);
                    pl.sendTitle("§c§l🏆 ПОБЕДА ИСКАТЕЛЕЙ!", "§eВсе прячущиеся найдены!", 5, 65, 15);
                    pl.playSound(pl.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                    spawnFirework(pl.getLocation(), Color.RED, Color.ORANGE);
                }
            }
        } else {
            broadcast(hidePlayers, "§a§l🏆 ПРЯЧУЩИЕСЯ ПОБЕДИЛИ! §fВыжили: §e" + hideHiders.size() + " §fигроков!");
            for (UUID hid : hideHiders) {
                Player pl = Bukkit.getPlayer(hid);
                if (pl != null) {
                    hub.recordWin(pl);
                    pl.sendTitle("§a§l🏆 ВЫ СПРЯТАЛИСЬ!", "§eИскатели не смогли вас найти!", 5, 65, 15);
                    pl.playSound(pl.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                    spawnFirework(pl.getLocation(), Color.LIME, Color.AQUA);
                }
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (token != hideToken) return;
            if (hidePlayers.isEmpty()) { stopHideSeek(); return; }
            hideState = State.WAITING;
            hideHiders.clear();
            hideSeekers.clear();
            World w = getOrCreateGiftWorld();
            Location sp = getGiftSafeSpawn(w);
            for (UUID id : hidePlayers) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    hub.resetPlayerClean(p, GameMode.ADVENTURE);
                    p.teleport(sp);
                    giveLobbyItems(p, "hideseek");
                }
            }
            checkHideSeekStart();
        }, 90L);
    }

    private void stopHideSeek() {
        hideToken++;
        if (hideTask != null) { hideTask.cancel(); hideTask = null; }
        hideState = State.IDLE;
        hideHiders.clear();
        hideSeekers.clear();
        hideTauntCd.clear();
    }

    // =========================================================================
    // ОБЩИЕ СОБЫТИЯ
    // =========================================================================

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();

        // ПКМ или ЛКМ по ЛЮБОЙ голове-подарку в Gift Heist (и наши, и родные подарки карты!) -> мгновенное очко!
        if (giftState == State.ACTIVE && giftPlayers.contains(id) && event.getClickedBlock() != null) {
            Block cb = event.getClickedBlock();
            if (cb.getType() == Material.PLAYER_HEAD || cb.getType() == Material.PLAYER_WALL_HEAD) {
                event.setCancelled(true);
                long key = pack(cb.getX(), cb.getZ());
                Integer pts = activeGifts.remove(key);
                if (pts != null) {
                    activeGiftY.remove(key);
                } else {
                    // Родной подарок самой карты! Запоминаем его, чтобы восстановить после раунда!
                    Location locKey = cb.getLocation().toBlockLocation();
                    collectedMapHeadsData.putIfAbsent(locKey, cb.getBlockData().clone());
                    if (cb.getState() instanceof Skull sk && sk.getPlayerProfile() != null) {
                        collectedMapHeadsProfile.putIfAbsent(locKey, sk.getPlayerProfile());
                    }
                    pts = 1;
                }
                cb.setType(Material.AIR, false);
                int total = giftScore.getOrDefault(id, 0) + pts;
                giftScore.put(id, total);
                Location effLoc = cb.getLocation().add(0.5, 0.5, 0.5);
                cb.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, effLoc, 12, 0.3, 0.3, 0.3, 0.05);
                cb.getWorld().spawnParticle(Particle.SNOWFLAKE, effLoc, 8, 0.3, 0.3, 0.3, 0.05);
                if (pts == 3) {
                    p.playSound(effLoc, Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.5f);
                    p.sendMessage("§6§l✨ ЗОЛОТОЙ ПОДАРОК! §e+3 очка §7(Всего: §f" + total + "§7)");
                } else if (pts == 2) {
                    p.playSound(effLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.6f);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1, true, false));
                    p.sendMessage("§b❄ Ледяной подарок! §a+2 очка §b+ Ускорение! §7(Всего: §f" + total + "§7)");
                } else {
                    p.playSound(effLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.2f);
                    p.sendMessage("§c🎁 Подарок найден! §a+1 очко §7(Всего: §f" + total + "§7)");
                }
                updateGiftScoreboards();
                return;
            }
        }

        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta()) return;
        Material m = item.getType();

        // Лобби-кнопки
        String gameKey = null;
        if (gravPlayers.contains(id) && (gravState == State.WAITING || gravState == State.COUNTDOWN)) gameKey = "gravity";
        else if (giftPlayers.contains(id) && (giftState == State.WAITING || giftState == State.COUNTDOWN)) gameKey = "gifts";
        else if (bridgePlayers.contains(id) && (bridgeState == State.WAITING || bridgeState == State.COUNTDOWN)) gameKey = "bridge";
        else if (hidePlayers.contains(id) && (hideState == State.WAITING || hideState == State.COUNTDOWN)) gameKey = "hideseek";

        if (gameKey != null) {
            if (m == Material.COMPARATOR) {
                event.setCancelled(true);
                int next = hub.getLobbyConfig().cycleMinPlayers(gameKey);
                List<UUID> list = switch (gameKey) {
                    case "gravity" -> gravPlayers;
                    case "gifts" -> giftPlayers;
                    case "hideseek" -> hidePlayers;
                    default -> bridgePlayers;
                };
                broadcast(list, "§b⚙ Минимум игроков для старта: §e" + next);
                for (UUID pid : list) {
                    Player pl = Bukkit.getPlayer(pid);
                    if (pl != null) giveLobbyItems(pl, gameKey);
                }
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                if (gameKey.equals("gravity")) checkGravityStart();
                else if (gameKey.equals("gifts")) checkGiftStart();
                else if (gameKey.equals("hideseek")) checkHideSeekStart();
                else checkBridgeStart();
            } else if (m == Material.EMERALD) {
                event.setCancelled(true);
                if (gameKey.equals("gravity")) forceStartGravity(p);
                else if (gameKey.equals("gifts")) forceStartGiftHeist(p);
                else if (gameKey.equals("hideseek")) forceStartHideSeek(p);
                else forceStartGlassBridge(p);
            } else if (m == Material.COMPASS) {
                event.setCancelled(true);
                hub.openGamesMenu(p);
            }
            return;
        }

        // Дразнилка-фейерверк у Прячущихся в Hide & Seek
        if (hideState == State.ACTIVE && hideHiders.contains(id) && m == Material.FIREWORK_ROCKET
                && (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK)) {
            event.setCancelled(true);
            long now = System.currentTimeMillis();
            if (now - hideTauntCd.getOrDefault(id, 0L) < 15_000L) {
                p.sendMessage("§7Дразнилка перезаряжается...");
                return;
            }
            hideTauntCd.put(id, now);
            spawnFirework(p.getLocation().add(0, 1.5, 0), Color.YELLOW, Color.AQUA);
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1, true, false));
            broadcast(hidePlayers, "§e🎆 Кто-то из прячущихся запустил салют-дразнилку!");
            return;
        }

        // Активные предметы Gravity Swap
        if (gravState == State.ACTIVE && gravAlive.contains(id)) {
            if (m == Material.BLAZE_ROD && (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK)) {
                event.setCancelled(true);
                long now = System.currentTimeMillis();
                if (now - gravPulseCd.getOrDefault(id, 0L) < 3000L) return;
                gravPulseCd.put(id, now);
                double mult = gravCurrentEvent == GravityEvent.TURBO_KB ? 2.0 : 1.25;
                p.getWorld().spawnParticle(Particle.SONIC_BOOM, p.getLocation().add(0, 1, 0), 1);
                p.playSound(p.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 0.5f, 1.6f);
                Location ploc = p.getLocation();
                for (UUID otherId : gravAlive) {
                    if (otherId.equals(id)) continue;
                    Player other = Bukkit.getPlayer(otherId);
                    if (other != null && other.getWorld().equals(ploc.getWorld())
                            && other.getLocation().distanceSquared(ploc) <= 36.0) {
                        Location oloc = other.getLocation();
                        Vector kb = safeKnockbackVector(ploc.getX(), ploc.getY(), ploc.getZ(),
                                oloc.getX(), oloc.getY(), oloc.getZ(), mult);
                        other.setVelocity(kb);
                    }
                }
            } else if (m == Material.FISHING_ROD && (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK)) {
                event.setCancelled(true);
                int left = gravHooks.getOrDefault(id, 0);
                if (left <= 0) {
                    p.sendMessage("§cЗаряды Грави-Рывка закончились!");
                    return;
                }
                gravHooks.put(id, left - 1);
                Vector v = p.getLocation().getDirection().normalize().multiply(1.25).setY(0.75);
                p.setVelocity(v);
                p.playSound(p.getLocation(), Sound.ENTITY_BREEZE_JUMP, 0.9f, 1.2f);
            }
        }

        // Толчок соседа и Сгущёнка СССР в Glass Bridge
        if (bridgeState == State.ACTIVE && bridgeAlive.contains(id)) {
            if (m == Material.FEATHER) {
                event.setCancelled(true);
                long now = System.currentTimeMillis();
                if (now - bridgeShoveCd.getOrDefault(id, 0L) < 5000L) return;
                for (UUID otherId : bridgeAlive) {
                    if (otherId.equals(id)) continue;
                    Player other = Bukkit.getPlayer(otherId);
                    if (other != null && other.getLocation().distanceSquared(p.getLocation()) <= 9.0) {
                        bridgeShoveCd.put(id, now);
                        Vector kb = p.getLocation().getDirection().normalize().multiply(0.95).setY(0.32);
                        other.setVelocity(kb);
                        p.playSound(p.getLocation(), Sound.ENTITY_BREEZE_WIND_BURST, 0.8f, 1.2f);
                        broadcast(bridgePlayers, "§e💨 «Вас тут не стояло!» §f" + p.getName() + " §7толкнул §f" + other.getName() + " §7в очереди!");
                        break;
                    }
                }
            } else if (m == Material.HONEY_BOTTLE) {
                event.setCancelled(true);
                item.setAmount(item.getAmount() - 1);
                p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 80, 2, true, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1, true, false));
                p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1.0f, 1.3f);
                p.sendMessage("§6🥫 Сгущёнка СССР пошла! §e«Закусывать надо!» §aПрыгучесть III + Скорость II на 4 сек!");
            }
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        Location to = event.getTo();
        if (to == null) return;

        // Gravity Swap падение в бездну
        if (gravState == State.ACTIVE && gravAlive.contains(id) && to.getY() < GRAV_Y - 12) {
            gravAlive.remove(id);
            p.setGameMode(GameMode.SPECTATOR);
            p.teleport(new Location(p.getWorld(), GRAV_OX + 0.5, GRAV_Y + 8, GRAV_OZ + 0.5));
            broadcast(gravPlayers, "§c☠ " + p.getName() + " §7улетел в космос!");
            checkGravityEnd();
            return;
        }

        // Gift Heist: подарки собираются по ПКМ/ЛКМ (без переноса)
        if (giftState == State.ACTIVE && giftPlayers.contains(id)) {
            return;
        }

        // Glass Bridge проверка стекла и финиша
        if (bridgeState == State.ACTIVE && bridgeAlive.contains(id)) {
            if (to.getY() < BRIDGE_Y - 10) {
                bridgeAlive.remove(id);
                p.setGameMode(GameMode.SPECTATOR);
                p.teleport(new Location(p.getWorld(), BRIDGE_OX + 0.5, BRIDGE_Y + 8, BRIDGE_OZ + 20));
                String meme = String.format(SOVIET_FALL_MEMES[rnd.nextInt(SOVIET_FALL_MEMES.length)], p.getName());
                broadcast(bridgePlayers, meme);
                checkBridgeEnd();
                return;
            }
            if (to.getBlockZ() >= BRIDGE_OZ + 50) {
                finishBridgeMatch(p);
                return;
            }
            for (double[] off : MinigamesManager.collectFootBlockOffsets()) {
                Block under = to.clone().add(off[0], -0.3, off[1]).getBlock();
                if (under.getType() == Material.LIGHT_BLUE_STAINED_GLASS) {
                    int row = glassBridgeRow(under.getZ());
                    if (row >= 0) {
                        boolean isLeft = under.getX() < BRIDGE_OX;
                        boolean isSafe = (isLeft == bridgeLeftSafe[row]);
                        if (!isSafe) {
                            breakGlassTile(to.getWorld(), row, isLeft);
                            break;
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    public void onSnowballHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Snowball sb)) return;
        if (!(sb.getShooter() instanceof Player p)) return;
        if (bridgeState != State.ACTIVE || !bridgeAlive.contains(p.getUniqueId())) return;
        Block hit = event.getHitBlock();
        if (hit == null || hit.getType() != Material.LIGHT_BLUE_STAINED_GLASS) return;
        int row = glassBridgeRow(hit.getZ());
        if (row >= 0 && row < bridgeLeftSafe.length) {
            boolean isLeft = hit.getX() < BRIDGE_OX;
            if (isLeft != bridgeLeftSafe[row]) {
                breakGlassTile(hit.getWorld(), row, isLeft);
                p.sendMessage("§c🔨 БРАК! Нарушение ГОСТа! Хрупкое стекло разбилось!");
            } else {
                p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.4f, 1.8f);
                p.sendMessage("§a★ СДЕЛАНО В СССР! Стекло крепкое, выдержит даже танк!");
            }
        }
    }

    @EventHandler
    public void onHideSeekTag(EntityDamageByEntityEvent event) {
        if (hideState != State.ACTIVE || hidePhaseSec > 0) return;
        if (!(event.getEntity() instanceof Player victim) || !(event.getDamager() instanceof Player attacker)) return;
        UUID vid = victim.getUniqueId();
        UUID aid = attacker.getUniqueId();
        if (!hidePlayers.contains(vid) || !hidePlayers.contains(aid)) return;
        event.setCancelled(true);
        if (hideSeekers.contains(aid) && hideHiders.remove(vid)) {
            hideSeekers.add(vid);
            equipSeeker(victim);
            victim.sendTitle("§c§l🕵 ТЕБЯ НАШЛИ!", "§eТеперь ты Искатель — помогай искать!", 5, 50, 10);
            victim.playSound(victim.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.5f, 1.5f);
            attacker.playSound(attacker.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.4f);
            broadcast(hidePlayers, "§c🕵 §e" + attacker.getName() + " §fнашёл §a" + victim.getName()
                    + "§f! §7(Прячутся: §a" + hideHiders.size() + "§7)");
            updateHideSeekScoreboards();
            checkHideSeekEnd();
        }
    }

    private void breakGlassTile(World w, int row, boolean isLeft) {
        int rz = BRIDGE_OZ + 2 + row * 3;
        int x1 = isLeft ? BRIDGE_OX - 2 : BRIDGE_OX + 1;
        for (int dx = 0; dx <= 1; dx++) {
            for (int dz = 0; dz <= 1; dz++) {
                w.getBlockAt(x1 + dx, BRIDGE_Y, rz + dz).setType(Material.AIR);
            }
        }
        w.playSound(new Location(w, x1 + 0.5, BRIDGE_Y, rz + 0.5), Sound.BLOCK_GLASS_BREAK, 1.0f, 1.0f);
    }

    private void giveLobbyItems(Player p, String gameKey) {
        p.getInventory().clear();
        int min = hub.getLobbyConfig().getMinPlayers(gameKey);
        p.getInventory().setItem(4, makeItem(Material.COMPARATOR, "§b⚙ Игроков для старта: §e" + min, "§7ПКМ — изменить (1/2/3/4/6/8)"));
        p.getInventory().setItem(7, makeItem(Material.EMERALD, "§a⚡ Старт сейчас!", "§7ПКМ — запустить раунд сразу"));
        p.getInventory().setItem(8, makeItem(Material.COMPASS, "§6🎮 Меню всех игр (/games)", "§7ПКМ — выбрать другую игру"));
    }

    private static long pack(int x, int z) {
        return (((long) x) << 32) | (z & 0xffffffffL);
    }

    private static void broadcast(List<UUID> list, String msg) {
        for (UUID id : list) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.sendMessage(msg);
        }
    }

    private static void sendActionBar(List<UUID> list, String msg) {
        for (UUID id : list) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(msg));
        }
    }

    private static ItemStack makeItem(Material mat, String name, String... lore) {
        ItemStack is = new ItemStack(mat);
        ItemMeta meta = is.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(Arrays.asList(lore));
            is.setItemMeta(meta);
        }
        return is;
    }

    private static void spawnFirework(Location loc, Color c1, Color c2) {
        Firework fw = loc.getWorld().spawn(loc, Firework.class);
        FireworkMeta fm = fw.getFireworkMeta();
        fm.addEffect(FireworkEffect.builder().withColor(c1, c2).with(FireworkEffect.Type.BALL_LARGE).trail(true).build());
        fm.setPower(1);
        fw.setFireworkMeta(fm);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        UUID id = p.getUniqueId();
        if (gravPlayers.contains(id) || bridgePlayers.contains(id)) {
            if (event.getCause() == EntityDamageEvent.DamageCause.FALL || event.getCause() == EntityDamageEvent.DamageCause.SUFFOCATION) {
                event.setCancelled(true);
            } else if (event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
                event.setDamage(0.01);
                p.setHealth(20.0);
            }
        } else if (giftPlayers.contains(id) || hidePlayers.contains(id)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        leaveAll(event.getPlayer());
    }
}
