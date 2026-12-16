package com.novisvet.limbo;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Красивые индивидуальные Scoreboard'ы для каждой мини-игры.
 * Полностью скрывает счётчик "Level" от Паркур-Пирамиды во всех мини-играх
 * и возвращает его только при переходе обратно в Паркур.
 */
public final class GameScoreboardManager {

    private static final String[] UNIQUE_PADS = {
            "§0", "§1", "§2", "§3", "§4", "§5", "§6", "§7", "§8", "§9", "§a", "§b", "§c", "§d", "§e", "§f"
    };

    private GameScoreboardManager() {}

    /**
     * Чистая тестируемая функция: делает все строки Scoreboard уникальными (чтобы одинаковые разделители не склеивались)
     * и обрезает до безопасной длины 40 символов.
     */
    public static List<String> prepareUniqueLines(List<String> rawLines) {
        List<String> result = new ArrayList<>();
        if (rawLines == null) return result;
        int limit = Math.min(rawLines.size(), 15);
        for (int i = 0; i < limit; i++) {
            String line = rawLines.get(i);
            if (line == null) line = "";
            if (line.length() > 38) line = line.substring(0, 38);
            String candidate = line;
            if (result.contains(candidate)) {
                candidate = line + UNIQUE_PADS[i % UNIQUE_PADS.length];
            }
            result.add(candidate);
        }
        return result;
    }

    public static void show(Player p, String title, List<String> lines) {
        if (p == null || !p.isOnline()) return;
        ScoreboardManager mgr = Bukkit.getScoreboardManager();
        if (mgr == null) return;
        Scoreboard sb = p.getScoreboard();
        Objective obj = (sb != null && sb != mgr.getMainScoreboard()) ? sb.getObjective("limbo_game") : null;
        if (obj == null) {
            sb = mgr.getNewScoreboard();
            obj = sb.registerNewObjective("limbo_game", Criteria.DUMMY, title);
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            p.setScoreboard(sb);
        } else {
            if (!title.equals(obj.getDisplayName())) {
                obj.setDisplayName(title);
            }
            for (String entry : new ArrayList<>(sb.getEntries())) {
                sb.resetScores(entry);
            }
        }

        List<String> prepared = prepareUniqueLines(lines);
        int score = prepared.size();
        for (String line : prepared) {
            obj.getScore(line).setScore(score--);
        }
    }

    public static void restoreParkourScoreboard(Player p) {
        if (p == null || !p.isOnline()) return;
        ScoreboardManager mgr = Bukkit.getScoreboardManager();
        if (mgr != null) {
            p.setScoreboard(mgr.getMainScoreboard());
        }
    }
}
