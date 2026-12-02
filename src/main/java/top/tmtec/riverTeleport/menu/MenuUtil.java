package top.tmtec.riverTeleport.menu;

import org.bukkit.entity.Player;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Bits shared by the Java Dialog renderer and the Bedrock Form renderer:
 * player listing/paging and value formatting.
 */
public final class MenuUtil {

    /** Max player rows shown on one page of the TPA list. */
    public static final int PAGE_SIZE = 20;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private MenuUtil() {
    }

    /** A minimal snapshot of an online player (name + uuid only — safe cross-region). */
    public record OnlinePlayer(java.util.UUID uuid, String name) {
    }

    /** Online players the viewer can see (excluding the viewer), sorted by name. */
    public static List<OnlinePlayer> visiblePlayers(Player viewer) {
        List<OnlinePlayer> result = new ArrayList<>();
        for (Player p : viewer.getServer().getOnlinePlayers()) {
            if (p.equals(viewer) || !viewer.canSee(p)) {
                continue;
            }
            result.add(new OnlinePlayer(p.getUniqueId(), p.getName()));
        }
        result.sort(Comparator.comparing(OnlinePlayer::name, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    /** Case-insensitive substring filter by name. */
    public static List<OnlinePlayer> filter(List<OnlinePlayer> players, String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            return new ArrayList<>(players);
        }
        String needle = q.toLowerCase(java.util.Locale.ROOT);
        List<OnlinePlayer> result = new ArrayList<>();
        for (OnlinePlayer p : players) {
            if (p.name().toLowerCase(java.util.Locale.ROOT).contains(needle)) {
                result.add(p);
            }
        }
        return result;
    }

    public static int pageCount(int total) {
        return Math.max(1, (int) Math.ceil(total / (double) PAGE_SIZE));
    }

    public static int clampPage(int page, int pages) {
        return Math.max(0, Math.min(page, pages - 1));
    }

    /** The slice of {@code list} shown on {@code page} (0-based). */
    public static <T> List<T> slice(List<T> list, int page) {
        int from = page * PAGE_SIZE;
        int to = Math.min(list.size(), from + PAGE_SIZE);
        if (from >= to) {
            return List.of();
        }
        return list.subList(from, to);
    }

    public static String formatTime(long millis) {
        return TIME.format(Instant.ofEpochMilli(millis));
    }
}
