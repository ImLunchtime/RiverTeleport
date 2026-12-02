package top.tmtec.riverTeleport;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import top.tmtec.riverTeleport.cmd.RiverCommands;
import top.tmtec.riverTeleport.manager.BackManager;
import top.tmtec.riverTeleport.manager.DeathManager;
import top.tmtec.riverTeleport.manager.HomeManager;
import top.tmtec.riverTeleport.manager.TeleportManager;
import top.tmtec.riverTeleport.manager.TpaManager;
import top.tmtec.riverTeleport.manager.WarpManager;
import top.tmtec.riverTeleport.menu.Dialogs;
import top.tmtec.riverTeleport.menu.Forms;
import top.tmtec.riverTeleport.menu.Menus;
import top.tmtec.riverTeleport.storage.Store;
import top.tmtec.riverTeleport.util.Lang;

import java.io.File;
import java.sql.SQLException;

/**
 * RiverTeleport — TPA / Home / Warp, driven by native Paper dialogs so that
 * Geyser Bedrock clients get translated Form menus.
 */
public final class RiverTeleport extends JavaPlugin {

    private static RiverTeleport instance;

    private Store store;
    private HomeManager homeManager;
    private WarpManager warpManager;
    private TeleportManager teleportManager;
    private TpaManager tpaManager;
    private DeathManager deathManager;
    private BackManager backManager;
    private Dialogs dialogs;
    private Forms forms;
    private Menus menus;

    public static RiverTeleport instance() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        reloadConfig();
        Lang.load(this);

        File dbFile = new File(getDataFolder(), "data.db");
        store = new Store(dbFile);
        try {
            store.open();
        } catch (SQLException ex) {
            getLogger().severe("无法打开数据库 " + dbFile + ": " + ex.getMessage());
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        homeManager = new HomeManager(this, store);
        homeManager.loadAll();
        warpManager = new WarpManager(this, store);
        warpManager.loadAll();

        teleportManager = new TeleportManager(this);
        tpaManager = new TpaManager(this, teleportManager);
        deathManager = new DeathManager(this, store, teleportManager);
        deathManager.loadAll();
        backManager = new BackManager(this, teleportManager, deathManager);
        teleportManager.setBackManager(backManager);
        dialogs = new Dialogs(this, homeManager, tpaManager, teleportManager, deathManager);
        forms = new Forms(this, homeManager, tpaManager, teleportManager, deathManager);
        menus = new Menus(dialogs, forms, deathManager);

        // Commands + listeners.
        new RiverCommands(this).register();
        Bukkit.getPluginManager().registerEvents(new RiverListener(this), this);

        // Players already online (e.g. after a plugin reload) need their sampler started.
        for (Player online : Bukkit.getOnlinePlayers()) {
            backManager.onJoin(online);
        }

        // Periodically drop expired TPA requests / cooldowns.
        Bukkit.getGlobalRegionScheduler().runAtFixedRate(this,
                ignored -> tpaManager.sweepExpired(), 20L * 60, 20L * 60);

        getLogger().info("RiverTeleport 已启用。");
    }

    @Override
    public void onDisable() {
        if (teleportManager != null) {
            teleportManager.shutdown();
        }
        if (store != null) {
            try {
                store.close();
            } catch (SQLException ex) {
                getLogger().warning("关闭数据库时出错: " + ex.getMessage());
            }
        }
        instance = null;
    }

    // ------------------------------------------------------------------
    // accessors used across the plugin
    // ------------------------------------------------------------------

    public HomeManager homes() {
        return homeManager;
    }

    public WarpManager warps() {
        return warpManager;
    }

    public TeleportManager teleport() {
        return teleportManager;
    }

    public TpaManager tpaManager() {
        return tpaManager;
    }

    public BackManager back() {
        return backManager;
    }

    public DeathManager deaths() {
        return deathManager;
    }

    public Dialogs dialogs() {
        return dialogs;
    }

    public Forms forms() {
        return forms;
    }

    public Menus menus() {
        return menus;
    }
}
