package top.tmtec.riverTeleport.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Thin wrappers around Paper's regionized schedulers so all code runs correctly
 * on both Paper and Folia (they behave identically because this plugin only uses
 * the Paper APIs that exist on both).
 */
public final class Tasks {

    private Tasks() {
    }

    /** Runs a task on the player's region (main thread on Paper). */
    public static void onPlayer(Plugin plugin, Player player, Runnable task) {
        player.getScheduler().run(plugin, ignored -> task.run(), null);
    }

    /** Runs a task asynchronously (used for nothing time-critical). */
    public static void async(Plugin plugin, Runnable task) {
        Bukkit.getAsyncScheduler().runNow(plugin, ignored -> task.run());
    }
}
