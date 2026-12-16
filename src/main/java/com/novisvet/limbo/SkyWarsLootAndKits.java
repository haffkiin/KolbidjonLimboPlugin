package com.novisvet.limbo;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * CubeCraft-стиль лута (Basic / Normal / Overpowered), модификаторы (Standard / Double HP / Low Gravity)
 * и 6 китов для SkyWars.
 */
public final class SkyWarsLootAndKits {

    private SkyWarsLootAndKits() {}

    public enum LootTier {
        BASIC("§7Basic (Хардкор)", Material.WOODEN_SWORD),
        NORMAL("§eNormal (Классика)", Material.IRON_SWORD),
        OVERPOWERED("§c§lOverpowered (CubeCraft OP!)", Material.NETHERITE_SWORD);

        public final String displayName;
        public final Material icon;

        LootTier(String displayName, Material icon) {
            this.displayName = displayName;
            this.icon = icon;
        }
    }

    public enum GameModifier {
        STANDARD("§aСтандарт (20 HP)", Material.APPLE),
        DOUBLE_HEALTH("§c❤ Двойное здоровье (40 HP)", Material.GOLDEN_APPLE),
        LOW_GRAVITY("§b🪶 Лунная гравитация", Material.FEATHER);

        public final String displayName;
        public final Material icon;

        GameModifier(String displayName, Material icon) {
            this.displayName = displayName;
            this.icon = icon;
        }
    }

    public enum Kit {
        WARRIOR("§c⚔ Воин", "§7Меч, щит и железный нагрудник", Material.IRON_SWORD),
        BUILDER("§e🧱 Строитель", "§764 блока, кирка и топор для быстрого раша", Material.OAK_PLANKS),
        ARCHER("§a🏹 Лучник", "§7Лук, 16 стрел и зелье скорости", Material.BOW),
        WIND_MASTER("§b💨 Ветродуй (26.2)", "§716 зарядов ветра и топор для сбросов", Material.WIND_CHARGE),
        ALCHEMIST("§d🧪 Алхимик", "§7Зелья скорости, регенерации и исцеления", Material.SPLASH_POTION),
        ENDERMAN("§5🪄 Эндермен", "§72 эндер-жемчуга и сапоги Невесомость III", Material.ENDER_PEARL),
        SNOWMAN("§f☃ Снеговик", "§732 снежка, 32 льда и ледяной шлем Защита II", Material.SNOWBALL),
        BERSERK("§4🪓 Берсерк", "§7Железный топор, золотое яблоко и зелье силы", Material.IRON_AXE);

        public final String displayName;
        public final String lore;
        public final Material icon;

        Kit(String displayName, String lore, Material icon) {
            this.displayName = displayName;
            this.lore = lore;
            this.icon = icon;
        }
    }

    public static LootTier resolveLootVote(Map<UUID, LootTier> votes) {
        if (votes == null || votes.isEmpty()) return LootTier.NORMAL;
        EnumMap<LootTier, Integer> counts = new EnumMap<>(LootTier.class);
        for (LootTier t : votes.values()) {
            if (t != null) counts.merge(t, 1, Integer::sum);
        }
        LootTier best = LootTier.NORMAL;
        int bestCount = -1;
        for (LootTier t : LootTier.values()) {
            int c = counts.getOrDefault(t, 0);
            if (c > bestCount) {
                bestCount = c;
                best = t;
            }
        }
        return best;
    }

    public static GameModifier resolveModifierVote(Map<UUID, GameModifier> votes) {
        if (votes == null || votes.isEmpty()) return GameModifier.STANDARD;
        EnumMap<GameModifier, Integer> counts = new EnumMap<>(GameModifier.class);
        for (GameModifier m : votes.values()) {
            if (m != null) counts.merge(m, 1, Integer::sum);
        }
        GameModifier best = GameModifier.STANDARD;
        int bestCount = -1;
        for (GameModifier m : GameModifier.values()) {
            int c = counts.getOrDefault(m, 0);
            if (c > bestCount) {
                bestCount = c;
                best = m;
            }
        }
        return best;
    }

    public static void giveKit(Player p, Kit kit) {
        if (kit == null) kit = Kit.WARRIOR;
        switch (kit) {
            case WARRIOR -> {
                p.getInventory().addItem(new ItemStack(Material.STONE_SWORD));
                p.getInventory().addItem(new ItemStack(Material.SHIELD));
                p.getInventory().setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
                p.getInventory().addItem(new ItemStack(Material.COOKED_BEEF, 8));
            }
            case BUILDER -> {
                p.getInventory().addItem(new ItemStack(Material.OAK_PLANKS, 64));
                p.getInventory().addItem(new ItemStack(Material.IRON_PICKAXE));
                p.getInventory().addItem(new ItemStack(Material.STONE_AXE));
                p.getInventory().addItem(new ItemStack(Material.COOKED_BEEF, 8));
            }
            case ARCHER -> {
                p.getInventory().addItem(enchant(new ItemStack(Material.BOW), Enchantment.POWER, 1));
                p.getInventory().addItem(new ItemStack(Material.ARROW, 16));
                p.getInventory().addItem(potion(Material.POTION, PotionType.SWIFTNESS));
                p.getInventory().addItem(new ItemStack(Material.COOKED_BEEF, 6));
            }
            case WIND_MASTER -> {
                p.getInventory().addItem(new ItemStack(Material.WIND_CHARGE, 16));
                p.getInventory().addItem(new ItemStack(Material.IRON_AXE));
                p.getInventory().addItem(new ItemStack(Material.OAK_PLANKS, 24));
                p.getInventory().addItem(new ItemStack(Material.COOKED_BEEF, 6));
            }
            case ALCHEMIST -> {
                p.getInventory().addItem(new ItemStack(Material.STONE_SWORD));
                p.getInventory().addItem(potion(Material.SPLASH_POTION, PotionType.SWIFTNESS));
                p.getInventory().addItem(potion(Material.SPLASH_POTION, PotionType.REGENERATION));
                p.getInventory().addItem(potion(Material.SPLASH_POTION, PotionType.HEALING));
                p.getInventory().addItem(new ItemStack(Material.COOKED_BEEF, 6));
            }
            case ENDERMAN -> {
                p.getInventory().addItem(new ItemStack(Material.ENDER_PEARL, 2));
                p.getInventory().addItem(new ItemStack(Material.STONE_SWORD));
                p.getInventory().setBoots(enchant(new ItemStack(Material.IRON_BOOTS), Enchantment.FEATHER_FALLING, 3));
                p.getInventory().addItem(new ItemStack(Material.COOKED_BEEF, 6));
            }
            case SNOWMAN -> {
                p.getInventory().addItem(new ItemStack(Material.STONE_SWORD));
                p.getInventory().addItem(new ItemStack(Material.SNOWBALL, 16));
                p.getInventory().addItem(new ItemStack(Material.SNOWBALL, 16));
                p.getInventory().addItem(new ItemStack(Material.PACKED_ICE, 32));
                p.getInventory().setHelmet(enchant(new ItemStack(Material.IRON_HELMET), Enchantment.PROTECTION, 2));
                p.getInventory().addItem(new ItemStack(Material.COOKED_BEEF, 6));
            }
            case BERSERK -> {
                p.getInventory().addItem(new ItemStack(Material.IRON_AXE));
                p.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, 1));
                p.getInventory().addItem(potion(Material.POTION, PotionType.STRENGTH));
                p.getInventory().addItem(new ItemStack(Material.COOKED_BEEF, 8));
            }
        }
    }

    public static void fillChest(Inventory inv, LootTier tier, boolean isMid, Random rnd) {
        inv.clear();
        List<ItemStack> items = new ArrayList<>();
        switch (tier) {
            case BASIC -> fillBasic(items, isMid, rnd);
            case NORMAL -> fillNormal(items, isMid, rnd);
            case OVERPOWERED -> fillOverpowered(items, isMid, rnd);
        }
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) slots.add(i);
        Collections.shuffle(slots, rnd);
        int limit = Math.min(items.size(), slots.size());
        for (int i = 0; i < limit; i++) {
            inv.setItem(slots.get(i), items.get(i));
        }
    }

    private static void fillBasic(List<ItemStack> out, boolean mid, Random r) {
        out.add(new ItemStack(Material.OAK_PLANKS, mid ? 32 : 16 + r.nextInt(16)));
        out.add(new ItemStack(Material.COOKED_BEEF, 4 + r.nextInt(5)));
        if (mid) {
            out.add(new ItemStack(r.nextBoolean() ? Material.IRON_SWORD : Material.STONE_SWORD));
            out.add(new ItemStack(pick(r, Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS)));
            if (r.nextDouble() < 0.6) out.add(new ItemStack(Material.GOLDEN_APPLE, 1 + r.nextInt(2)));
            if (r.nextDouble() < 0.5) out.add(new ItemStack(Material.BOW));
            if (r.nextDouble() < 0.6) out.add(new ItemStack(Material.ARROW, 12));
            if (r.nextDouble() < 0.4) out.add(new ItemStack(Material.ENDER_PEARL, 1));
        } else {
            out.add(new ItemStack(r.nextBoolean() ? Material.STONE_SWORD : Material.WOODEN_SWORD));
            out.add(new ItemStack(pick(r, Material.LEATHER_HELMET, Material.LEATHER_CHESTPLATE, Material.CHAINMAIL_LEGGINGS, Material.CHAINMAIL_BOOTS)));
            if (r.nextDouble() < 0.5) out.add(new ItemStack(Material.SNOWBALL, 8));
            if (r.nextDouble() < 0.4) out.add(new ItemStack(Material.STONE_PICKAXE));
            if (r.nextDouble() < 0.35) out.add(new ItemStack(Material.WATER_BUCKET));
        }
    }

    private static void fillNormal(List<ItemStack> out, boolean mid, Random r) {
        out.add(new ItemStack(r.nextBoolean() ? Material.OAK_PLANKS : Material.STONE_BRICKS, mid ? 48 : 24 + r.nextInt(24)));
        out.add(new ItemStack(Material.COOKED_BEEF, 8 + r.nextInt(8)));
        if (mid) {
            out.add(r.nextBoolean()
                    ? enchant(new ItemStack(Material.DIAMOND_SWORD), Enchantment.SHARPNESS, 1)
                    : enchant(new ItemStack(Material.DIAMOND_AXE), Enchantment.SHARPNESS, 1));
            out.add(enchant(new ItemStack(pick(r, Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS)),
                    Enchantment.PROTECTION, 1 + r.nextInt(2)));
            out.add(new ItemStack(Material.GOLDEN_APPLE, 2 + r.nextInt(3)));
            if (r.nextDouble() < 0.65) out.add(new ItemStack(Material.ENDER_PEARL, 1 + r.nextInt(2)));
            if (r.nextDouble() < 0.55) out.add(new ItemStack(Material.WIND_CHARGE, 8 + r.nextInt(8)));
            if (r.nextDouble() < 0.5) out.add(enchant(new ItemStack(Material.BOW), Enchantment.POWER, 2));
            if (r.nextDouble() < 0.5) out.add(new ItemStack(Material.ARROW, 16));
            if (r.nextDouble() < 0.45) out.add(potion(Material.SPLASH_POTION, PotionType.SWIFTNESS));
            if (r.nextDouble() < 0.35) out.add(new ItemStack(Material.TNT, 4));
        } else {
            out.add(r.nextDouble() < 0.35 ? new ItemStack(Material.DIAMOND_SWORD) : new ItemStack(Material.IRON_SWORD));
            out.add(new ItemStack(pick(r, Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS)));
            if (r.nextDouble() < 0.5) out.add(new ItemStack(pick(r, Material.IRON_HELMET, Material.IRON_BOOTS, Material.DIAMOND_BOOTS)));
            if (r.nextDouble() < 0.55) out.add(new ItemStack(Material.GOLDEN_APPLE, 1 + r.nextInt(2)));
            if (r.nextDouble() < 0.5) out.add(new ItemStack(Material.EGG, 12));
            if (r.nextDouble() < 0.4) out.add(new ItemStack(Material.WIND_CHARGE, 6));
            if (r.nextDouble() < 0.45) out.add(new ItemStack(Material.IRON_PICKAXE));
            if (r.nextDouble() < 0.4) out.add(new ItemStack(Material.WATER_BUCKET));
        }
    }

    private static void fillOverpowered(List<ItemStack> out, boolean mid, Random r) {
        out.add(new ItemStack(r.nextBoolean() ? Material.DEEPSLATE_BRICKS : Material.CHERRY_PLANKS, 64));
        out.add(new ItemStack(Material.GOLDEN_CARROT, 16));
        if (mid) {
            if (r.nextDouble() < 0.45) {
                ItemStack mace = new ItemStack(Material.MACE);
                mace = enchant(mace, Enchantment.DENSITY, 2);
                out.add(mace);
            } else {
                ItemStack sw = enchant(new ItemStack(Material.NETHERITE_SWORD), Enchantment.SHARPNESS, 3);
                if (r.nextBoolean()) sw = enchant(sw, Enchantment.FIRE_ASPECT, 1);
                out.add(sw);
            }
            out.add(enchant(new ItemStack(pick(r, Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE, Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS)),
                    Enchantment.PROTECTION, 3 + r.nextInt(2)));
            out.add(new ItemStack(Material.GOLDEN_APPLE, 4 + r.nextInt(4)));
            if (r.nextDouble() < 0.35) out.add(new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 1));
            out.add(new ItemStack(Material.ENDER_PEARL, 3 + r.nextInt(3)));
            out.add(new ItemStack(Material.WIND_CHARGE, 16 + r.nextInt(16)));
            if (r.nextDouble() < 0.5) {
                ItemStack kb = new ItemStack(Material.STICK);
                kb = enchant(kb, Enchantment.KNOCKBACK, 2);
                ItemMeta meta = kb.getItemMeta();
                if (meta != null) {
                    meta.setDisplayName("§c§lПалка-Скидывалка");
                    kb.setItemMeta(meta);
                }
                out.add(kb);
            }
            if (r.nextDouble() < 0.6) {
                ItemStack bow = enchant(new ItemStack(Material.BOW), Enchantment.POWER, 3);
                bow = enchant(bow, Enchantment.PUNCH, 2);
                out.add(bow);
                out.add(new ItemStack(Material.ARROW, 24));
            }
            if (r.nextDouble() < 0.55) out.add(potion(Material.SPLASH_POTION, PotionType.STRONG_SWIFTNESS));
            if (r.nextDouble() < 0.45) out.add(new ItemStack(Material.TOTEM_OF_UNDYING));
        } else {
            out.add(enchant(new ItemStack(Material.DIAMOND_SWORD), Enchantment.SHARPNESS, 2));
            out.add(enchant(new ItemStack(pick(r, Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS)),
                    Enchantment.PROTECTION, 2 + r.nextInt(2)));
            out.add(enchant(new ItemStack(pick(r, Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS)),
                    Enchantment.PROTECTION, 2));
            out.add(new ItemStack(Material.GOLDEN_APPLE, 2 + r.nextInt(3)));
            out.add(new ItemStack(Material.ENDER_PEARL, 1 + r.nextInt(2)));
            out.add(new ItemStack(Material.WIND_CHARGE, 12));
            if (r.nextDouble() < 0.5) out.add(enchant(new ItemStack(Material.DIAMOND_PICKAXE), Enchantment.EFFICIENCY, 3));
            if (r.nextDouble() < 0.5) out.add(potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING));
            if (r.nextDouble() < 0.45) out.add(new ItemStack(Material.WATER_BUCKET));
        }
    }

    public static ItemStack enchant(ItemStack item, Enchantment ench, int level) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.addEnchant(ench, level, true);
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack potion(Material mat, PotionType type) {
        ItemStack stack = new ItemStack(mat);
        if (stack.getItemMeta() instanceof PotionMeta pm) {
            pm.setBasePotionType(type);
            stack.setItemMeta(pm);
        }
        return stack;
    }

    private static Material pick(Random r, Material... mats) {
        return mats[r.nextInt(mats.length)];
    }
}
