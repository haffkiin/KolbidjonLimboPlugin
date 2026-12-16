package com.novisvet.limbo;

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
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * 🍪 Новогодняя Печенька (Cookie Milk):
 * Уютная новогодняя комната с ёлкой, гирляндами и гигантской 3D-печенькой в центре.
 * Пацаны встают в кабинки с рычагами и работают рукой над рычагом, набирая 100% Молочного Заряда!
 * - Случайный ивент «🎅 Дед Мороз смотрит — ЗАМРИ!»: дёрнешь рычаг во время заморозки -> -20%!
 * - Случайный бафф «☕ Горячее какао»: x2 прогресс на 3 секунды!
 * - При 100% в центр печеньки летит струя белого молока и появляется белая глазурь, игрок спасён!
 * - Кто последний останется — становится ПОЕДАТЕЛЕМ ПЕЧЕНЬКИ и ест её в центре арены!
 */
public class CookieMilkGame implements Listener {

    public static final int OX = -390;
    public static final int OZ = -633;
    private int centerY = 71;
    private World cookieWorld;

    private enum State { IDLE, WAITING, COUNTDOWN, ACTIVE, ENDING }

    private final KolbidjonLimboPlugin plugin;
    private final MinigamesManager hub;
    private final Random rnd = new Random();

    private State state = State.IDLE;
    private boolean arenaBuilt = false;
    private int matchToken = 0;
    private final List<Location> cachedBoothSpawns = new ArrayList<>();
    private final List<UUID> participants = new ArrayList<>();
    private final List<UUID> finishedOrder = new ArrayList<>();
    private final Map<UUID, Integer> progress = new HashMap<>();
    private final Map<UUID, Long> lastPullMs = new HashMap<>();
    private final Map<UUID, Location> playerBoothLoc = new HashMap<>();

    private boolean santaFreeze = false;
    private boolean cocoaBuff = false;
    private int eventTimer = 0;
    private int countdown = 0;
    private int elapsedSec = 0;
    private BukkitTask tickTask;

    public CookieMilkGame(KolbidjonLimboPlugin plugin, MinigamesManager hub) {
        this.plugin = plugin;
        this.hub = hub;
    }

    // --- Чистые тестируемые методы ---

    public static int applyPull(int currentProgress, boolean cocoaActive, boolean santaFreezeActive) {
        if (santaFreezeActive) {
            return Math.max(0, currentProgress - 20);
        }
        int gain = cocoaActive ? 10 : 5;
        return Math.min(100, currentProgress + gain);
    }

    public static int[][] computeBoothOffsets(int count, int radius) {
        int[][] res = new int[count][2];
        for (int i = 0; i < count; i++) {
            double angle = (2.0 * Math.PI * i) / count;
            res[i][0] = (int) Math.round(Math.cos(angle) * radius);
            res[i][1] = (int) Math.round(Math.sin(angle) * radius);
        }
        return res;
    }

    public static UUID findCookieEater(List<UUID> allParticipants, List<UUID> finished) {
        if (allParticipants == null || allParticipants.isEmpty()) return null;
        if (allParticipants.size() == 1) {
            return finished.contains(allParticipants.get(0)) ? null : allParticipants.get(0);
        }
        List<UUID> remaining = new ArrayList<>();
        for (UUID id : allParticipants) {
            if (!finished.contains(id)) remaining.add(id);
        }
        if (remaining.size() == 1) {
            return remaining.get(0);
        }
        return null;
    }

    // --- Управление игрой ---

    public boolean isParticipant(UUID id) {
        return participants.contains(id);
    }

    public boolean isActiveMatch() {
        return state == State.ACTIVE;
    }

    public int getParticipantCount() {
        return participants.size();
    }

    private World getOrCreateCookieWorld() {
        if (cookieWorld != null) return cookieWorld;
        cookieWorld = Bukkit.getWorld("world_cookie");
        if (cookieWorld == null) {
            WorldCreator wc = new WorldCreator("world_cookie");
            wc.generateStructures(false);
            cookieWorld = wc.createWorld();
        }
        if (cookieWorld != null) {
            cookieWorld.setKeepSpawnInMemory(false);
            cookieWorld.setAutoSave(false);
            hub.configureNoMobsWorld(cookieWorld);
            try { cookieWorld.setTime(12600L); } catch (Throwable ignored) {}
            return cookieWorld;
        }
        return hub.getOrCreateArenaWorld();
    }

    public void join(Player p) {
        hub.leaveCurrentMode(p);
        hub.setPlayerMode(p.getUniqueId(), MinigamesManager.Mode.COOKIE_MILK);
        World w = getOrCreateCookieWorld();
        if (!arenaBuilt) {
            buildArena(w);
            arenaBuilt = true;
        }
        if (!participants.contains(p.getUniqueId())) {
            participants.add(p.getUniqueId());
        }
        int lobY = Math.max(centerY, w.getHighestBlockYAt(OX, OZ - 10));
        if (state == State.ACTIVE || state == State.ENDING) {
            hub.resetPlayerClean(p, GameMode.SPECTATOR);
            p.teleport(new Location(w, OX + 0.5, centerY + 6.0, OZ - 8.5, 0, 35));
            p.sendMessage("§e🍪 Раунд Новогодней Печеньки уже идёт! Вы наблюдаете — в следующем раунде сыграете автоматически. Меню: §f/games");
            updateScoreboards();
            return;
        }
        hub.resetPlayerClean(p, GameMode.ADVENTURE);
        p.teleport(new Location(w, OX + 0.5, lobY + 1.2, OZ - 10.5, 0, 10));
        giveLobbyItems(p);
        p.sendMessage("§6§l🍪 Новогодняя Печенька §8| §fДобро пожаловать в Пряничную Деревню! Быстро дёргай рычаг, чтобы выстрелить вкусным молоком на печеньку! Кто последний — тот её ест!");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);

        if (state == State.IDLE) {
            state = State.WAITING;
            startTickLoop();
        }
        checkStartCondition();
    }

    public void leave(Player p) {
        UUID id = p.getUniqueId();
        if (!participants.remove(id)) return;
        finishedOrder.remove(id);
        progress.remove(id);
        lastPullMs.remove(id);
        playerBoothLoc.remove(id);
        if (participants.isEmpty()) {
            stopAndReset();
        } else if (state == State.ACTIVE) {
            checkEndCondition();
        }
    }

    public void forceStart(Player requester) {
        if (!participants.contains(requester.getUniqueId())) {
            join(requester);
        }
        if (state == State.WAITING || state == State.COUNTDOWN) {
            countdown = 3;
            state = State.COUNTDOWN;
            broadcast("§a⚡ " + requester.getName() + " §fзапустил Новогоднюю Печеньку! Старт через §e3 сек§f!");
        }
    }

    private void checkStartCondition() {
        if (state != State.WAITING) return;
        int min = hub.getLobbyConfig().getMinPlayers("cookie");
        if (LobbyConfig.canStart(participants.size(), min)) {
            state = State.COUNTDOWN;
            countdown = 8;
            broadcast("§a✔ Собралось §e" + participants.size() + "/" + min + " §aигроков! Старт через §e" + countdown + " сек§a!");
        }
    }

    private void startTickLoop() {
        if (tickTask != null) tickTask.cancel();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSecond, 20L, 20L);
    }

    private void tickSecond() {
        if (participants.isEmpty()) {
            stopAndReset();
            return;
        }
        if (state == State.WAITING) {
            int min = hub.getLobbyConfig().getMinPlayers("cookie");
            if (LobbyConfig.canStart(participants.size(), min)) {
                checkStartCondition();
                return;
            }
            String bar = LobbyConfig.formatWaitingBar("🍪 Новогодняя Печенька", participants.size(), min);
            sendActionBarAll(bar);
            updateScoreboards();
            return;
        }
        if (state == State.COUNTDOWN) {
            countdown--;
            if (countdown <= 0) {
                startMatch();
            } else {
                sendActionBarAll("§e🍪 Старт Новогодней Печеньки через §c" + countdown + " сек§e!");
                updateScoreboards();
                if (countdown <= 3) {
                    for (UUID id : participants) {
                        Player p = Bukkit.getPlayer(id);
                        if (p != null) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.0f + (3 - countdown) * 0.2f);
                    }
                }
            }
            return;
        }
        if (state == State.ACTIVE) {
            elapsedSec++;
            eventTimer--;
            if (eventTimer <= 0) {
                if (santaFreeze || cocoaBuff) {
                    santaFreeze = false;
                    cocoaBuff = false;
                    eventTimer = 5 + rnd.nextInt(4);
                    broadcast("§a▶ Можно снова работать рукой над рычагом!");
                } else {
                    if (rnd.nextBoolean()) {
                        santaFreeze = true;
                        eventTimer = 2;
                        for (UUID id : participants) {
                            Player p = Bukkit.getPlayer(id);
                            if (p != null && !finishedOrder.contains(id)) {
                                p.sendTitle("§c§l🎅 ДЕД МОРОЗ СМОТРИТ!", "§eНЕ ТРОГАЙ РЫЧАГ! (-20%)", 2, 35, 5);
                                p.playSound(p.getLocation(), Sound.ENTITY_ELDER_GUARDIAN_CURSE, 0.6f, 1.4f);
                            }
                        }
                    } else {
                        cocoaBuff = true;
                        eventTimer = 3;
                        for (UUID id : participants) {
                            Player p = Bukkit.getPlayer(id);
                            if (p != null && !finishedOrder.contains(id)) {
                                p.sendTitle("§6§l☕ ГОРЯЧЕЕ КАКАО!", "§aДвойная скорость x2 на 3 сек!", 2, 40, 5);
                                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.5f);
                            }
                        }
                    }
                }
            }
            // В соло-режиме таймер 25 сек
            if (participants.size() == 1 && elapsedSec >= 25) {
                finishMatch(participants.get(0));
                return;
            }
            updateActiveActionBars();
            updateScoreboards();
        }
    }

    private void updateScoreboards() {
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            List<String> lines = new ArrayList<>();
            lines.add("§8§m------------------");
            if (state == State.ACTIVE) {
                int pct = progress.getOrDefault(id, 0);
                lines.add("§f🥛 Твой заряд: §e" + pct + "%");
                lines.add("§fСпаслось: §a" + finishedOrder.size() + "§7/§f" + participants.size());
                if (santaFreeze) lines.add("§c§l🎅 ЗАМРИ! НЕ ТРОГАЙ!");
                else if (cocoaBuff) lines.add("§6§l☕ КАКАО x2!");
                else lines.add("§a▶ Работай рычагом!");
            } else {
                lines.add("§fСтатус: §eОжидание");
                lines.add("§fИгроков: §a" + participants.size() + "§7/§f" + hub.getLobbyConfig().getMinPlayers("cookie"));
            }
            lines.add("§8§m------------------");
            GameScoreboardManager.show(p, "§6§l🍪 ПЕЧЕНЬКА", lines);
        }
    }

    private void startMatch() {
        state = State.ACTIVE;
        elapsedSec = 0;
        santaFreeze = false;
        cocoaBuff = false;
        eventTimer = 6;
        finishedOrder.clear();
        progress.clear();
        lastPullMs.clear();
        playerBoothLoc.clear();

        World w = getOrCreateCookieWorld();
        resetCookieFrosting(w);
        int[][] booths = computeBoothOffsets(Math.max(8, participants.size()), 7);

        for (int i = 0; i < participants.size(); i++) {
            UUID id = participants.get(i);
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            progress.put(id, 0);
            Location loc;
            if (!cachedBoothSpawns.isEmpty()) {
                loc = cachedBoothSpawns.get(i % cachedBoothSpawns.size()).clone();
            } else {
                int bx = OX + booths[i % booths.length][0];
                int bz = OZ + booths[i % booths.length][1];
                loc = new Location(w, bx + 0.5, centerY + 1.1, bz + 0.5);
                Vector dir = new Location(w, OX + 0.5, centerY + 1.5, OZ + 0.5).toVector().subtract(loc.toVector());
                loc.setDirection(dir);
            }
            playerBoothLoc.put(id, loc);

            hub.resetPlayerClean(p, GameMode.ADVENTURE);
            p.teleport(loc);
            p.getInventory().setItem(0, makeItem(Material.MILK_BUCKET, "§f§l🥛 Работать рукой (ПКМ / Рычаг)",
                    "§7Жми ПКМ по рычагу или этим ведром!", "§eНабери 100%, чтобы не есть печеньку!"));
            p.sendTitle("§6§l🍪 ПЕЧЕНЬКА НАЧАЛАСЬ!", "§fБыстро дёргай рычаг! Кто последний — тот ест!", 5, 45, 10);
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.6f);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        if (!participants.contains(id)) return;

        // Лобби-предметы
        if (state == State.WAITING || state == State.COUNTDOWN) {
            ItemStack item = event.getItem();
            if (item == null || !item.hasItemMeta()) return;
            Material m = item.getType();
            if (m == Material.COMPARATOR) {
                event.setCancelled(true);
                int next = hub.getLobbyConfig().cycleMinPlayers("cookie");
                broadcast("§b⚙ Новогодняя Печенька: §fминимум игроков теперь §e" + next);
                for (UUID pid : participants) {
                    Player pl = Bukkit.getPlayer(pid);
                    if (pl != null) giveLobbyItems(pl);
                }
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                checkStartCondition();
            } else if (m == Material.EMERALD) {
                event.setCancelled(true);
                forceStart(p);
            } else if (m == Material.COMPASS) {
                event.setCancelled(true);
                hub.openGamesMenu(p);
            }
            return;
        }

        if (state != State.ACTIVE) return;
        if (finishedOrder.contains(id)) return;

        Action act = event.getAction();
        boolean clickedLever = event.getClickedBlock() != null && event.getClickedBlock().getType() == Material.LEVER;
        boolean clickedMilk = event.getItem() != null && event.getItem().getType() == Material.MILK_BUCKET
                && (act == Action.RIGHT_CLICK_AIR || act == Action.RIGHT_CLICK_BLOCK || act == Action.LEFT_CLICK_AIR || act == Action.LEFT_CLICK_BLOCK);

        if (!clickedLever && !clickedMilk) return;
        event.setCancelled(true);

        long now = System.currentTimeMillis();
        long prev = lastPullMs.getOrDefault(id, 0L);
        if (now - prev < 110L) return; // анти-автокликер (макс ~9 кликов/сек)
        lastPullMs.put(id, now);

        int cur = progress.getOrDefault(id, 0);
        int next = applyPull(cur, cocoaBuff, santaFreeze);
        progress.put(id, next);

        if (santaFreeze) {
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.9f, 0.8f);
            p.sendMessage("§c🎅 Дед Мороз заметил! Прогресс сброшен до §e" + next + "%§c!");
        } else {
            p.playSound(p.getLocation(), Sound.BLOCK_LEVER_CLICK, 0.8f, 0.8f + (next / 100.0f));
            p.getWorld().spawnParticle(Particle.CLOUD, p.getEyeLocation().add(p.getLocation().getDirection().multiply(0.8)), 3, 0.1, 0.1, 0.1, 0.02);
        }

        if (next >= 100) {
            onPlayerFinished(p);
        } else {
            updatePlayerActionBar(p, next);
        }
    }

    private void onPlayerFinished(Player p) {
        UUID id = p.getUniqueId();
        finishedOrder.add(id);
        int place = finishedOrder.size();
        World w = p.getWorld();

        // Красивая струя молока к центральной печеньке!
        Location start = p.getEyeLocation();
        Location target = new Location(w, OX + 0.5, centerY + 1.5, OZ + 0.5);
        Vector step = target.toVector().subtract(start.toVector()).multiply(1.0 / 20.0);
        Location cur = start.clone();
        for (int i = 0; i <= 20; i++) {
            w.spawnParticle(Particle.SNOWFLAKE, cur, 4, 0.12, 0.12, 0.12, 0.01);
            w.spawnParticle(Particle.CLOUD, cur, 2, 0.08, 0.08, 0.08, 0.01);
            cur.add(step);
        }
        // Белая глазурь на печеньке
        int rx = OX + rnd.nextInt(5) - 2;
        int rz = OZ + rnd.nextInt(5) - 2;
        w.getBlockAt(rx, centerY + 2, rz).setType(Material.SNOW);

        p.playSound(p.getLocation(), Sound.ENTITY_SPLASH_POTION_BREAK, 1.0f, 1.2f);
        p.sendTitle("§a§l🥛 ВЫСТРЕЛИЛ! (#" + place + ")", "§fТы спасён от поедания печеньки!", 5, 45, 10);
        broadcast("§f🥛 §a" + p.getName() + " §fвыстрелил вкусным молоком на печеньку (§e#" + place + "§f)!");

        checkEndCondition();
    }

    private void checkEndCondition() {
        if (state != State.ACTIVE) return;
        if (participants.size() == 1) {
            if (finishedOrder.contains(participants.get(0))) {
                finishMatch(null);
            }
            return;
        }
        UUID eater = findCookieEater(participants, finishedOrder);
        if (eater != null) {
            finishMatch(eater);
        }
    }

    private void finishMatch(UUID eaterId) {
        if (state == State.ENDING) return;
        state = State.ENDING;
        final int token = ++matchToken;
        World w = getOrCreateCookieWorld();

        if (eaterId != null) {
            Player eater = Bukkit.getPlayer(eaterId);
            String eaterName = eater != null ? eater.getName() : "Игрок";
            broadcast("§6§l🍪 ФИНАЛ! §c§l" + eaterName + " §fоказался последним и §eЕСТ НОВОГОДНЮЮ ПЕЧЕНЬКУ!");
            if (!finishedOrder.isEmpty()) {
                Player firstWinner = Bukkit.getPlayer(finishedOrder.get(0));
                if (firstWinner != null) hub.recordWin(firstWinner);
            }
            if (eater != null) {
                eater.teleport(new Location(w, OX + 0.5, centerY + 2.5, OZ + 0.5));
                eater.getInventory().setItem(0, makeItem(Material.COOKIE, "§6§l🍪 Молочная Новогодняя Печенька", "§fВкусная, свежая, с глазурью!"));
                eater.sendTitle("§c§l🍪 ТЫ ЕШЬ ПЕЧЕНЬКУ!", "§fПриятного новогоднего аппетита!", 5, 70, 15);
                eater.playSound(eater.getLocation(), Sound.ENTITY_GENERIC_EAT, 1.2f, 0.9f);
                eater.playSound(eater.getLocation(), Sound.ENTITY_PLAYER_BURP, 1.0f, 1.0f);
                eater.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 60, 0));
            }
            spawnFirework(new Location(w, OX + 0.5, centerY + 4.0, OZ + 0.5), Color.WHITE, Color.ORANGE);
        } else {
            if (!finishedOrder.isEmpty()) {
                Player soloWin = Bukkit.getPlayer(finishedOrder.get(0));
                if (soloWin != null) hub.recordWin(soloWin);
            }
            broadcast("§a§l🎉 ПОБЕДА! §fТы успел залить печеньку молоком за §e" + elapsedSec + " сек§f!");
            spawnFirework(new Location(w, OX + 0.5, centerY + 4.0, OZ + 0.5), Color.LIME, Color.WHITE);
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (token != matchToken) return;
            if (participants.isEmpty()) {
                stopAndReset();
                return;
            }
            state = State.WAITING;
            int lobY = Math.max(centerY, w.getHighestBlockYAt(OX, OZ - 10));
            for (UUID id : participants) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    hub.resetPlayerClean(p, GameMode.ADVENTURE);
                    p.teleport(new Location(w, OX + 0.5, lobY + 1.2, OZ - 10.5, 0, 10));
                    giveLobbyItems(p);
                }
            }
            checkStartCondition();
        }, 100L);
    }

    private void updateActiveActionBars() {
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            if (finishedOrder.contains(id)) {
                p.spigot().sendMessage(ChatMessageType.ACTION_BAR,
                        new TextComponent("§a✔ Ты уже выстрелил! Наблюдай, кто будет есть печеньку..."));
            } else {
                updatePlayerActionBar(p, progress.getOrDefault(id, 0));
            }
        }
    }

    private void updatePlayerActionBar(Player p, int pct) {
        int bars = pct / 5;
        StringBuilder sb = new StringBuilder("§f🥛 Заряд: §b[");
        for (int i = 0; i < 20; i++) {
            sb.append(i < bars ? "§f█" : "§8░");
        }
        sb.append("§b] §e").append(pct).append("%");
        if (santaFreeze) sb.append(" §c§l| 🎅 ЗАМРИ!");
        else if (cocoaBuff) sb.append(" §6§l| ☕ x2!");
        p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(sb.toString()));
    }

    private void giveLobbyItems(Player p) {
        p.getInventory().clear();
        int min = hub.getLobbyConfig().getMinPlayers("cookie");
        p.getInventory().setItem(4, makeItem(Material.COMPARATOR, "§b⚙ Игроков для старта: §e" + min, "§7ПКМ — изменить (1/2/3/4/6/8)"));
        p.getInventory().setItem(7, makeItem(Material.EMERALD, "§a⚡ Старт сейчас!", "§7ПКМ — запустить раунд сразу"));
        p.getInventory().setItem(8, makeItem(Material.COMPASS, "§6🎮 Меню всех игр (/games)", "§7ПКМ — выбрать другую игру"));
    }

    private void buildArena(World w) {
        // Ставим гигантскую 3D-печеньку и 8 кабинок с рычагами прямо на площади Пряничной Деревни!
        centerY = Math.max(60, w.getHighestBlockYAt(OX, OZ));
        // Кварцевая тарелка + объёмная 3D-печенька в центре (радиус 3.3)
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                double d = Math.hypot(dx, dz);
                if (d <= 4.1 && d > 3.3) {
                    w.getBlockAt(OX + dx, centerY + 1, OZ + dz).setType(Material.SMOOTH_QUARTZ_SLAB);
                } else if (d <= 3.3) {
                    boolean chip = ((dx * 7 + dz * 13) & 3) == 0;
                    w.getBlockAt(OX + dx, centerY + 1, OZ + dz).setType(chip ? Material.DARK_OAK_PLANKS : Material.YELLOW_TERRACOTTA);
                }
            }
        }
        // 8 золотых позиций с рычагами вокруг печеньки (кэшируем точные координаты, чтобы игроки не спавнились на крышах)
        cachedBoothSpawns.clear();
        int[][] booths = computeBoothOffsets(8, 7);
        for (int[] b : booths) {
            int bx = OX + b[0];
            int bz = OZ + b[1];
            int by = findSurfaceNear(w, bx, bz, centerY);
            w.getBlockAt(bx, by, bz).setType(Material.GOLD_BLOCK, false);
            w.getBlockAt(bx, by + 1, bz).setType(Material.AIR, false);
            w.getBlockAt(bx, by + 2, bz).setType(Material.AIR, false);
            Location boothLoc = new Location(w, bx + 0.5, by + 1.1, bz + 0.5);
            Vector dir = new Location(w, OX + 0.5, centerY + 1.5, OZ + 0.5).toVector().subtract(boothLoc.toVector());
            boothLoc.setDirection(dir);
            cachedBoothSpawns.add(boothLoc);

            int lx = OX + (int) Math.round(b[0] * 0.72);
            int lz = OZ + (int) Math.round(b[1] * 0.72);
            int ly = findSurfaceNear(w, lx, lz, centerY);
            w.getBlockAt(lx, ly + 1, lz).setType(Material.QUARTZ_PILLAR, false);
            w.getBlockAt(lx, ly + 2, lz).setType(Material.LEVER, false);
        }
    }

    private static int findSurfaceNear(World w, int x, int z, int refY) {
        for (int y = refY + 3; y >= refY - 4; y--) {
            if (w.getBlockAt(x, y, z).getType().isSolid()
                    && !w.getBlockAt(x, y + 1, z).getType().isSolid()
                    && !w.getBlockAt(x, y + 2, z).getType().isSolid()) {
                return y;
            }
        }
        return refY;
    }

    private void resetCookieFrosting(World w) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                Block b = w.getBlockAt(OX + dx, centerY + 2, OZ + dz);
                if (b.getType() == Material.SNOW) b.setType(Material.AIR);
            }
        }
    }

    private void stopAndReset() {
        matchToken++;
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        if (cookieWorld != null) {
            resetCookieFrosting(cookieWorld);
        }
        state = State.IDLE;
        santaFreeze = false;
        cocoaBuff = false;
        finishedOrder.clear();
        progress.clear();
        playerBoothLoc.clear();
    }

    private void broadcast(String msg) {
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.sendMessage(msg);
        }
    }

    private void sendActionBarAll(String msg) {
        for (UUID id : participants) {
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
        if (event.getEntity() instanceof Player p && participants.contains(p.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        leave(event.getPlayer());
    }
}
