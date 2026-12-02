package top.tmtec.riverTeleport.manager;

import top.tmtec.riverTeleport.model.Warp;
import top.tmtec.riverTeleport.storage.Store;

import org.bukkit.plugin.Plugin;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory store of server warps, kept in sync with {@link Store}.
 */
public final class WarpManager {

    private final Plugin plugin;
    private final Store store;
    private final ConcurrentHashMap<String, Warp> byName = new ConcurrentHashMap<>();

    public WarpManager(Plugin plugin, Store store) {
        this.plugin = plugin;
        this.store = store;
    }

    /** Loads every warp from the database into memory. Call once at startup. */
    public void loadAll() {
        try {
            for (Warp warp : store.loadWarps()) {
                byName.put(key(warp.name()), warp);
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("无法从数据库加载 warps: " + ex.getMessage());
        }
    }

    public List<Warp> all() {
        return new ArrayList<>(byName.values());
    }

    public Warp get(String name) {
        return byName.get(key(name));
    }

    public boolean exists(String name) {
        return byName.containsKey(key(name));
    }

    public Warp save(Warp warp) {
        byName.put(key(warp.name()), warp);
        write(() -> store.upsertWarp(warp));
        return warp;
    }

    public boolean remove(String name) {
        Warp removed = byName.remove(key(name));
        if (removed == null) {
            return false;
        }
        write(() -> store.deleteWarp(removed.name()));
        return true;
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private void write(SqlOperation op) {
        try {
            op.run();
        } catch (SQLException ex) {
            plugin.getLogger().severe("写入 warps 数据失败: " + ex.getMessage());
        }
    }

    @FunctionalInterface
    private interface SqlOperation {
        void run() throws SQLException;
    }
}
