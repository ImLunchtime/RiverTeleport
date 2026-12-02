package top.tmtec.riverTeleport.manager;

import top.tmtec.riverTeleport.model.Home;
import top.tmtec.riverTeleport.storage.Store;
import top.tmtec.riverTeleport.util.Lang;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory store of every player's homes, kept in sync with {@link Store}.
 * All mutation methods persist synchronously through the store.
 */
public final class HomeManager {

    private final Plugin plugin;
    private final Store store;
    private final ConcurrentHashMap<UUID, Map<String, Home>> byOwner = new ConcurrentHashMap<>();

    public HomeManager(Plugin plugin, Store store) {
        this.plugin = plugin;
        this.store = store;
    }

    /** Loads every home from the database into memory. Call once at startup. */
    public void loadAll() {
        try {
            for (Home home : store.loadHomes()) {
                byOwner.computeIfAbsent(home.owner(), k -> new HashMap<>())
                        .put(key(home.name()), home);
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("无法从数据库加载 homes: " + ex.getMessage());
        }
    }

    /** All homes of a player, newest first. */
    public List<Home> homes(UUID owner) {
        Map<String, Home> map = byOwner.get(owner);
        if (map == null || map.isEmpty()) {
            return List.of();
        }
        List<Home> result = new ArrayList<>(map.values());
        result.sort(Comparator.comparingLong(Home::created).reversed());
        return result;
    }

    public int count(UUID owner) {
        Map<String, Home> map = byOwner.get(owner);
        return map == null ? 0 : map.size();
    }

    /** The player's newest home, or null. */
    public Home latest(UUID owner) {
        List<Home> all = homes(owner);
        return all.isEmpty() ? null : all.get(0);
    }

    public Home get(UUID owner, String name) {
        Map<String, Home> map = byOwner.get(owner);
        return map == null ? null : map.get(key(name));
    }

    public boolean containsName(UUID owner, String name) {
        return get(owner, name) != null;
    }

    /**
     * Shared /sethome logic (also used by the create-home menus): validates the
     * name, enforces the limit (unless bypassed), saves, and reports the result.
     * A blank name falls back to the configured default name.
     *
     * @return true when a home was created or updated
     */
    public boolean setHome(Player player, String rawName) {
        String configured = plugin.getConfig().getString("homes.default-name", "家");
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            name = configured;
        }
        int maxLength = plugin.getConfig().getInt("homes.max-name-length", 24);
        if (name.length() > maxLength) {
            Lang.send(player, "home.name-too-long", Lang.pl("limit", maxLength));
            return false;
        }
        java.util.UUID id = player.getUniqueId();
        boolean existed = containsName(id, name);
        if (!existed && !player.hasPermission("riverteleport.bypasshomelimit")
                && count(id) >= plugin.getConfig().getInt("homes.max-per-player", 3)) {
            Lang.send(player, "home.limit", Lang.pl("limit", plugin.getConfig().getInt("homes.max-per-player", 3)));
            return false;
        }
        Home saved = save(Home.of(id, name, player.getLocation(), System.currentTimeMillis()));
        Lang.send(player, existed ? "home.updated" : "home.set", Lang.pl("name", saved.name()));
        return true;
    }

    /** Insert or update a home (overwrites same name with a new timestamp). */
    public Home save(Home home) {
        Map<String, Home> map = byOwner.computeIfAbsent(home.owner(), k -> new HashMap<>());
        synchronized (map) {
            map.put(key(home.name()), home);
        }
        write(() -> store.upsertHome(home));
        return home;
    }

    public boolean remove(UUID owner, String name) {
        Map<String, Home> map = byOwner.get(owner);
        if (map == null) {
            return false;
        }
        synchronized (map) {
            if (map.remove(key(name)) == null) {
                return false;
            }
        }
        write(() -> store.deleteHome(owner, name));
        return true;
    }

    /** Renames a home, keeping its original creation time. Null if it could not be renamed. */
    public Home rename(UUID owner, String oldName, String newName) {
        Home old = get(owner, oldName);
        if (old == null || containsName(owner, newName)) {
            return null;
        }
        Map<String, Home> map = byOwner.get(owner);
        synchronized (map) {
            map.remove(key(oldName));
            Home renamed = new Home(owner, newName, old.worldName(),
                    old.x(), old.y(), old.z(), old.yaw(), old.pitch(), old.created());
            map.put(key(newName), renamed);
            write(() -> store.deleteHome(owner, oldName));
            write(() -> store.upsertHome(renamed));
            return renamed;
        }
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private void write(SqlOperation op) {
        try {
            op.run();
        } catch (SQLException ex) {
            plugin.getLogger().severe("写入 homes 数据失败: " + ex.getMessage());
        }
    }

    @FunctionalInterface
    private interface SqlOperation {
        void run() throws SQLException;
    }
}
