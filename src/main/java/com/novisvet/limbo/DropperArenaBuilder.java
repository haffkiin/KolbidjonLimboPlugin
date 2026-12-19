package com.novisvet.limbo;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Процедурный строитель отдельной карты паркура «Дроппер» (10 тематических шахт).
 * Строится в пустом мире world_minigames по X=5500 (полностью изолировано от всех мини-игр и Parkour Pyramid).
 * Никаких датапаков, никаких командных блоков, ноль конфликтов с world_parkour.
 */
public final class DropperArenaBuilder {

    public static final int ORIGIN_X = 5500;
    public static final int ORIGIN_Z = 0;
    public static final int LEVEL_SPACING_Z = 40;
    public static final int SHAFT_RADIUS = 9;
    public static final int TOP_Y = 176;
    public static final int BOTTOM_Y = 80;

    public enum LayerPattern {
        RING,
        CROSS_BARS,
        OFFSET_PLATFORM,
        DIAGONAL_WALLS
    }

    public record DropperLevel(
            int number,
            String name,
            String difficulty,
            Material icon,
            Material wallA,
            Material wallB,
            Material obstacleA,
            Material obstacleB,
            Material lightBlock,
            int poolHalfSize,
            int layerCount
    ) {}

    public record ObstacleLayer(
            int y,
            LayerPattern pattern,
            int offsetX,
            int offsetZ,
            int gapHalf
    ) {}

    public static final List<DropperLevel> LEVELS = List.of(
            new DropperLevel(1, "§b❄ Ледяной Колодец", "§aОчень легко", Material.BLUE_ICE,
                    Material.SNOW_BLOCK, Material.PACKED_ICE, Material.BLUE_ICE, Material.LIGHT_BLUE_STAINED_GLASS, Material.SEA_LANTERN, 3, 6),
            new DropperLevel(2, "§2🌲 Хвойная Шахта", "§aОчень легко", Material.SPRUCE_LOG,
                    Material.SPRUCE_PLANKS, Material.SPRUCE_LOG, Material.MOSS_BLOCK, Material.SPRUCE_LEAVES, Material.LANTERN, 3, 6),
            new DropperLevel(3, "§d🍬 Карамельная Труба", "§aЛегко", Material.PINK_CONCRETE,
                    Material.RED_CONCRETE, Material.WHITE_CONCRETE, Material.PINK_STAINED_GLASS, Material.MAGENTA_CONCRETE, Material.GLOWSTONE, 3, 6),
            new DropperLevel(4, "§3🌊 Океанская Бездна", "§aЛегко", Material.PRISMARINE_BRICKS,
                    Material.PRISMARINE_BRICKS, Material.DARK_PRISMARINE, Material.CYAN_STAINED_GLASS, Material.WARPED_PLANKS, Material.SEA_LANTERN, 3, 6),
            new DropperLevel(5, "§c🔥 Незеритовый Вулкан", "§aЛегко", Material.MAGMA_BLOCK,
                    Material.NETHER_BRICKS, Material.BASALT, Material.RED_STAINED_GLASS, Material.ORANGE_CONCRETE, Material.SHROOMLIGHT, 3, 7),
            new DropperLevel(6, "§c🍄 Грибной Провал", "§aЛегко", Material.RED_MUSHROOM_BLOCK,
                    Material.MUSHROOM_STEM, Material.RED_MUSHROOM_BLOCK, Material.BROWN_MUSHROOM_BLOCK, Material.WHITE_WOOL, Material.SHROOMLIGHT, 3, 7),
            new DropperLevel(7, "§b⚡ Неоновый Туннель", "§eСредне", Material.CYAN_CONCRETE,
                    Material.BLACK_CONCRETE, Material.GRAY_CONCRETE, Material.CYAN_CONCRETE, Material.MAGENTA_CONCRETE, Material.SEA_LANTERN, 2, 7),
            new DropperLevel(8, "§f☁ Облачный Каскад", "§eСредне", Material.QUARTZ_BLOCK,
                    Material.QUARTZ_BLOCK, Material.LIGHT_BLUE_CONCRETE, Material.WHITE_WOOL, Material.LIGHT_BLUE_STAINED_GLASS, Material.GLOWSTONE, 2, 7),
            new DropperLevel(9, "§e🏛 Древний Храм", "§eСредне", Material.CHISELED_SANDSTONE,
                    Material.SANDSTONE, Material.CUT_SANDSTONE, Material.GOLD_BLOCK, Material.ORANGE_TERRACOTTA, Material.GLOWSTONE, 2, 8),
            new DropperLevel(10, "§6🎄 Новогодняя Звезда", "§eСредне", Material.GOLD_BLOCK,
                    Material.GREEN_CONCRETE, Material.RED_CONCRETE, Material.GOLD_BLOCK, Material.DARK_OAK_PLANKS, Material.GLOWSTONE, 2, 8)
    );

    private static final Set<Integer> builtLevels = new HashSet<>();

    private DropperArenaBuilder() {}

    public static int levelCenterZ(int index) {
        return ORIGIN_Z + index * LEVEL_SPACING_Z;
    }

    public static Location levelSpawn(World w, int index) {
        int cz = levelCenterZ(index);
        // Стартовый балкон у северной стены (-Z), игрок смотрит прямо вниз в открытую шахту и видит воду
        return new Location(w, ORIGIN_X + 0.5, TOP_Y + 1.0, cz - SHAFT_RADIUS + 2.5, 0.0f, 45.0f);
    }

    public static boolean isPoolCell(DropperLevel lvl, int dx, int dz) {
        if (lvl == null) return false;
        return Math.abs(dx) <= lvl.poolHalfSize() && Math.abs(dz) <= lvl.poolHalfSize();
    }

    public static List<ObstacleLayer> planLayers(int index) {
        int safeIdx = Math.max(0, Math.min(LEVELS.size() - 1, index));
        DropperLevel lvl = LEVELS.get(safeIdx);
        int count = Math.max(6, lvl.layerCount());
        int startY = TOP_Y - 10;
        int endY = BOTTOM_Y + 12;
        int span = startY - endY;
        List<ObstacleLayer> layers = new ArrayList<>(count);
        LayerPattern[] patterns = LayerPattern.values();
        for (int i = 0; i < count; i++) {
            int y = startY - (i * span) / Math.max(1, count - 1);
            LayerPattern pattern = patterns[(safeIdx + i) % patterns.length];
            int shiftPhase = (safeIdx * 3 + i * 2) % 4;
            int ox = switch (shiftPhase) {
                case 0 -> -3;
                case 1 -> 3;
                case 2 -> 0;
                default -> (i % 2 == 0) ? -2 : 2;
            };
            int oz = switch ((shiftPhase + 1) % 4) {
                case 0 -> 2;
                case 1 -> -2;
                case 2 -> 0;
                default -> (i % 2 == 0) ? 3 : -3;
            };
            // Чем выше уровень — тем уже окно, но всегда минимум 2 клетки полуширины (проход 5×5)
            int gapHalf = lvl.number() <= 3 ? 3 : (lvl.number() <= 7 ? 2 : 2);
            layers.add(new ObstacleLayer(y, pattern, ox, oz, gapHalf));
        }
        return layers;
    }

    /**
     * Чистая детерминированная функция блока препятствия на слое.
     * Возвращает null для пустого (проходимого) воздуха.
     */
    public static Material obstacleBlockAt(DropperLevel lvl, ObstacleLayer layer, int dx, int dz) {
        if (lvl == null || layer == null) return null;
        int maxInterior = SHAFT_RADIUS - 1;
        if (Math.abs(dx) > maxInterior || Math.abs(dz) > maxInterior) return null;

        boolean useAlt = ((dx + dz) & 1) == 0;
        Material mat = useAlt ? lvl.obstacleA() : lvl.obstacleB();
        int g = layer.gapHalf();

        return switch (layer.pattern()) {
            case RING -> {
                int r = Math.max(Math.abs(dx - layer.offsetX() / 2), Math.abs(dz - layer.offsetZ() / 2));
                if (r <= g) yield null;
                if (r >= maxInterior - 1) yield mat;
                if (r == g + 1 && ((Math.abs(dx) + Math.abs(dz)) % 3 == 0)) yield lvl.lightBlock();
                if (r >= g + 2 && r <= g + 3) yield mat;
                yield null;
            }
            case CROSS_BARS -> {
                boolean onBarX = Math.abs(dx - layer.offsetX() / 2) <= 1;
                boolean onBarZ = Math.abs(dz - layer.offsetZ() / 2) <= 1;
                // В центре креста всегда оставляем окно, либо широкие проходы по углам
                if (onBarX && Math.abs(dz - layer.offsetZ()) <= g) yield null;
                if (onBarZ && Math.abs(dx - layer.offsetX()) <= g) yield null;
                if (onBarX || onBarZ) yield mat;
                yield null;
            }
            case OFFSET_PLATFORM -> {
                // Крупная площадка со смещением, всегда оставляющая широкий спуск с противоположной стороны
                int px = layer.offsetX();
                int pz = layer.offsetZ();
                boolean inHole = Math.abs(dx + px / 2) <= g && Math.abs(dz + pz / 2) <= g;
                if (inHole) yield null;
                if (Math.abs(dx - px) <= 3 && Math.abs(dz - pz) <= 3) yield mat;
                if (Math.abs(dx) == 5 && Math.abs(dz) <= 2) yield lvl.lightBlock();
                yield null;
            }
            case DIAGONAL_WALLS -> {
                int diag = dx + dz;
                int shift = layer.offsetX();
                // Оставляем широкую диагональную полосу воздуха
                if (Math.abs(diag - shift) <= g) yield null;
                if (Math.abs(diag - shift) == g + 1 || Math.abs(diag - shift) == g + 2) {
                    yield ((dx * dz) % 5 == 0) ? lvl.lightBlock() : mat;
                }
                yield null;
            }
        };
    }

    public static void ensureLevelBuilt(World w, int index) {
        if (w == null || index < 0 || index >= LEVELS.size()) return;
        if (builtLevels.contains(index)) return;
        builtLevels.add(index);
        buildLevel(w, index);
    }

    public static void resetBuiltCache() {
        builtLevels.clear();
    }

    private static void buildLevel(World w, int index) {
        DropperLevel lvl = LEVELS.get(index);
        int cx = ORIGIN_X;
        int cz = levelCenterZ(index);
        int r = SHAFT_RADIUS;

        // 1. Внешние стены шахты с полосами подсветки по углам (очищаем интерьер)
        for (int y = BOTTOM_Y - 2; y <= TOP_Y + 6; y++) {
            boolean stripe = (y % 4 == 0);
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    boolean wall = (Math.abs(dx) == r || Math.abs(dz) == r);
                    Block b = w.getBlockAt(cx + dx, y, cz + dz);
                    if (wall) {
                        boolean corner = (Math.abs(dx) == r && Math.abs(dz) == r);
                        if (y > TOP_Y + 1) {
                            b.setType(Material.BARRIER, false);
                        } else if (corner && stripe) {
                            b.setType(lvl.lightBlock(), false);
                        } else {
                            b.setType(stripe ? lvl.wallB() : lvl.wallA(), false);
                        }
                    } else if (y > BOTTOM_Y) {
                        b.setType(Material.AIR, false);
                    }
                }
            }
        }

        // 2. Дно шахты + подсвеченный бассейн воды
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                boolean pool = isPoolCell(lvl, dx, dz);
                w.getBlockAt(cx + dx, BOTTOM_Y - 2, cz + dz).setType(pool ? lvl.lightBlock() : lvl.wallB(), false);
                w.getBlockAt(cx + dx, BOTTOM_Y - 1, cz + dz).setType(pool ? Material.WATER : lvl.wallA(), false);
                w.getBlockAt(cx + dx, BOTTOM_Y, cz + dz).setType(pool ? Material.WATER : lvl.wallB(), false);
                if (!pool && (Math.abs(dx) == lvl.poolHalfSize() + 1 || Math.abs(dz) == lvl.poolHalfSize() + 1)
                        && Math.abs(dx) <= lvl.poolHalfSize() + 1 && Math.abs(dz) <= lvl.poolHalfSize() + 1) {
                    w.getBlockAt(cx + dx, BOTTOM_Y, cz + dz).setType(lvl.lightBlock(), false);
                }
            }
        }

        // 3. Слои препятствий внутри шахты
        List<ObstacleLayer> layers = planLayers(index);
        for (ObstacleLayer layer : layers) {
            for (int dx = -r + 1; dx <= r - 1; dx++) {
                for (int dz = -r + 1; dz <= r - 1; dz++) {
                    Material m = obstacleBlockAt(lvl, layer, dx, dz);
                    if (m != null) {
                        w.getBlockAt(cx + dx, layer.y(), cz + dz).setType(m, false);
                    }
                }
            }
        }

        // 4. Стартовый балкон у северной стены (-Z) + светящаяся арка
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -r + 1; dz <= -r + 3; dz++) {
                Block floor = w.getBlockAt(cx + dx, TOP_Y, cz + dz);
                floor.setType(Math.abs(dx) == 3 ? lvl.lightBlock() : Material.QUARTZ_BLOCK, false);
                // Перила по бокам стартового балкона
                if (Math.abs(dx) == 3) {
                    w.getBlockAt(cx + dx, TOP_Y + 1, cz + dz).setType(Material.LIGHT_BLUE_STAINED_GLASS, false);
                }
            }
        }
        // Тонкий стеклянный бортик с подсветкой на краю прыжка (игрок легко перешагивает или прыгает вперёд)
        for (int dx = -2; dx <= 2; dx++) {
            w.getBlockAt(cx + dx, TOP_Y, cz - r + 4).setType(lvl.lightBlock(), false);
        }
        // Крыша над стартовым балконом (защита и уют)
        for (int dx = -3; dx <= 3; dx++) {
            w.getBlockAt(cx + dx, TOP_Y + 4, cz - r + 1).setType(lvl.wallB(), false);
        }
    }
}
