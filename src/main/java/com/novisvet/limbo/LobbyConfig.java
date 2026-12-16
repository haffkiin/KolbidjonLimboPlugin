package com.novisvet.limbo;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Единая настройка минимального количества игроков для всех мини-игр.
 * Позволяет игрокам прямо в меню /games или в лобби игры выставить нужное число игроков (1..8)
 * и спокойно дожидаться друзей перед стартом матча.
 */
public class LobbyConfig {

    private static final int[] PRESETS = {1, 2, 3, 4, 6, 8};
    private final Map<String, Integer> minPlayersByGame = new HashMap<>();

    public int getMinPlayers(String gameKey) {
        if (gameKey == null) return 2;
        return minPlayersByGame.getOrDefault(gameKey.toLowerCase(Locale.ROOT), 2);
    }

    public void setMinPlayers(String gameKey, int count) {
        if (gameKey == null) return;
        int clamped = Math.max(1, Math.min(8, count));
        minPlayersByGame.put(gameKey.toLowerCase(Locale.ROOT), clamped);
    }

    public int cycleMinPlayers(String gameKey) {
        int cur = getMinPlayers(gameKey);
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i] == cur) {
                int next = PRESETS[(i + 1) % PRESETS.length];
                setMinPlayers(gameKey, next);
                return next;
            }
        }
        setMinPlayers(gameKey, 2);
        return 2;
    }

    public static boolean canStart(int currentPlayers, int minPlayers) {
        return currentPlayers >= Math.max(1, minPlayers);
    }

    public static String formatWaitingBar(String gameName, int current, int minPlayers) {
        if (canStart(current, minPlayers)) {
            return "§a✔ " + gameName + " §8| §fИгроков: §a" + current + "/" + minPlayers + " §8| §eЗапуск!";
        }
        return "§e⏳ " + gameName + " §8| §fОжидание игроков: §e" + current + "§7/§f" + minPlayers
                + " §8| §7Настроить: §b[Слот 5] §8| §7Старт: §a[Слот 8]";
    }
}
