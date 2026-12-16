package com.novisvet.limbo;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Полноценный движок BedWars (4 команды: Красные, Синие, Зелёные, Жёлтые)
 * с магазином, командными улучшениями, генераторами, фаерболами, TNT, респавном 5 сек и Final Kill.
 */
public class BedWarsManager implements Listener {

    public enum BwTeam {
        RED("§cКрасные", Color.RED, Material.RED_WOOL, Material.RED_CONCRETE, Material.RED_BED),
        BLUE("§9Синие", Color.BLUE, Material.BLUE_WOOL, Material.BLUE_CONCRETE, Material.BLUE_BED),
        GREEN("§aЗелёные", Color.LIME, Material.LIME_WOOL, Material.LIME_CONCRETE, Material.LIME_BED),
        YELLOW("§eЖёлтые", Color.YELLOW, Material.YELLOW_WOOL, Material.YELLOW_CONCRETE, Material.YELLOW_BED);

        public final String displayName;
        public final Color armorColor;
        public final Material wool;
        public final Material concrete;
        public final Material bedMat;

        BwTeam(String displayName, Color armorColor, Material wool, Material concrete, Material bedMat) {
            this.displayName = displayName;
            this.armorColor = armorColor;
            this.wool = wool;
            this.concrete = concrete;
            this.bedMat = bedMat;
        }
    }

    private enum BwState { IDLE, COUNTDOWN, ACTIVE, ENDING }
    private enum ArmorTier { LEATHER, CHAINMAIL, IRON, DIAMOND }

    private final KolbidjonLimboPlugin plugin;
    private final MinigamesManager hub;

    private BwState state = BwState.IDLE;
    private BedWarsArenaBuilder.BedWarsTheme currentTheme = BedWarsArenaBuilder.BedWarsTheme.WINTER_VILLAGE;
    private BedWarsArenaBuilder.BedWarsLayout layout;
    private int matchToken = 0;
    private final List<UUID> participants = new ArrayList<>();
    private final Map<UUID, BwTeam> playerTeams = new HashMap<>();
    private final Set<UUID> alivePlayers = new HashSet<>();
    private final Set<UUID> respawningPlayers = new HashSet<>();
    private final Map<UUID, ArmorTier> permanentArmor = new HashMap<>();
    private final Set<UUID> permanentShears = new HashSet<>();
    private final Map<UUID, Integer> pickaxeTier = new HashMap<>(); // 0..4 (1=Wood, 2=Iron, 3=Gold, 4=Diamond)
    private final Map<UUID, Integer> axeTier = new HashMap<>();     // 0..4 (1=Wood, 2=Stone, 3=Iron, 4=Diamond)

    private final EnumMap<BwTeam, Boolean> bedAlive = new EnumMap<>(BwTeam.class);
    private final EnumMap<BwTeam, Boolean> teamSharpness = new EnumMap<>(BwTeam.class);
    private final EnumMap<BwTeam, Integer> teamProtection = new EnumMap<>(BwTeam.class);
    private final EnumMap<BwTeam, Boolean> teamHaste = new EnumMap<>(BwTeam.class);
    private final EnumMap<BwTeam, Boolean> teamFastForge = new EnumMap<>(BwTeam.class);
    private final EnumMap<BwTeam, Boolean> teamTrap = new EnumMap<>(BwTeam.class);

    private final Set<Long> playerPlacedBlocks = new HashSet<>();
    private final Map<UUID, Long> fireballCooldown = new HashMap<>();
    private final Map<UUID, UUID> lastDamager = new HashMap<>();
    private final Map<UUID, Long> lastDamagedAtMs = new HashMap<>();

    private int countdown = 0;
    private int halfSecondTicks = 0;
    private BukkitTask mainTask;

    private static class BwShopHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
    private static class BwUpgradeHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public BedWarsManager(KolbidjonLimboPlugin plugin, MinigamesManager hub) {
        this.plugin = plugin;
        this.hub = hub;
    }

    // ==================== Pure Testable Helpers ====================

    public static BwTeam[] assignTeamsBalanced(int playerCount) {
        BwTeam[] teams = BwTeam.values();
        BwTeam[] out = new BwTeam[Math.max(0, playerCount)];
        for (int i = 0; i < out.length; i++) {
            out[i] = teams[i % teams.length];
        }
        return out;
    }

    public static boolean canDamageTeam(BwTeam attacker, BwTeam victim) {
        return attacker != null && victim != null && attacker != victim;
    }

    public static boolean canBreakBed(BwTeam breaker, BwTeam bedOwner) {
        return breaker != null && bedOwner != null && breaker != bedOwner;
    }

    public static BwTeam findWinningTeam(Map<BwTeam, Integer> alivePerTeam) {
        if (alivePerTeam == null) return null;
        BwTeam candidate = null;
        int teamsWithAlive = 0;
        for (Map.Entry<BwTeam, Integer> e : alivePerTeam.entrySet()) {
            if (e.getValue() != null && e.getValue() > 0) {
                teamsWithAlive++;
                candidate = e.getKey();
            }
        }
        return teamsWithAlive == 1 ? candidate : null;
    }

    public static int protectionUpgradeCost(int currentLevel) {
        return switch (currentLevel) {
            case 0 -> 2;
            case 1 -> 4;
            case 2 -> 8;
            default -> -1;
        };
    }

    public static int toolNextCost(int currentTier) {
        return switch (currentTier) {
            case 0, 1 -> 10; // Iron
            case 2 -> 3;     // Gold
            case 3 -> 6;     // Gold (Diamond tool!)
            default -> -1;
        };
    }

    public static Material toolNextCurrency(int currentTier) {
        return currentTier <= 1 ? Material.IRON_INGOT : Material.GOLD_INGOT;
    }

    public static int downgradeToolOnDeath(int currentTier) {
        if (currentTier <= 0) return 0;
        return Math.max(1, currentTier - 1);
    }

    public static boolean canUpgradeArmor(int currentOrdinal, int targetOrdinal) {
        return targetOrdinal > currentOrdinal;
    }

    public static boolean canBreakBlockInMatch(boolean isPlayerPlaced, boolean isEnemyBed) {
        return isPlayerPlaced || isEnemyBed;
    }

    public static BedWarsArenaBuilder.BedWarsTheme parseTheme(String arg) {
        if (arg == null || arg.isBlank()) return BedWarsArenaBuilder.BedWarsTheme.WINTER_VILLAGE;
        String low = arg.trim().toLowerCase(java.util.Locale.ROOT);
        if (low.startsWith("c") || low.startsWith("s") || low.contains("зам") || low.contains("неб")) {
            return BedWarsArenaBuilder.BedWarsTheme.SKY_CASTLES;
        }
        if (low.startsWith("m") || low.startsWith("v") || low.contains("вулк") || low.contains("баст")) {
            return BedWarsArenaBuilder.BedWarsTheme.MAGMA_BASTIONS;
        }
        return BedWarsArenaBuilder.BedWarsTheme.WINTER_VILLAGE;
    }

    public BedWarsArenaBuilder.BedWarsTheme getCurrentTheme() {
        return currentTheme;
    }

    public boolean isBedAlive(BwTeam team) {
        return Boolean.TRUE.equals(bedAlive.get(team));
    }

    public boolean isTeamInMatch(BwTeam team) {
        return playerTeams.containsValue(team);
    }

    public int getTeamAliveCount(BwTeam team) {
        int cnt = 0;
        for (UUID id : alivePlayers) {
            if (playerTeams.get(id) == team) cnt++;
        }
        return cnt;
    }

    public boolean isMatchActive() {
        return state == BwState.ACTIVE;
    }

    public static boolean isBreakableMapBlock(String materialName) {
        if (materialName == null) return false;
        return !materialName.equals("CHEST")
                && !materialName.equals("ENDER_CHEST")
                && !materialName.equals("IRON_BLOCK")
                && !materialName.equals("DIAMOND_BLOCK")
                && !materialName.equals("EMERALD_BLOCK");
    }

    public boolean isParticipant(UUID id) {
        return participants.contains(id);
    }

    public boolean isMatchActiveOrCountdown() {
        return state == BwState.ACTIVE || state == BwState.COUNTDOWN;
    }

    public boolean isPvpAllowed(Player victim, Player attacker) {
        if (state != BwState.ACTIVE) return false;
        if (respawningPlayers.contains(victim.getUniqueId()) || respawningPlayers.contains(attacker.getUniqueId())) return false;
        return canDamageTeam(playerTeams.get(attacker.getUniqueId()), playerTeams.get(victim.getUniqueId()));
    }

    public int getParticipantCount() {
        return participants.size();
    }

    private static long packPos(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
    }

    // ==================== Join / Lifecycle ====================

    public void joinBedWars(Player p) {
        joinBedWars(p, null);
    }

    public void joinBedWars(Player p, BedWarsArenaBuilder.BedWarsTheme requestedTheme) {
        World w = hub.getOrCreateArenaWorldPublic();
        if (w == null) {
            p.sendMessage("§cНе удалось создать мир мини-игр.");
            return;
        }
        if (state == BwState.ACTIVE || state == BwState.ENDING) {
            hub.prepareJoinBedWars(p);
            p.setGameMode(GameMode.SPECTATOR);
            if (layout != null) p.teleport(layout.spectatorSpawn);
            p.sendMessage("§c🛏 Матч BedWars уже идёт! Вы наблюдаете за боем. Меню: §f/games");
            return;
        }
        hub.prepareJoinBedWars(p);
        if (state == BwState.IDLE) {
            resetMatchState();
            if (requestedTheme != null) {
                currentTheme = requestedTheme;
            }
            layout = BedWarsArenaBuilder.buildArena(w, currentTheme);
            state = BwState.COUNTDOWN;
            countdown = 15;
            startMainLoop();
        }
        if (participants.size() >= 8) {
            p.setGameMode(GameMode.SPECTATOR);
            p.teleport(layout.spectatorSpawn);
            p.sendMessage("§cВсе 8 слотов BedWars заняты! Вы наблюдаете.");
            return;
        }
        if (!participants.contains(p.getUniqueId())) {
            participants.add(p.getUniqueId());
        }
        BwTeam assigned = BwTeam.values()[(participants.size() - 1) % BwTeam.values().length];
        playerTeams.put(p.getUniqueId(), assigned);
        alivePlayers.add(p.getUniqueId());
        permanentArmor.put(p.getUniqueId(), ArmorTier.LEATHER);

        p.setGameMode(GameMode.ADVENTURE);
        p.teleport(layout.bases.get(assigned).spawnLoc);
        p.getInventory().clear();
        p.getInventory().setItem(4, icon(Material.LIME_DYE, "§a§lНачать BedWars сейчас!", "§7ПКМ — ускорить старт до 3 сек"));
        p.getInventory().setItem(8, icon(Material.RED_BED, "§cВыйти в меню (/games)", "§7ПКМ — выбор режимов"));

        p.sendMessage("§c§l🛏 BedWars (" + currentTheme.displayName + "§c§l) §8| §fВы в команде " + assigned.displayName + "§f! Старт через §e" + countdown
                + " сек §7(или §a/bw start§7).");
        broadcast("§c🛏 §f" + p.getName() + " §7присоединился к команде " + assigned.displayName
                + " §8(" + participants.size() + "/8)");
    }

    public void forceStart(Player requester) {
        if (state != BwState.COUNTDOWN) {
            requester.sendMessage("§eСейчас нет активного набора в BedWars. Зайти: §f/bw");
            return;
        }
        countdown = 3;
        broadcast("§a⚡ " + requester.getName() + " ускорил старт BedWars — поехали через 3 сек!");
    }

    public void removePlayer(Player p) {
        UUID id = p.getUniqueId();
        boolean wasIn = participants.remove(id);
        alivePlayers.remove(id);
        respawningPlayers.remove(id);
        playerTeams.remove(id);
        permanentArmor.remove(id);
        permanentShears.remove(id);
        pickaxeTier.remove(id);
        axeTier.remove(id);
        if (wasIn && state == BwState.ACTIVE) {
            checkWinCondition();
        } else if (wasIn && participants.isEmpty()) {
            resetMatchState();
        }
    }

    private void startMainLoop() {
        if (mainTask != null) mainTask.cancel();
        // Тикает каждые 0.5 сек (10 тиков) для точных генераторов и обратного отсчёта
        mainTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            halfSecondTicks++;
            if (state == BwState.COUNTDOWN) {
                if (halfSecondTicks % 2 != 0) return;
                participants.removeIf(id -> Bukkit.getPlayer(id) == null);
                alivePlayers.retainAll(participants);
                if (participants.isEmpty()) {
                    resetMatchState();
                    return;
                }
                countdown--;
                if (countdown <= 0) {
                    beginMatch();
                } else if (countdown <= 5 || countdown == 10) {
                    broadcast("§e⏳ Старт BedWars через §f" + countdown + " сек§e!");
                    for (UUID id : participants) {
                        Player pl = Bukkit.getPlayer(id);
                        if (pl != null) {
                            pl.sendTitle("§c§l🛏 BedWars", "§eСтарт через §f" + countdown, 0, 22, 5);
                            pl.playSound(pl.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f);
                        }
                    }
                }
            } else if (state == BwState.ACTIVE) {
                tickGenerators();
                if (halfSecondTicks % 2 == 0) {
                    tickTraps();
                }
            }
        }, 10L, 10L);
    }

    private void beginMatch() {
        state = BwState.ACTIVE;
        halfSecondTicks = 0;
        playerPlacedBlocks.clear();
        for (BwTeam t : BwTeam.values()) {
            boolean hasPlayers = playerTeams.containsValue(t);
            bedAlive.put(t, hasPlayers);
            teamSharpness.put(t, false);
            teamProtection.put(t, 0);
            teamHaste.put(t, false);
            teamFastForge.put(t, false);
            teamTrap.put(t, false);
            // Убираем кровати пустых команд, чтобы они не мешали
            if (!hasPlayers && layout != null) {
                BedWarsArenaBuilder.TeamBase base = layout.bases.get(t);
                base.bedHeadLoc.getBlock().setType(Material.AIR, false);
                base.bedFootLoc.getBlock().setType(Material.AIR, false);
            }
        }
        for (UUID id : participants) {
            Player pl = Bukkit.getPlayer(id);
            if (pl == null) continue;
            BwTeam team = playerTeams.get(id);
            equipForSpawn(pl, team);
            pl.teleport(layout.bases.get(team).spawnLoc);
            pl.sendTitle("§c§l🛏 BEDWARS!", "§fЗащищай кровать и сломай вражеские!", 5, 50, 15);
            pl.playSound(pl.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.2f);
        }
        broadcast("§c§l🛏 BedWars начался! §7Собирайте железо/золото на базе, алмазы на островах и изумруды в центре!");
    }

    private void equipForSpawn(Player p, BwTeam team) {
        p.getInventory().clear();
        p.setGameMode(GameMode.SURVIVAL);
        for (PotionEffect pe : p.getActivePotionEffects()) {
            p.removePotionEffect(pe.getType());
        }
        AttributeInstance attr = p.getAttribute(Attribute.MAX_HEALTH);
        if (attr != null) attr.setBaseValue(20.0);
        p.setHealth(20.0);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFallDistance(0f);

        ItemStack sword = new ItemStack(Material.WOODEN_SWORD);
        if (Boolean.TRUE.equals(teamSharpness.get(team))) {
            sword = SkyWarsLootAndKits.enchant(sword, Enchantment.SHARPNESS, 1);
        }
        p.getInventory().setItem(0, sword);
        if (permanentShears.contains(p.getUniqueId())) {
            p.getInventory().addItem(new ItemStack(Material.SHEARS));
        }
        int pTier = pickaxeTier.getOrDefault(p.getUniqueId(), 0);
        if (pTier > 0) {
            p.getInventory().addItem(createPickaxeForTier(pTier));
        }
        int aTier = axeTier.getOrDefault(p.getUniqueId(), 0);
        if (aTier > 0) {
            p.getInventory().addItem(createAxeForTier(aTier));
        }
        applyTeamArmor(p, team);
        if (Boolean.TRUE.equals(teamHaste.get(team))) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 20 * 3600, 0, false, false));
        }
    }

    private void applyTeamArmor(Player p, BwTeam team) {
        int prot = teamProtection.getOrDefault(team, 0);
        ArmorTier tier = permanentArmor.getOrDefault(p.getUniqueId(), ArmorTier.LEATHER);
        ItemStack helm = makeUnbreakable(coloredLeather(Material.LEATHER_HELMET, team.armorColor));
        ItemStack chest = makeUnbreakable(switch (tier) {
            case CHAINMAIL -> new ItemStack(Material.CHAINMAIL_CHESTPLATE);
            case IRON -> new ItemStack(Material.IRON_CHESTPLATE);
            case DIAMOND -> new ItemStack(Material.DIAMOND_CHESTPLATE);
            default -> coloredLeather(Material.LEATHER_CHESTPLATE, team.armorColor);
        });
        ItemStack legs = makeUnbreakable(switch (tier) {
            case CHAINMAIL -> new ItemStack(Material.CHAINMAIL_LEGGINGS);
            case IRON -> new ItemStack(Material.IRON_LEGGINGS);
            case DIAMOND -> new ItemStack(Material.DIAMOND_LEGGINGS);
            default -> coloredLeather(Material.LEATHER_LEGGINGS, team.armorColor);
        });
        ItemStack boots = makeUnbreakable(switch (tier) {
            case CHAINMAIL -> new ItemStack(Material.CHAINMAIL_BOOTS);
            case IRON -> new ItemStack(Material.IRON_BOOTS);
            case DIAMOND -> new ItemStack(Material.DIAMOND_BOOTS);
            default -> coloredLeather(Material.LEATHER_BOOTS, team.armorColor);
        });
        if (prot > 0) {
            helm = SkyWarsLootAndKits.enchant(helm, Enchantment.PROTECTION, prot);
            chest = SkyWarsLootAndKits.enchant(chest, Enchantment.PROTECTION, prot);
            legs = SkyWarsLootAndKits.enchant(legs, Enchantment.PROTECTION, prot);
            boots = SkyWarsLootAndKits.enchant(boots, Enchantment.PROTECTION, prot);
        }
        p.getInventory().setHelmet(helm);
        p.getInventory().setChestplate(chest);
        p.getInventory().setLeggings(legs);
        p.getInventory().setBoots(boots);
    }

    private static ItemStack makeUnbreakable(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setUnbreakable(true);
            item.setItemMeta(meta);
        }
        return item;
    }

    private void tickGenerators() {
        if (layout == null) return;
        for (BwTeam team : BwTeam.values()) {
            if (!playerTeams.containsValue(team)) continue;
            boolean fast = Boolean.TRUE.equals(teamFastForge.get(team));
            Location forge = layout.bases.get(team).forgeLoc;
            int ironPeriod = fast ? 2 : 3; // 1.0s vs 1.5s
            int goldPeriod = fast ? 8 : 12; // 4.0s vs 6.0s
            if (halfSecondTicks % ironPeriod == 0) {
                dropCapped(forge, Material.IRON_INGOT, 32);
            }
            if (halfSecondTicks % goldPeriod == 0) {
                dropCapped(forge, Material.GOLD_INGOT, 12);
            }
        }
        if (halfSecondTicks % 48 == 0) { // 24s
            for (Location dLoc : layout.diamondGens) {
                dropCapped(dLoc, Material.DIAMOND, 4);
            }
        }
        if (halfSecondTicks % 84 == 0) { // 42s
            for (Location eLoc : layout.emeraldGens) {
                dropCapped(eLoc, Material.EMERALD, 2);
            }
        }
    }

    private void dropCapped(Location loc, Material mat, int maxNearby) {
        if (loc == null || loc.getWorld() == null) return;
        int count = 0;
        for (Entity e : loc.getWorld().getNearbyEntities(loc, 2.5, 2.5, 2.5)) {
            if (e instanceof Item it && it.getItemStack().getType() == mat) {
                count += it.getItemStack().getAmount();
            }
        }
        if (count >= maxNearby) return;
        Item dropped = loc.getWorld().dropItem(loc, new ItemStack(mat, 1));
        dropped.setVelocity(new org.bukkit.util.Vector(0, 0.05, 0));
    }

    private void tickTraps() {
        if (layout == null) return;
        for (BwTeam team : BwTeam.values()) {
            if (!Boolean.TRUE.equals(teamTrap.get(team)) || !Boolean.TRUE.equals(bedAlive.get(team))) continue;
            Location bedLoc = layout.bases.get(team).bedHeadLoc;
            for (UUID id : alivePlayers) {
                if (playerTeams.get(id) == team || respawningPlayers.contains(id)) continue;
                Player enemy = Bukkit.getPlayer(id);
                if (enemy != null && enemy.getWorld().equals(bedLoc.getWorld())
                        && enemy.getLocation().distanceSquared(bedLoc) <= 49.0) {
                    teamTrap.put(team, false);
                    enemy.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20 * 7, 0));
                    enemy.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 * 7, 1));
                    enemy.sendTitle("§c⚠ ЛОВУШКА!", "§7Вы попали в ловушку команды " + team.displayName, 5, 40, 10);
                    for (UUID tid : participants) {
                        if (playerTeams.get(tid) == team) {
                            Player mate = Bukkit.getPlayer(tid);
                            if (mate != null) {
                                mate.sendTitle("§c⚠ ТРЕВОГА!", "§fВраг у вашей кровати!", 5, 45, 10);
                                mate.playSound(mate.getLocation(), Sound.ENTITY_ENDERMAN_SCREAM, 0.9f, 1.0f);
                            }
                        }
                    }
                    break;
                }
            }
        }
    }

    // ==================== Shop & Upgrades GUI ====================

    public void openItemShop(Player p) {
        BwTeam team = playerTeams.getOrDefault(p.getUniqueId(), BwTeam.RED);
        Inventory inv = Bukkit.createInventory(new BwShopHolder(), 45, "§6§l🛒 Магазин BedWars");

        // Ряд 1: Блоки
        inv.setItem(10, shopIcon(team.wool, 16, "§fШерсть команды ×16", "§7Цена: §f4 Железа"));
        inv.setItem(11, shopIcon(Material.END_STONE, 12, "§eЭндерняк ×12", "§7Цена: §f24 Железа"));
        inv.setItem(12, shopIcon(Material.OAK_PLANKS, 16, "§6Доски ×16", "§7Цена: §64 Золота"));
        inv.setItem(13, shopIcon(Material.OBSIDIAN, 4, "§5Обсидиан ×4", "§7Цена: §a4 Изумруда"));

        // Ряд 1 справа: Оружие
        inv.setItem(14, shopIcon(Material.STONE_SWORD, 1, "§7Каменный меч", "§7Цена: §f10 Железа"));
        inv.setItem(15, shopIcon(Material.IRON_SWORD, 1, "§fЖелезный меч", "§7Цена: §67 Золота"));
        inv.setItem(16, shopIcon(Material.DIAMOND_SWORD, 1, "§bАлмазный меч", "§7Цена: §a4 Изумруда"));

        // Ряд 2: Броня и Инструменты
        inv.setItem(19, shopIcon(Material.CHAINMAIL_BOOTS, 1, "§7Кольчужная броня (навсегда)", "§7Цена: §f40 Железа"));
        inv.setItem(20, shopIcon(Material.IRON_BOOTS, 1, "§fЖелезная броня (навсегда)", "§7Цена: §612 Золота"));
        inv.setItem(21, shopIcon(Material.DIAMOND_BOOTS, 1, "§bАлмазная броня (навсегда)", "§7Цена: §a6 Изумрудов"));
        inv.setItem(22, shopIcon(Material.SHEARS, 1, "§fНожницы (навсегда)", "§7Цена: §f20 Железа"));
        int pTier = pickaxeTier.getOrDefault(p.getUniqueId(), 0);
        inv.setItem(23, pickaxeShopIcon(pTier));
        int aTier = axeTier.getOrDefault(p.getUniqueId(), 0);
        inv.setItem(24, axeShopIcon(aTier));
        inv.setItem(25, shopIcon(Material.LADDER, 16, "§eЛестницы ×16", "§7Цена: §f4 Железа"));

        // Ряд 3: Снаряжение, Взрывчатка, Зелья, Булава 26.2
        inv.setItem(28, shopIcon(Material.GOLDEN_APPLE, 1, "§eЗолотое яблоко", "§7Цена: §63 Золота"));
        inv.setItem(29, shopIcon(Material.FIRE_CHARGE, 1, "§c🔥 Огненный шар (Fireball)", "§7Цена: §f40 Железа", "§8ПКМ — выстрелить и взорвать!"));
        inv.setItem(30, shopIcon(Material.TNT, 1, "§c💣 TNT (мгновенный поджиг)", "§7Цена: §64 Золота"));
        inv.setItem(31, shopIcon(Material.WIND_CHARGE, 4, "§b💨 Заряд ветра ×4", "§7Цена: §64 Золота"));
        inv.setItem(32, shopIcon(Material.BOW, 1, "§aЛук", "§7Цена: §612 Золота"));
        inv.setItem(33, shopIcon(Material.ARROW, 8, "§fСтрелы ×8", "§7Цена: §62 Золота"));
        inv.setItem(34, shopIcon(Material.ENDER_PEARL, 1, "§5Эндер-жемчуг", "§7Цена: §a4 Изумруда"));

        inv.setItem(39, shopIcon(Material.POTION, 1, "§bЗелье Скорости II", "§7Цена: §a1 Изумруд"));
        inv.setItem(40, shopIcon(Material.MACE, 1, "§b§l🔨 Булава (26.2)", "§7Цена: §a6 Изумрудов"));
        inv.setItem(41, shopIcon(Material.GLASS_BOTTLE, 1, "§fЗелье Невидимости (30с)", "§7Цена: §a2 Изумруда"));

        p.openInventory(inv);
    }

    public void openUpgradeShop(Player p) {
        BwTeam team = playerTeams.getOrDefault(p.getUniqueId(), BwTeam.RED);
        Inventory inv = Bukkit.createInventory(new BwUpgradeHolder(), 27, "§b§l⭐ Улучшения команды");

        boolean hasSharp = Boolean.TRUE.equals(teamSharpness.get(team));
        inv.setItem(10, icon(Material.IRON_SWORD, "§c⚔ Острота I на все мечи",
                hasSharp ? "§a✔ Уже куплено!" : "§7Цена: §b4 Алмаза"));

        int prot = teamProtection.getOrDefault(team, 0);
        int protCost = protectionUpgradeCost(prot);
        inv.setItem(11, icon(Material.IRON_CHESTPLATE, "§b🛡 Защита брони (Ур. " + prot + "/3)",
                protCost < 0 ? "§a✔ Максимум!" : "§7Следующий уровень: §b" + protCost + " Алмазов"));

        boolean hasHaste = Boolean.TRUE.equals(teamHaste.get(team));
        inv.setItem(12, icon(Material.GOLDEN_PICKAXE, "§e⛏ Спешка I навсегда",
                hasHaste ? "§a✔ Уже куплено!" : "§7Цена: §b2 Алмаза"));

        boolean fastForge = Boolean.TRUE.equals(teamFastForge.get(team));
        inv.setItem(14, icon(Material.FURNACE, "§6🔥 Ускорение кузницы (+50%)",
                fastForge ? "§a✔ Уже куплено!" : "§7Цена: §b4 Алмаза"));

        boolean hasTrap = Boolean.TRUE.equals(teamTrap.get(team));
        inv.setItem(15, icon(Material.TRIPWIRE_HOOK, "§c⚠ Ловушка у кровати",
                hasTrap ? "§a✔ Ловушка активна!" : "§7Цена: §b1 Алмаз", "§8Слепота + Замедление врагу у кровати"));

        p.openInventory(inv);
    }

    private boolean takeCurrency(Player p, Material currency, int amount) {
        if (!p.getInventory().contains(currency, amount)) {
            p.sendMessage("§cНе хватает ресурсов! Нужно: §e" + amount + " " + currencyName(currency));
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return false;
        }
        p.getInventory().removeItem(new ItemStack(currency, amount));
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
        return true;
    }

    private static String currencyName(Material m) {
        return switch (m) {
            case IRON_INGOT -> "Железа";
            case GOLD_INGOT -> "Золота";
            case DIAMOND -> "Алмазов";
            case EMERALD -> "Изумрудов";
            default -> m.name();
        };
    }

    // ==================== Event Handlers ====================

    @EventHandler
    public void onShopNpcClick(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (!(e.getRightClicked() instanceof Villager v)) return;
        Player p = e.getPlayer();
        if (!participants.contains(p.getUniqueId()) || state != BwState.ACTIVE) return;
        if (v.getScoreboardTags().contains("bw_shop")) {
            e.setCancelled(true);
            openItemShop(p);
        } else if (v.getScoreboardTags().contains("bw_upgrades")) {
            e.setCancelled(true);
            openUpgradeShop(p);
        }
    }

    @EventHandler
    public void onGuiClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        InventoryHolder h = e.getView().getTopInventory().getHolder();
        if (h instanceof BwShopHolder) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            handleShopBuy(p, e.getSlot());
        } else if (h instanceof BwUpgradeHolder) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            handleUpgradeBuy(p, e.getSlot());
        } else if (participants.contains(p.getUniqueId()) && state == BwState.ACTIVE
                && e.getSlotType() == org.bukkit.event.inventory.InventoryType.SlotType.ARMOR) {
            // Нельзя случайно снять или выкинуть постоянную броню в BedWars!
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onGuiDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getView().getTopInventory().getHolder();
        if (h instanceof BwShopHolder || h instanceof BwUpgradeHolder) {
            e.setCancelled(true);
        }
    }

    private void handleShopBuy(Player p, int slot) {
        BwTeam team = playerTeams.getOrDefault(p.getUniqueId(), BwTeam.RED);
        boolean sharp = Boolean.TRUE.equals(teamSharpness.get(team));
        switch (slot) {
            case 10 -> { if (takeCurrency(p, Material.IRON_INGOT, 4)) p.getInventory().addItem(new ItemStack(team.wool, 16)); }
            case 11 -> { if (takeCurrency(p, Material.IRON_INGOT, 24)) p.getInventory().addItem(new ItemStack(Material.END_STONE, 12)); }
            case 12 -> { if (takeCurrency(p, Material.GOLD_INGOT, 4)) p.getInventory().addItem(new ItemStack(Material.OAK_PLANKS, 16)); }
            case 13 -> { if (takeCurrency(p, Material.EMERALD, 4)) p.getInventory().addItem(new ItemStack(Material.OBSIDIAN, 4)); }
            case 14 -> { if (takeCurrency(p, Material.IRON_INGOT, 10)) replaceSwordInInventory(p, maybeSharp(new ItemStack(Material.STONE_SWORD), sharp)); }
            case 15 -> { if (takeCurrency(p, Material.GOLD_INGOT, 7)) replaceSwordInInventory(p, maybeSharp(new ItemStack(Material.IRON_SWORD), sharp)); }
            case 16 -> { if (takeCurrency(p, Material.EMERALD, 4)) replaceSwordInInventory(p, maybeSharp(new ItemStack(Material.DIAMOND_SWORD), sharp)); }
            case 19 -> tryBuyArmor(p, team, ArmorTier.CHAINMAIL, Material.IRON_INGOT, 40);
            case 20 -> tryBuyArmor(p, team, ArmorTier.IRON, Material.GOLD_INGOT, 12);
            case 21 -> tryBuyArmor(p, team, ArmorTier.DIAMOND, Material.EMERALD, 6);
            case 22 -> { if (takeCurrency(p, Material.IRON_INGOT, 20)) { permanentShears.add(p.getUniqueId()); p.getInventory().addItem(new ItemStack(Material.SHEARS)); } }
            case 23 -> {
                int cur = pickaxeTier.getOrDefault(p.getUniqueId(), 0);
                int cost = toolNextCost(cur);
                if (cost < 0) { p.sendMessage("§aУ вас уже максимальная Алмазная кирка!"); return; }
                if (takeCurrency(p, toolNextCurrency(cur), cost)) {
                    int next = cur + 1;
                    pickaxeTier.put(p.getUniqueId(), next);
                    replaceToolsInInventory(p, "_PICKAXE", createPickaxeForTier(next));
                    openItemShop(p);
                }
            }
            case 24 -> {
                int cur = axeTier.getOrDefault(p.getUniqueId(), 0);
                int cost = toolNextCost(cur);
                if (cost < 0) { p.sendMessage("§aУ вас уже максимальный Алмазный топор!"); return; }
                if (takeCurrency(p, toolNextCurrency(cur), cost)) {
                    int next = cur + 1;
                    axeTier.put(p.getUniqueId(), next);
                    replaceToolsInInventory(p, "_AXE", createAxeForTier(next));
                    openItemShop(p);
                }
            }
            case 25 -> { if (takeCurrency(p, Material.IRON_INGOT, 4)) p.getInventory().addItem(new ItemStack(Material.LADDER, 16)); }
            case 28 -> { if (takeCurrency(p, Material.GOLD_INGOT, 3)) p.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, 1)); }
            case 29 -> { if (takeCurrency(p, Material.IRON_INGOT, 40)) p.getInventory().addItem(icon(Material.FIRE_CHARGE, "§c🔥 Огненный шар")); }
            case 30 -> { if (takeCurrency(p, Material.GOLD_INGOT, 4)) p.getInventory().addItem(new ItemStack(Material.TNT, 1)); }
            case 31 -> { if (takeCurrency(p, Material.GOLD_INGOT, 4)) p.getInventory().addItem(new ItemStack(Material.WIND_CHARGE, 4)); }
            case 32 -> { if (takeCurrency(p, Material.GOLD_INGOT, 12)) p.getInventory().addItem(new ItemStack(Material.BOW)); }
            case 33 -> { if (takeCurrency(p, Material.GOLD_INGOT, 2)) p.getInventory().addItem(new ItemStack(Material.ARROW, 8)); }
            case 34 -> { if (takeCurrency(p, Material.EMERALD, 4)) p.getInventory().addItem(new ItemStack(Material.ENDER_PEARL, 1)); }
            case 39 -> { if (takeCurrency(p, Material.EMERALD, 1)) p.getInventory().addItem(SkyWarsLootAndKits.potion(Material.POTION, PotionType.STRONG_SWIFTNESS)); }
            case 40 -> { if (takeCurrency(p, Material.EMERALD, 6)) p.getInventory().addItem(new ItemStack(Material.MACE)); }
            case 41 -> { if (takeCurrency(p, Material.EMERALD, 2)) p.getInventory().addItem(SkyWarsLootAndKits.potion(Material.POTION, PotionType.INVISIBILITY)); }
        }
    }

    private void handleUpgradeBuy(Player p, int slot) {
        BwTeam team = playerTeams.getOrDefault(p.getUniqueId(), BwTeam.RED);
        switch (slot) {
            case 10 -> {
                if (Boolean.TRUE.equals(teamSharpness.get(team))) return;
                if (takeCurrency(p, Material.DIAMOND, 4)) {
                    teamSharpness.put(team, true);
                    for (UUID id : participants) {
                        if (playerTeams.get(id) != team) continue;
                        Player mate = Bukkit.getPlayer(id);
                        if (mate == null) continue;
                        for (ItemStack it : mate.getInventory().getContents()) {
                            if (it != null && it.getType().name().endsWith("_SWORD")) {
                                SkyWarsLootAndKits.enchant(it, Enchantment.SHARPNESS, 1);
                            }
                        }
                        mate.sendMessage("§b⭐ Ваша команда купила §cОстроту I§b!");
                    }
                    openUpgradeShop(p);
                }
            }
            case 11 -> {
                int cur = teamProtection.getOrDefault(team, 0);
                int cost = protectionUpgradeCost(cur);
                if (cost < 0) return;
                if (takeCurrency(p, Material.DIAMOND, cost)) {
                    teamProtection.put(team, cur + 1);
                    for (UUID id : participants) {
                        if (playerTeams.get(id) != team) continue;
                        Player mate = Bukkit.getPlayer(id);
                        if (mate != null) {
                            applyTeamArmor(mate, team);
                            mate.sendMessage("§b⭐ Ваша команда купила §bЗащиту " + (cur + 1) + "§b!");
                        }
                    }
                    openUpgradeShop(p);
                }
            }
            case 12 -> {
                if (Boolean.TRUE.equals(teamHaste.get(team))) return;
                if (takeCurrency(p, Material.DIAMOND, 2)) {
                    teamHaste.put(team, true);
                    for (UUID id : participants) {
                        if (playerTeams.get(id) != team) continue;
                        Player mate = Bukkit.getPlayer(id);
                        if (mate != null) {
                            mate.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 20 * 3600, 0, false, false));
                            mate.sendMessage("§b⭐ Ваша команда купила §eСпешку I§b!");
                        }
                    }
                    openUpgradeShop(p);
                }
            }
            case 14 -> {
                if (Boolean.TRUE.equals(teamFastForge.get(team))) return;
                if (takeCurrency(p, Material.DIAMOND, 4)) {
                    teamFastForge.put(team, true);
                    broadcastTeam(team, "§b⭐ Ваша команда ускорила §6Кузницу (+50%)§b!");
                    openUpgradeShop(p);
                }
            }
            case 15 -> {
                if (Boolean.TRUE.equals(teamTrap.get(team))) return;
                if (takeCurrency(p, Material.DIAMOND, 1)) {
                    teamTrap.put(team, true);
                    broadcastTeam(team, "§b⭐ Установлена §cЛовушка у кровати§b!");
                    openUpgradeShop(p);
                }
            }
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!participants.contains(p.getUniqueId())) return;
        ItemStack it = e.getItem();
        if (it == null) return;
        if (it.hasItemMeta() && it.getItemMeta().hasDisplayName() && it.getItemMeta().getDisplayName().contains("Начать BedWars")) {
            e.setCancelled(true);
            forceStart(p);
            return;
        }
        // Выстрел Огненным шаром (Fireball) в BedWars!
        if (state == BwState.ACTIVE && it.getType() == Material.FIRE_CHARGE) {
            e.setCancelled(true);
            long now = System.currentTimeMillis();
            if (now - fireballCooldown.getOrDefault(p.getUniqueId(), 0L) < 500L) return;
            fireballCooldown.put(p.getUniqueId(), now);
            if (it.getAmount() <= 1) {
                p.getInventory().setItemInMainHand(null);
            } else {
                it.setAmount(it.getAmount() - 1);
            }
            Fireball fb = p.launchProjectile(Fireball.class);
            fb.setYield(2.2f);
            fb.setIsIncendiary(false);
            fb.setVelocity(p.getLocation().getDirection().multiply(1.4));
            p.playSound(p.getLocation(), Sound.ENTITY_GHAST_SHOOT, 0.8f, 1.1f);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        if (!participants.contains(p.getUniqueId())) return;
        if (state != BwState.ACTIVE) {
            e.setCancelled(true);
            return;
        }
        Block b = e.getBlock();
        // Мгновенно поджигаем TNT при установке!
        if (b.getType() == Material.TNT) {
            b.setType(Material.AIR, false);
            TNTPrimed tnt = (TNTPrimed) b.getWorld().spawnEntity(b.getLocation().add(0.5, 0.5, 0.5), EntityType.TNT);
            tnt.setFuseTicks(45);
            tnt.setSource(p);
            return;
        }
        playerPlacedBlocks.add(packPos(b.getX(), b.getY(), b.getZ()));
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (!participants.contains(p.getUniqueId())) return;
        if (state != BwState.ACTIVE) {
            e.setCancelled(true);
            return;
        }
        Block b = e.getBlock();
        // 1. Проверка ломания кровати команды!
        if (b.getType().name().endsWith("_BED") && layout != null) {
            BwTeam bedOwner = findBedOwner(b.getLocation());
            if (bedOwner != null) {
                BwTeam breaker = playerTeams.get(p.getUniqueId());
                if (!canBreakBed(breaker, bedOwner)) {
                    e.setCancelled(true);
                    p.sendMessage("§cНельзя сломать собственную кровать!");
                    return;
                }
                e.setCancelled(true);
                bedAlive.put(bedOwner, false);
                BedWarsArenaBuilder.TeamBase base = layout.bases.get(bedOwner);
                base.bedHeadLoc.getBlock().setType(Material.AIR, false);
                base.bedFootLoc.getBlock().setType(Material.AIR, false);
                broadcast("§c§l☠ КРОВАТЬ СЛОМАНА! §fКровать команды " + bedOwner.displayName
                        + " §fуничтожена игроком §e" + p.getName() + "§f!");
                for (UUID id : participants) {
                    Player pl = Bukkit.getPlayer(id);
                    if (pl == null) continue;
                    pl.playSound(pl.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.9f, 0.9f);
                    if (playerTeams.get(id) == bedOwner) {
                        pl.sendTitle("§c§l☠ КРОВАТЬ СЛОМАНА!", "§7Вы больше не возродитесь!", 5, 60, 15);
                    }
                }
                return;
            }
        }
        // 2. Классическое правило BedWars: ломать можно только блоки, поставленные игроками!
        long key = packPos(b.getX(), b.getY(), b.getZ());
        boolean isPlaced = playerPlacedBlocks.contains(key);
        if (!canBreakBlockInMatch(isPlaced, false)) {
            e.setCancelled(true);
            p.sendMessage("§7Ломать можно только блоки, поставленные игроками, и вражеские кровати!");
            return;
        }
        playerPlacedBlocks.remove(key);
    }

    private void tryBuyArmor(Player p, BwTeam team, ArmorTier target, Material currency, int cost) {
        ArmorTier cur = permanentArmor.getOrDefault(p.getUniqueId(), ArmorTier.LEATHER);
        if (!canUpgradeArmor(cur.ordinal(), target.ordinal())) {
            p.sendMessage("§eУ вас уже надета такая же или более крутая броня!");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        if (takeCurrency(p, currency, cost)) {
            permanentArmor.put(p.getUniqueId(), target);
            applyTeamArmor(p, team);
            p.sendMessage("§a✔ Постоянная броня обновлена (неразрушимая и сохраняется после смерти)!");
        }
    }

    @EventHandler
    public void onExplode(EntityExplodeEvent e) {
        if (state != BwState.ACTIVE || layout == null) return;
        if (Math.abs(e.getLocation().getX() - BedWarsArenaBuilder.BW_OX) > 80) return;
        Iterator<Block> it = e.blockList().iterator();
        while (it.hasNext()) {
            Block b = it.next();
            long key = packPos(b.getX(), b.getY(), b.getZ());
            if (b.getType() == Material.OBSIDIAN || !playerPlacedBlocks.contains(key)) {
                it.remove();
            } else {
                playerPlacedBlocks.remove(key);
            }
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (state != BwState.ACTIVE || !alivePlayers.contains(p.getUniqueId()) || respawningPlayers.contains(p.getUniqueId())) return;
        if (e.getTo() != null && e.getTo().getY() < BedWarsArenaBuilder.VOID_Y) {
            Player killer = resolveRecentAttacker(p.getUniqueId());
            handlePlayerEliminationOrRespawn(p, killer != null ? "скинут в бездну игроком §e" + killer.getName() : "упал в бездну");
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (!participants.contains(p.getUniqueId())) return;
        if (state != BwState.ACTIVE || respawningPlayers.contains(p.getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onPvpTeamCheck(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        if (!participants.contains(victim.getUniqueId())) return;
        Player attacker = null;
        if (e.getDamager() instanceof Player p) attacker = p;
        else if (e.getDamager() instanceof org.bukkit.entity.Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker != null) {
            if (!isPvpAllowed(victim, attacker)) {
                e.setCancelled(true);
            } else {
                lastDamager.put(victim.getUniqueId(), attacker.getUniqueId());
                lastDamagedAtMs.put(victim.getUniqueId(), System.currentTimeMillis());
            }
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!participants.contains(p.getUniqueId()) || state != BwState.ACTIVE) return;
        e.setCancelled(true);
        Player killer = p.getKiller() != null ? p.getKiller() : resolveRecentAttacker(p.getUniqueId());
        handlePlayerEliminationOrRespawn(p, killer != null ? "убит игроком §e" + killer.getName() : "погиб");
    }

    private Player resolveRecentAttacker(UUID victimId) {
        UUID attackerId = lastDamager.get(victimId);
        Long hitTime = lastDamagedAtMs.get(victimId);
        if (attackerId == null || hitTime == null) return null;
        if (!MinigamesManager.shouldCreditLastAttacker(System.currentTimeMillis(), hitTime, 8_000L)) return null;
        Player attacker = Bukkit.getPlayer(attackerId);
        return (attacker != null && !attacker.getUniqueId().equals(victimId)) ? attacker : null;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        removePlayer(e.getPlayer());
    }

    private void handlePlayerEliminationOrRespawn(Player p, String reason) {
        UUID id = p.getUniqueId();
        BwTeam team = playerTeams.get(id);
        if (team == null) return;

        boolean hasBed = Boolean.TRUE.equals(bedAlive.get(team));
        p.getInventory().clear();
        p.setGameMode(GameMode.SPECTATOR);
        if (layout != null) p.teleport(layout.spectatorSpawn);

        if (hasBed) {
            pickaxeTier.put(id, downgradeToolOnDeath(pickaxeTier.getOrDefault(id, 0)));
            axeTier.put(id, downgradeToolOnDeath(axeTier.getOrDefault(id, 0)));
            respawningPlayers.add(id);
            broadcast("§7☠ " + team.displayName + " §f" + p.getName() + " §7" + reason + " §8(возрождение через 5 сек)");
            p.sendTitle("§cВы погибли!", "§eВозрождение через 5 сек...", 5, 80, 10);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                respawningPlayers.remove(id);
                if (state != BwState.ACTIVE || !alivePlayers.contains(id)) return;
                Player pl = Bukkit.getPlayer(id);
                if (pl == null) return;
                equipForSpawn(pl, team);
                pl.teleport(layout.bases.get(team).spawnLoc);
                pl.sendTitle("§a✔ Возрождение!", "§7Защищай кровать!", 5, 30, 10);
                pl.playSound(pl.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.2f);
            }, 100L);
        } else {
            alivePlayers.remove(id);
            broadcast("§b§lFINAL KILL! §7" + team.displayName + " §f" + p.getName() + " §7" + reason + " и выбывает!");
            p.sendTitle("§c§lFINAL KILL!", "§7Ваша кровать была сломана", 5, 60, 15);
            checkWinCondition();
        }
    }

    private void checkWinCondition() {
        if (state != BwState.ACTIVE) return;
        Map<BwTeam, Integer> counts = new EnumMap<>(BwTeam.class);
        for (UUID id : alivePlayers) {
            if (Bukkit.getPlayer(id) == null) continue;
            BwTeam t = playerTeams.get(id);
            if (t != null) counts.merge(t, 1, Integer::sum);
        }
        // Если играли 2+ команды и осталась 1 — победа!
        Set<BwTeam> startedTeams = new HashSet<>(playerTeams.values());
        if (startedTeams.size() >= 2) {
            BwTeam winner = findWinningTeam(counts);
            if (winner != null || counts.isEmpty()) {
                finishMatch(winner);
            }
        } else if (counts.isEmpty()) {
            resetMatchState();
        }
    }

    private void finishMatch(BwTeam winner) {
        if (state == BwState.ENDING) return;
        state = BwState.ENDING;
        final int token = ++matchToken;
        String winText = winner != null ? winner.displayName : "§7Ничья";
        BedWarsArenaBuilder.BedWarsTheme[] allThemes = BedWarsArenaBuilder.BedWarsTheme.values();
        BedWarsArenaBuilder.BedWarsTheme nextTheme = allThemes[(currentTheme.ordinal() + 1) % allThemes.length];
        broadcast("§6§l🏆 ПОБЕДА В BEDWARS: " + winText + "§6§l! §7(Следующая карта: " + nextTheme.displayName + "§7 через 6 сек)");
        List<UUID> snapshot = new ArrayList<>(participants);
        for (UUID id : snapshot) {
            Player pl = Bukkit.getPlayer(id);
            if (pl == null) continue;
            if (winner != null && playerTeams.get(id) == winner) {
                hub.recordWin(pl);
                pl.sendTitle("§6§l🏆 ПОБЕДА!", winner.displayName + " §eпобедили в BedWars!", 5, 70, 15);
                pl.playSound(pl.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                spawnFirework(pl.getLocation());
            } else {
                pl.sendTitle("§eМатч завершён", "§7Победили: " + winText, 5, 60, 15);
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (token != matchToken) return;
            resetMatchState();
            for (UUID id : snapshot) {
                Player pl = Bukkit.getPlayer(id);
                if (pl != null && pl.isOnline() && hub.getPlayerMode(id) == MinigamesManager.Mode.BEDWARS) {
                    joinBedWars(pl, nextTheme);
                }
            }
        }, 120L);
    }

    private void resetMatchState() {
        matchToken++;
        state = BwState.IDLE;
        countdown = 0;
        halfSecondTicks = 0;
        if (mainTask != null) {
            mainTask.cancel();
            mainTask = null;
        }
        participants.clear();
        playerTeams.clear();
        alivePlayers.clear();
        respawningPlayers.clear();
        permanentArmor.clear();
        permanentShears.clear();
        pickaxeTier.clear();
        axeTier.clear();
        playerPlacedBlocks.clear();
        lastDamager.clear();
        lastDamagedAtMs.clear();
    }

    private static void replaceSwordInInventory(Player p, ItemStack newSword) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it != null && it.getType() == Material.WOODEN_SWORD) {
                inv.setItem(i, newSword);
                return;
            }
        }
        inv.addItem(newSword);
    }

    private static ItemStack createPickaxeForTier(int tier) {
        return switch (tier) {
            case 1 -> SkyWarsLootAndKits.enchant(new ItemStack(Material.WOODEN_PICKAXE), Enchantment.EFFICIENCY, 1);
            case 2 -> SkyWarsLootAndKits.enchant(new ItemStack(Material.IRON_PICKAXE), Enchantment.EFFICIENCY, 2);
            case 3 -> SkyWarsLootAndKits.enchant(new ItemStack(Material.GOLDEN_PICKAXE), Enchantment.EFFICIENCY, 3);
            default -> SkyWarsLootAndKits.enchant(new ItemStack(Material.DIAMOND_PICKAXE), Enchantment.EFFICIENCY, 3);
        };
    }

    private static ItemStack createAxeForTier(int tier) {
        return switch (tier) {
            case 1 -> SkyWarsLootAndKits.enchant(new ItemStack(Material.WOODEN_AXE), Enchantment.EFFICIENCY, 1);
            case 2 -> SkyWarsLootAndKits.enchant(new ItemStack(Material.STONE_AXE), Enchantment.EFFICIENCY, 1);
            case 3 -> SkyWarsLootAndKits.enchant(new ItemStack(Material.IRON_AXE), Enchantment.EFFICIENCY, 2);
            default -> SkyWarsLootAndKits.enchant(new ItemStack(Material.DIAMOND_AXE), Enchantment.EFFICIENCY, 3);
        };
    }

    private static ItemStack pickaxeShopIcon(int curTier) {
        return switch (curTier) {
            case 0 -> shopIcon(Material.WOODEN_PICKAXE, 1, "§6Кирка ур. 1 (Деревянная Эфф. I)", "§7Цена: §f10 Железа", "§8Улучшается до Алмазной (ломает обсидиан)!");
            case 1 -> shopIcon(Material.IRON_PICKAXE, 1, "§fКирка ур. 2 (Железная Эфф. II)", "§7Цена: §f10 Железа");
            case 2 -> shopIcon(Material.GOLDEN_PICKAXE, 1, "§eКирка ур. 3 (Золотая Эфф. III)", "§7Цена: §63 Золота");
            case 3 -> shopIcon(Material.DIAMOND_PICKAXE, 1, "§b§lКирка ур. 4 (Алмазная Эфф. III)", "§7Цена: §66 Золота", "§a✔ Ломает Обсидиан!");
            default -> shopIcon(Material.DIAMOND_PICKAXE, 1, "§a✔ Кирка: МАКСИМУМ (Алмазная Эфф. III)", "§7Уже куплен максимальный уровень!");
        };
    }

    private static ItemStack axeShopIcon(int curTier) {
        return switch (curTier) {
            case 0 -> shopIcon(Material.WOODEN_AXE, 1, "§6Топор ур. 1 (Деревянный Эфф. I)", "§7Цена: §f10 Железа", "§8Улучшается до Алмазного!");
            case 1 -> shopIcon(Material.STONE_AXE, 1, "§7Топор ур. 2 (Каменный Эфф. I)", "§7Цена: §f10 Железа");
            case 2 -> shopIcon(Material.IRON_AXE, 1, "§fТопор ур. 3 (Железный Эфф. II)", "§7Цена: §63 Золота");
            case 3 -> shopIcon(Material.DIAMOND_AXE, 1, "§b§lТопор ур. 4 (Алмазный Эфф. III)", "§7Цена: §66 Золота");
            default -> shopIcon(Material.DIAMOND_AXE, 1, "§a✔ Топор: МАКСИМУМ (Алмазный Эфф. III)", "§7Уже куплен максимальный уровень!");
        };
    }

    private static void replaceToolsInInventory(Player p, String suffix, ItemStack newTool) {
        Inventory inv = p.getInventory();
        int firstSlot = -1;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it != null && it.getType().name().endsWith(suffix)) {
                if (firstSlot < 0) firstSlot = i;
                inv.setItem(i, null);
            }
        }
        if (firstSlot >= 0) {
            inv.setItem(firstSlot, newTool);
        } else {
            inv.addItem(newTool);
        }
    }

    private BwTeam findBedOwner(Location loc) {
        if (layout == null) return null;
        for (Map.Entry<BwTeam, BedWarsArenaBuilder.TeamBase> e : layout.bases.entrySet()) {
            BedWarsArenaBuilder.TeamBase b = e.getValue();
            if (sameBlock(loc, b.bedHeadLoc) || sameBlock(loc, b.bedFootLoc)) {
                return e.getKey();
            }
        }
        return null;
    }

    private static boolean sameBlock(Location a, Location b) {
        return a.getBlockX() == b.getBlockX() && a.getBlockY() == b.getBlockY() && a.getBlockZ() == b.getBlockZ();
    }

    private void broadcast(String msg) {
        for (UUID id : participants) {
            Player pl = Bukkit.getPlayer(id);
            if (pl != null) pl.sendMessage(msg);
        }
    }

    private void broadcastTeam(BwTeam team, String msg) {
        for (UUID id : participants) {
            if (playerTeams.get(id) != team) continue;
            Player pl = Bukkit.getPlayer(id);
            if (pl != null) pl.sendMessage(msg);
        }
    }

    private static ItemStack maybeSharp(ItemStack sword, boolean sharp) {
        return sharp ? SkyWarsLootAndKits.enchant(sword, Enchantment.SHARPNESS, 1) : sword;
    }

    private static ItemStack coloredLeather(Material mat, Color color) {
        ItemStack stack = new ItemStack(mat);
        if (stack.getItemMeta() instanceof LeatherArmorMeta meta) {
            meta.setColor(color);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static ItemStack icon(Material mat, String name, String... lore) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore != null && lore.length > 0) meta.setLore(Arrays.asList(lore));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static ItemStack shopIcon(Material mat, int amount, String name, String... lore) {
        ItemStack s = icon(mat, name, lore);
        s.setAmount(amount);
        return s;
    }

    private void spawnFirework(Location loc) {
        if (loc.getWorld() == null) return;
        Firework fw = (Firework) loc.getWorld().spawnEntity(loc, EntityType.FIREWORK_ROCKET);
        FireworkMeta fm = fw.getFireworkMeta();
        fm.addEffect(FireworkEffect.builder().withColor(Color.RED, Color.YELLOW, Color.AQUA)
                .with(FireworkEffect.Type.BALL_LARGE).withFlicker().withTrail().build());
        fm.setPower(1);
        fw.setFireworkMeta(fm);
    }
}
