package top.tmtec.riverTeleport.manager;

import top.tmtec.riverTeleport.model.Death;
import top.tmtec.riverTeleport.storage.Store;
import top.tmtec.riverTeleport.util.Lang;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps each player's most recent death locations ({@value #MAX_ENTRIES} of
 * them), cached in memory and persisted to SQLite so they survive restarts and
 * logouts.
 */
public final class DeathManager {

    /** How many death locations are kept per player. */
    public static final int MAX_ENTRIES = 3;

    private final Plugin plugin;
    private final Store store;
    private final TeleportManager teleport;
    /** owner -> deaths, newest first. */
    private final ConcurrentHashMap<UUID, List<Death>> byOwner = new ConcurrentHashMap<>();

    public DeathManager(Plugin plugin, Store store, TeleportManager teleport) {
        this.plugin = plugin;
        this.store = store;
        this.teleport = teleport;
    }

    /** Loads every stored death into memory. Call once at startup. */
    public void loadAll() {
        try {
            for (Death death : store.loadDeaths()) {
                List<Death> list = byOwner.computeIfAbsent(death.owner(), key -> new ArrayList<>());
                synchronized (list) {
                    if (list.size() < MAX_ENTRIES) {
                        list.add(death); // rows arrive newest first
                    }
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("无法从数据库加载死亡地点: " + ex.getMessage());
        }
    }

    /** The player's death locations, newest first. */
    public List<Death> deaths(UUID owner) {
        List<Death> list = byOwner.get(owner);
        if (list == null) {
            return List.of();
        }
        synchronized (list) {
            return List.copyOf(list);
        }
    }

    /** The player's most recent death, or null. */
    public Death latest(UUID owner) {
        List<Death> list = deaths(owner);
        return list.isEmpty() ? null : list.get(0);
    }

    /** Records a new death for the player and persists it. */
    public Death record(Player player) {
        Death death = Death.of(player.getUniqueId(), player.getLocation(), System.currentTimeMillis());
        List<Death> list = byOwner.computeIfAbsent(player.getUniqueId(), key -> new ArrayList<>());
        synchronized (list) {
            list.add(0, death);
            while (list.size() > MAX_ENTRIES) {
                list.remove(list.size() - 1);
            }
        }
        try {
            store.recordDeath(death, MAX_ENTRIES);
        } catch (SQLException ex) {
            plugin.getLogger().severe("写入死亡地点失败: " + ex.getMessage());
        }
        return death;
    }

    /** Teleports a player back to the given death location (with warm-up). */
    public void teleportTo(Player player, Death death) {
        Location location = death.location();
        if (location == null) {
            Lang.send(player, "errors.world-not-loaded", Lang.pl("world", death.worldName()));
            return;
        }
        teleport.startTeleport(player, location, () -> Lang.send(player, "back.teleported-death"));
    }
}
