package com.novisvet.limbo;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.Snowman;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class KolbidjonLimboPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    public static final int DEFAULT_RETURN_COUNTDOWN_SECONDS = 15;

    private String mainHost;
    private int mainPort;
    private int pingIntervalSec;
    private int pingTimeoutMs;
    private String heartbeatToken;
    private long heartbeatTimeoutMs;
    private int confirmOnlineChecks;
    private int returnCountdownSec;
    private boolean autoTransferBack;
    private boolean disablePvp;

    private volatile boolean mainOnline = false;
    private volatile int consecutiveOnline = 0;
    private volatile long lastOfflineAtMs = 0L;
    private volatile long lastHeartbeatMs = 0L;

    // Игроки, которые ждут возврата на основной сервер (после рестарта)
    private final Set<UUID> waitingForMain = ConcurrentHashMap.newKeySet();
    // Игроки, которые нажали /stay, чтобы допрыгать паркур
    private final Set<UUID> stayingPlayers = ConcurrentHashMap.newKeySet();
    // Индивидуальный обратный отсчёт возврата (в секундах)
    private final Map<UUID, Integer> returnCountdown = new ConcurrentHashMap<>();

    private BossBar statusBar;
    private BukkitTask pingTask;
    private BukkitTask countdownTask;
    private MinigamesManager minigames;
    private BedWarsManager bedWars;
    private CookieMilkGame cookieMilk;
    private UniqueMinigamesManager uniqueGames;
    private DropperManager dropper;
    private ExtraParkourManager extraParkour;

    public static boolean shouldAutoReturn(boolean waiting, boolean staying, boolean online, int consecutive, int required) {
        return shouldAutoReturn(waiting, staying, online, consecutive, required, false);
    }

    public static boolean shouldAutoReturn(boolean waiting, boolean staying, boolean online, int consecutive, int required, boolean inActiveMatch) {
        return waiting && !staying && !inActiveMatch && online && consecutive >= Math.max(1, required);
    }

    public static boolean shouldTransferOnLimboShutdown(boolean mainOnline, String mainHost, int mainPort) {
        return mainOnline && mainHost != null && !mainHost.isBlank() && mainPort > 0 && mainPort <= 65535;
    }

    public static String parseHeartbeatSignal(String virtualHost, String token) {
        if (virtualHost == null || virtualHost.isBlank() || token == null || token.isBlank()) {
            return "NONE";
        }
        String lower = virtualHost.trim().toLowerCase(Locale.ROOT);
        String tok = token.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith("hb-ok-" + tok + ".")) {
            return "OK";
        }
        if (lower.startsWith("hb-down-" + tok + ".")) {
            return "DOWN";
        }
        return "NONE";
    }

    public static String encodeCrossChatHost(String token, String senderName, String message) {
        String safeTok = (token == null || token.isBlank()) ? "kolbidjon-hb-2026" : token.trim();
        String prefix = "xc." + safeTok + ".";
        String safeSender = senderName == null ? "?" : senderName.replace("\n", " ").trim();
        String safeMsg = message == null ? "" : message.replace("\n", " ").trim();
        int maxRawBytes = Math.max(24, ((252 - prefix.length()) / 4) * 3);
        String combined = safeSender + "\n" + safeMsg;
        byte[] raw = combined.getBytes(StandardCharsets.UTF_8);
        if (raw.length > maxRawBytes) {
            StringBuilder sb = new StringBuilder(safeSender).append('\n');
            int budget = Math.max(8, maxRawBytes - (safeSender + "\n…").getBytes(StandardCharsets.UTF_8).length);
            int used = 0;
            for (int i = 0; i < safeMsg.length(); i++) {
                char ch = safeMsg.charAt(i);
                int clen = String.valueOf(ch).getBytes(StandardCharsets.UTF_8).length;
                if (used + clen > budget) break;
                sb.append(ch);
                used += clen;
            }
            sb.append('…');
            raw = sb.toString().getBytes(StandardCharsets.UTF_8);
        }
        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    public static String[] decodeCrossChatHost(String virtualHost, String token) {
        if (virtualHost == null || token == null || token.isBlank()) return null;
        String prefix = "xc." + token.trim() + ".";
        if (!virtualHost.startsWith(prefix)) return null;
        String b64 = virtualHost.substring(prefix.length());
        if (b64.isEmpty()) return null;
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(b64), StandardCharsets.UTF_8);
            int nl = decoded.indexOf('\n');
            if (nl <= 0 || nl >= decoded.length() - 1) return null;
            return new String[]{decoded.substring(0, nl), decoded.substring(nl + 1)};
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        mainHost = getConfig().getString("main-server.host", "nsk1.joinserver.xyz");
        mainPort = getConfig().getInt("main-server.port", 25666);
        pingIntervalSec = Math.max(2, getConfig().getInt("main-server.ping-interval-seconds", 4));
        pingTimeoutMs = Math.max(500, getConfig().getInt("main-server.ping-timeout-ms", 2500));
        heartbeatToken = getConfig().getString("main-server.heartbeat-token", "kolbidjon-hb-2026");
        heartbeatTimeoutMs = Math.max(6, getConfig().getInt("main-server.heartbeat-timeout-seconds", 14)) * 1000L;
        confirmOnlineChecks = Math.max(1, getConfig().getInt("main-server.confirm-online-checks", 2));
        returnCountdownSec = Math.max(2, getConfig().getInt("main-server.return-countdown-seconds", DEFAULT_RETURN_COUNTDOWN_SECONDS));
        autoTransferBack = getConfig().getBoolean("main-server.auto-transfer-back", false);
        disablePvp = getConfig().getBoolean("main-server.disable-pvp", true);

        statusBar = Bukkit.createBossBar("§e⏳ Проверяем статус основного сервера...", BarColor.YELLOW, BarStyle.SOLID);
        minigames = new MinigamesManager(this);
        bedWars = new BedWarsManager(this, minigames);
        cookieMilk = new CookieMilkGame(this, minigames);
        uniqueGames = new UniqueMinigamesManager(this, minigames);
        dropper = new DropperManager(this, minigames);
        extraParkour = new ExtraParkourManager(this, minigames, dropper);
        minigames.setBedWarsManager(bedWars);
        minigames.setCookieMilkGame(cookieMilk);
        minigames.setUniqueMinigames(uniqueGames);
        minigames.setDropperManager(dropper);
        minigames.setExtraParkourManager(extraParkour);
        for (org.bukkit.World w : Bukkit.getWorlds()) {
            minigames.configureNoMobsWorld(w);
        }

        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(minigames, this);
        Bukkit.getPluginManager().registerEvents(bedWars, this);
        Bukkit.getPluginManager().registerEvents(cookieMilk, this);
        Bukkit.getPluginManager().registerEvents(uniqueGames, this);
        Bukkit.getPluginManager().registerEvents(dropper, this);
        Bukkit.getPluginManager().registerEvents(extraParkour, this);
        for (String c : new String[]{"back", "stay", "games", "skywars", "bedwars", "tntrun", "sumo", "mace", "spleef", "parkour", "spiral", "town", "dropper", "easydropper", "cp", "cookie", "gravity", "gifts", "bridge", "hideseek", "limborestart"}) {
            if (getCommand(c) != null) {
                getCommand(c).setExecutor(this);
                getCommand(c).setTabCompleter(this);
            }
        }

        // Резервный SLP-пинг (если основной сервер отвечает напрямую; иначе работает обратный heartbeat)
        pingTask = Bukkit.getScheduler().runTaskTimerAsynchronously(this, this::pollMainServerAsync, 40L, pingIntervalSec * 20L);
        // Секундный тик обратного отсчёта возврата, проверки таймаута heartbeat и обновления BossBar
        countdownTask = Bukkit.getScheduler().runTaskTimer(this, this::tickReturnCountdown, 20L, 20L);

        getLogger().info("KolbidjonLimboPlugin enabled -> watching " + mainHost + ":" + mainPort + " (reverse heartbeat + SLP)");
    }

    @Override
    public void onDisable() {
        // При выключении / рестарте лимбо перекидываем игроков обратно на сервер выживания (если он онлайн)
        if (shouldTransferOnLimboShutdown(mainOnline, mainHost, mainPort)) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                try {
                    p.sendMessage("§e⚡ Лимбо перезагружается — переносим вас обратно на сервер выживания!");
                    p.transfer(mainHost, mainPort);
                } catch (Throwable ignored) {
                }
            }
        }
        if (pingTask != null) pingTask.cancel();
        if (countdownTask != null) countdownTask.cancel();
        if (statusBar != null) statusBar.removeAll();
        waitingForMain.clear();
        stayingPlayers.clear();
        returnCountdown.clear();
    }

    @EventHandler
    public void onServerListPing(PaperServerListPingEvent event) {
        InetSocketAddress vh = event.getClient().getVirtualHost();
        if (vh == null) return;
        String hostStr = vh.getHostString();
        // 1. Входящий межсерверный чат от основного сервера
        String[] chatPair = decodeCrossChatHost(hostStr, heartbeatToken);
        if (chatPair != null) {
            String formatted = "§8[§aВыживание§8] §e" + chatPair[0] + "§7: §f" + chatPair[1];
            Bukkit.getScheduler().runTask(this, () -> Bukkit.broadcastMessage(formatted));
            return;
        }
        // 2. Обратный heartbeat статуса основного сервера
        String signal = parseHeartbeatSignal(hostStr, heartbeatToken);
        if (signal.equals("OK")) {
            lastHeartbeatMs = System.currentTimeMillis();
            consecutiveOnline++;
            mainOnline = true;
            Bukkit.getScheduler().runTask(this, this::updateBossBar);
        } else if (signal.equals("DOWN")) {
            lastHeartbeatMs = 0L;
            markMainOffline();
            Bukkit.getScheduler().runTask(this, this::updateBossBar);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLimboChatForward(AsyncPlayerChatEvent event) {
        if (!getConfig().getBoolean("main-server.cross-chat", true)) return;
        String encodedHost = encodeCrossChatHost(heartbeatToken, event.getPlayer().getName(), event.getMessage());
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(mainHost, mainPort), 1800);
                socket.setSoTimeout(1200);
                OutputStream out = socket.getOutputStream();
                out.write(ServerPinger.buildHandshakePacket(encodedHost, mainPort, 770));
                out.write(new byte[]{0x01, 0x00});
                out.flush();
                socket.getInputStream().read();
            } catch (Throwable ignored) {
            }
        });
    }

    private void markMainOffline() {
        consecutiveOnline = 0;
        mainOnline = false;
        lastOfflineAtMs = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!stayingPlayers.contains(p.getUniqueId())) {
                waitingForMain.add(p.getUniqueId());
            }
        }
        returnCountdown.clear();
    }

    private void pollMainServerAsync() {
        long now = System.currentTimeMillis();
        // Если недавно пришёл свежий reverse heartbeat — доверяем ему и не затираем статус
        if (lastHeartbeatMs > 0L && (now - lastHeartbeatMs) <= heartbeatTimeoutMs) {
            return;
        }
        // Иначе пробуем прямой SLP-пинг как фоллбэк
        boolean up = ServerPinger.isServerOnline(mainHost, mainPort, pingTimeoutMs);
        if (up) {
            consecutiveOnline++;
            mainOnline = true;
        } else {
            markMainOffline();
        }
        Bukkit.getScheduler().runTask(this, this::updateBossBar);
    }

    private void updateBossBar() {
        if (statusBar == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!statusBar.getPlayers().contains(p)) {
                statusBar.addPlayer(p);
            }
        }
        if (!mainOnline) {
            statusBar.setColor(BarColor.YELLOW);
            statusBar.setTitle("§e⏳ Основной сервер перезагружается... §6Меню игр: §f/games");
            statusBar.setProgress(1.0);
        } else if (consecutiveOnline < confirmOnlineChecks) {
            statusBar.setColor(BarColor.BLUE);
            statusBar.setTitle("§b⚡ Основной сервер запускается... §7Подготовка возврата...");
            statusBar.setProgress(0.5);
        } else {
            statusBar.setColor(BarColor.GREEN);
            statusBar.setTitle("§a✔ Основной сервер онлайн! §7Вернуться: §f/back §8| §6Игры: §f/games");
            statusBar.setProgress(1.0);
        }
    }

    private void tickReturnCountdown() {
        // Если heartbeat пропал дольше heartbeatTimeoutMs — считаем, что основной сервер упал/перезагружается
        if (mainOnline && lastHeartbeatMs > 0L && (System.currentTimeMillis() - lastHeartbeatMs) > heartbeatTimeoutMs) {
            markMainOffline();
        }
        updateBossBar();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            boolean inMatch = minigames != null && minigames.isInActiveCompetitiveMatch(id);
            boolean should = shouldAutoReturn(
                    waitingForMain.contains(id),
                    stayingPlayers.contains(id),
                    mainOnline,
                    consecutiveOnline,
                    confirmOnlineChecks,
                    inMatch
            );
            if (!should) {
                returnCountdown.remove(id);
                continue;
            }
            if (!autoTransferBack) {
                // Хостинг режет Transfer Packet (nextState=3), поэтому не кидаем игрока в Connection reset,
                // а красиво оповещаем, что основной сервер поднялся!
                waitingForMain.remove(id);
                returnCountdown.remove(id);
                p.sendTitle("§a✔ Основной сервер онлайн!", "§fМожно заходить на §e" + mainHost + ":" + mainPort, 5, 70, 15);
                p.sendMessage("§a§l✔ Основной сервер запущен! §fМожно возвращаться на §e" + mainHost + ":" + mainPort
                        + " §7(или продолжай играть здесь в §6/games§7!)");
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.15f);
                continue;
            }
            int secs = returnCountdown.getOrDefault(id, returnCountdownSec + 1) - 1;
            if (secs <= 0) {
                returnCountdown.remove(id);
                waitingForMain.remove(id);
                p.sendMessage("§a✔ Возвращаем вас на основной сервер!");
                p.transfer(mainHost, mainPort);
            } else {
                returnCountdown.put(id, secs);
                if (secs == returnCountdownSec) {
                    p.sendMessage("§a✔ Основной сервер запустился! §fВозвращаем через §e" + secs
                            + " сек§f. Напишите §e/stay§f, если хотите допрыгать паркур.");
                }
                p.sendTitle("§a✔ Сервер запущен!", "§fВозврат через §e" + secs + " сек §7(/stay — остаться)", 0, 25, 5);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, computeCountdownPitch(returnCountdownSec, secs));
            }
        }
    }

    public static float computeCountdownPitch(int totalSeconds, int remainingSeconds) {
        int safeTotal = Math.max(1, totalSeconds);
        int elapsed = Math.max(0, safeTotal - remainingSeconds);
        float pitch = 1.0f + elapsed * (0.8f / safeTotal);
        return Math.min(2.0f, Math.max(0.5f, pitch));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        stayingPlayers.remove(id);
        returnCountdown.remove(id);
        if (statusBar != null) {
            statusBar.addPlayer(p);
        }

        boolean recentlyOffline = (System.currentTimeMillis() - lastOfflineAtMs) < 90_000L;
        if (!mainOnline || recentlyOffline) {
            waitingForMain.add(id);
            p.sendMessage("§6§l⚡ Лимбо-Хаб §8| §fОсновной сервер перезагружается — откройте §e/games §f(SkyWars, BedWars, Прятки, Паркур и др.)!");
            p.sendMessage("§7Команды: §e/games §7— мини-игры | §e/stay §7— пауза автовозврата | §a/back §7— на основной.");
        } else {
            waitingForMain.remove(id);
            p.sendMessage("§6§l⚡ Лимбо-Хаб §8| §fОткройте §e/games §f(13 режимов + 4 реальные карты паркура и дроппера)! Вернуться: §a/back");
        }
        updateBossBar();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        waitingForMain.remove(id);
        stayingPlayers.remove(id);
        returnCountdown.remove(id);
        if (statusBar != null) {
            statusBar.removePlayer(event.getPlayer());
        }
    }

    public static double computeSnowballDamage(double baseDamage, boolean shooterIsSnowman) {
        double target = shooterIsSnowman ? 0.5 : 1.0;
        return Math.max(baseDamage, target);
    }

    @EventHandler
    public void onPvp(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Snowball sb) {
            if (disablePvp && event.getEntity() instanceof Player victim) {
                if (minigames == null || !minigames.isPvpAllowedHere(victim)) {
                    event.setCancelled(true);
                    return;
                }
            }
            if (!event.isCancelled() && event.getEntity() instanceof LivingEntity) {
                boolean isSnowman = sb.getShooter() instanceof Snowman;
                event.setDamage(computeSnowballDamage(event.getDamage(), isSnowman));
            }
            return;
        }
        if (disablePvp && event.getEntity() instanceof Player victim && event.getDamager() instanceof Player) {
            if (minigames == null || !minigames.isPvpAllowedHere(victim)) {
                event.setCancelled(true);
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("limborestart")) {
            if (sender instanceof Player pl && !pl.isOp()) {
                pl.sendMessage("§cТолько для администраторов.");
                return true;
            }
            int transferred = 0;
            if (shouldTransferOnLimboShutdown(mainOnline, mainHost, mainPort)) {
                for (Player pl : Bukkit.getOnlinePlayers()) {
                    pl.sendMessage("§e⚡ Лимбо перезагружается — переносим вас на сервер выживания (§f" + mainHost + ":" + mainPort + "§e)!");
                    pl.transfer(mainHost, mainPort);
                    transferred++;
                }
            }
            sender.sendMessage("§a✔ Перенесено игроков на выживание: " + transferred + ". Перезапуск лимбо через 1 сек...");
            Bukkit.getScheduler().runTaskLater(this, Bukkit::shutdown, 20L);
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Эта команда только для игроков.");
            return true;
        }
        UUID id = p.getUniqueId();
        if (cmd.equals("back")) {
            boolean force = args.length > 0 && (args[0].equalsIgnoreCase("force") || args[0].equalsIgnoreCase("now"));
            if (!mainOnline && !force) {
                waitingForMain.add(id);
                stayingPlayers.remove(id);
                p.sendMessage("§e⏳ Основной сервер ещё перезагружается! Как только поднимется — мы сразу вас перекинем. §7(Принудительно: §f/back force§7)");
                return true;
            }
            p.sendMessage("§a✔ Возвращаем вас на основной сервер (§f" + mainHost + ":" + mainPort + "§a)...");
            p.transfer(mainHost, mainPort);
            return true;
        }
        if (cmd.equals("stay")) {
            if (stayingPlayers.contains(id)) {
                stayingPlayers.remove(id);
                waitingForMain.add(id);
                p.sendMessage("§a✔ Автовозврат снова включён! Вернём вас, как только основной сервер будет готов.");
            } else {
                stayingPlayers.add(id);
                returnCountdown.remove(id);
                p.sendMessage("§e⏸ Автовозврат поставлен на паузу. §7Прыгайте сколько угодно! Вернуться: §a/back");
            }
            return true;
        }
        if (cmd.equals("games")) {
            minigames.openGamesMenu(p);
            return true;
        }
        if (cmd.equals("skywars")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("start")) {
                minigames.forceStartSkyWars(p);
            } else if (args.length > 0 && (args[0].equalsIgnoreCase("random") || args[0].equalsIgnoreCase("rnd"))) {
                ArenaBuilder.SkyWarsTheme[] all = ArenaBuilder.SkyWarsTheme.values();
                minigames.joinSkyWars(p, all[new java.util.Random().nextInt(all.length)]);
            } else if (args.length > 0) {
                minigames.joinSkyWars(p, MinigamesManager.parseSkyWarsTheme(args[0]));
            } else {
                minigames.openSwMapMenu(p);
            }
            return true;
        }
        if (cmd.equals("bedwars")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("start")) {
                bedWars.forceStart(p);
            } else if (args.length > 0) {
                bedWars.joinBedWars(p, BedWarsManager.parseTheme(args[0]));
            } else {
                bedWars.joinBedWars(p);
            }
            return true;
        }
        if (cmd.equals("tntrun")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("start")) {
                minigames.forceStartTntRun(p);
            } else {
                minigames.joinTntRun(p);
            }
            return true;
        }
        if (cmd.equals("sumo")) {
            minigames.joinSumo(p);
            return true;
        }
        if (cmd.equals("mace")) {
            minigames.joinMaceFfa(p);
            return true;
        }
        if (cmd.equals("spleef")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("start")) {
                minigames.forceStartSpleef(p);
            } else {
                minigames.joinSpleef(p);
            }
            return true;
        }
        if (cmd.equals("parkour")) {
            if (args.length > 0) {
                String sub = args[0].toLowerCase(Locale.ROOT);
                if (sub.equals("menu") || sub.equals("maps") || sub.equals("карты")) {
                    extraParkour.openParkourMenu(p);
                    return true;
                }
                if (sub.equals("dropper") || sub.equals("дроппер")) {
                    dropper.joinDropper(p);
                    return true;
                }
                if (sub.equals("easydropper") || sub.equals("easy") || sub.equals("edrop") || sub.equals("легкий")) {
                    dropper.joinEasyDropper(p);
                    return true;
                }
                if (sub.equals("spiral") || sub.equals("spiral3") || sub.equals("спираль")) {
                    extraParkour.joinMap(p, ExtraParkourManager.ParkourMap.SPIRAL_3, false);
                    return true;
                }
                if (sub.equals("town") || sub.equals("город")) {
                    extraParkour.joinMap(p, ExtraParkourManager.ParkourMap.TOWN, false);
                    return true;
                }
                boolean reset = sub.equals("reset") || sub.equals("сброс");
                minigames.joinParkour(p, reset);
                return true;
            }
            minigames.joinParkour(p, false);
            return true;
        }
        if (cmd.equals("spiral")) {
            boolean reset = args.length > 0 && (args[0].equalsIgnoreCase("reset") || args[0].equalsIgnoreCase("сброс"));
            extraParkour.joinMap(p, ExtraParkourManager.ParkourMap.SPIRAL_3, reset);
            return true;
        }
        if (cmd.equals("town")) {
            boolean reset = args.length > 0 && (args[0].equalsIgnoreCase("reset") || args[0].equalsIgnoreCase("сброс"));
            extraParkour.joinMap(p, ExtraParkourManager.ParkourMap.TOWN, reset);
            return true;
        }
        if (cmd.equals("dropper")) {
            if (args.length > 0 && (args[0].equalsIgnoreCase("easy") || args[0].equalsIgnoreCase("легкий"))) {
                dropper.joinEasyDropper(p);
            } else if (args.length > 0 && (args[0].equalsIgnoreCase("menu") || args[0].equalsIgnoreCase("уровни"))) {
                dropper.openLevelMenu(p);
            } else if (args.length > 0 && (args[0].equalsIgnoreCase("reset") || args[0].equalsIgnoreCase("сброс"))) {
                dropper.joinDropper(p, 1, true);
            } else if (args.length > 0) {
                int lvl = DropperManager.parseLevelArg(args[0]);
                if (lvl > 0) {
                    dropper.joinDropper(p, lvl, false);
                } else {
                    p.sendMessage("§eИспользование: §f/dropper [1-10|menu|reset|easy] §7или §f/easydropper");
                }
            } else {
                dropper.joinDropper(p);
            }
            return true;
        }
        if (cmd.equals("easydropper")) {
            if (args.length > 0 && (args[0].equalsIgnoreCase("menu") || args[0].equalsIgnoreCase("уровни"))) {
                dropper.openLevelMenu(p, DropperManager.DropperMap.EASIEST);
            } else if (args.length > 0 && (args[0].equalsIgnoreCase("reset") || args[0].equalsIgnoreCase("сброс"))) {
                dropper.joinEasyDropper(p, 1, true);
            } else if (args.length > 0) {
                int lvl = DropperManager.parseLevelArg(args[0]);
                if (lvl > 0) {
                    dropper.joinEasyDropper(p, lvl, false);
                } else {
                    p.sendMessage("§eИспользование: §f/easydropper [1-10|menu|reset]");
                }
            } else {
                dropper.joinEasyDropper(p);
            }
            return true;
        }
        if (cmd.equals("cp")) {
            minigames.handleCheckpointCommand(p, args);
            return true;
        }
        if (cmd.equals("cookie")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("start")) cookieMilk.forceStart(p);
            else cookieMilk.join(p);
            return true;
        }
        if (cmd.equals("gravity")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("start")) uniqueGames.forceStartGravity(p);
            else uniqueGames.joinGravity(p);
            return true;
        }
        if (cmd.equals("gifts")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("start")) uniqueGames.forceStartGiftHeist(p);
            else uniqueGames.joinGiftHeist(p);
            return true;
        }
        if (cmd.equals("bridge")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("start")) uniqueGames.forceStartGlassBridge(p);
            else uniqueGames.joinGlassBridge(p);
            return true;
        }
        if (cmd.equals("hideseek")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("start")) uniqueGames.forceStartHideSeek(p);
            else uniqueGames.joinHideSeek(p);
            return true;
        }
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return Collections.emptyList();
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> opts = switch (cmd) {
            case "skywars" -> List.of("oriental", "bones", "spire", "classic", "mario", "random", "start");
            case "bedwars" -> List.of("winter", "castle", "magma", "start");
            case "tntrun", "spleef", "cookie", "gravity", "gifts", "bridge", "hideseek" -> List.of("start");
            case "parkour" -> List.of("menu", "pyramid", "spiral", "town", "easydropper", "dropper", "reset");
            case "spiral", "town" -> List.of("reset");
            case "dropper" -> List.of("menu", "easy", "reset", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10");
            case "easydropper" -> List.of("menu", "reset", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10");
            case "cp" -> List.of("set", "reset");
            case "back" -> List.of("force");
            default -> Collections.emptyList();
        };
        List<String> out = new ArrayList<>();
        for (String o : opts) {
            if (o.startsWith(prefix)) out.add(o);
        }
        return out;
    }
}
