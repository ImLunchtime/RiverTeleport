package top.tmtec.riverTeleport.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Bedrock platform detection.
 *
 * <p>Floodgate and Geyser are both <b>optional</b>: this class deliberately
 * references their classes only through reflection, so the plugin loads and
 * enables even when neither is installed.</p>
 *
 * <ul>
 *   <li>{@link #floodgateLoaded()} — whether the Floodgate plugin is enabled;</li>
 *   <li>{@link #canUseForms(Player)} — Bedrock player <i>and</i> Floodgate present,
 *       i.e. native Form menus are available;</li>
 *   <li>{@link #isBedrock(Player)} — Floodgate first, then a reflective Geyser check.</li>
 * </ul>
 */
public final class Bedrock {

    private Bedrock() {
    }

    // ------------------------------------------------------------------
    // Floodgate (optional, reflective)
    // ------------------------------------------------------------------

    private static boolean floodgateResolved = false;
    private static Method floodgateGetInstance;
    private static Method floodgateIsPlayer;

    public static boolean floodgateLoaded() {
        Plugin floodgate = Bukkit.getPluginManager().getPlugin("floodgate");
        return floodgate != null && floodgate.isEnabled();
    }

    /** Whether this player can be sent native Forms (Bedrock + Floodgate). */
    public static boolean canUseForms(Player player) {
        if (player == null || !floodgateLoaded()) {
            return false;
        }
        try {
            resolveFloodgate();
            if (floodgateGetInstance == null || floodgateIsPlayer == null) {
                return false;
            }
            Object api = floodgateGetInstance.invoke(null);
            return api != null && Boolean.TRUE.equals(floodgateIsPlayer.invoke(api, player.getUniqueId()));
        } catch (Throwable t) {
            return false;
        }
    }

    private static void resolveFloodgate() {
        if (floodgateResolved) {
            return;
        }
        floodgateResolved = true;
        try {
            Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            floodgateGetInstance = apiClass.getMethod("getInstance");
            floodgateIsPlayer = apiClass.getMethod("isFloodgatePlayer", UUID.class);
        } catch (Throwable t) {
            floodgateGetInstance = null;
            floodgateIsPlayer = null;
        }
    }

    // ------------------------------------------------------------------
    // Bedrock detection (Floodgate first, reflective Geyser as fallback)
    // ------------------------------------------------------------------

    public static boolean isBedrock(Player player) {
        if (player == null) {
            return false;
        }
        if (canUseForms(player)) {
            return true;
        }
        return geyserBedrock(player);
    }

    // ---- reflective Geyser detection ----

    private static boolean geyserResolved = false;
    private static boolean geyserPresent = false;
    private static Method geyserApiMethod;
    private static Method geyserConnectionByUuid;

    private static boolean geyserBedrock(Player player) {
        resolveGeyser();
        if (!geyserPresent || player == null) {
            return false;
        }
        try {
            Object api = geyserApiMethod.invoke(null);
            if (api == null) {
                return false;
            }
            return geyserConnectionByUuid.invoke(api, player.getUniqueId()) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void resolveGeyser() {
        if (geyserResolved) {
            return;
        }
        geyserResolved = true;
        try {
            geyserPresent = Bukkit.getPluginManager().isPluginEnabled("Geyser-Spigot")
                    || Bukkit.getPluginManager().isPluginEnabled("Geyser");
            if (!geyserPresent) {
                return;
            }
            Class<?> apiClass = Class.forName("org.geysermc.geyser.api.GeyserApi");
            geyserApiMethod = apiClass.getMethod("api");
            geyserConnectionByUuid = apiClass.getMethod("connectionByUuid", UUID.class);
            if (geyserConnectionByUuid.getReturnType() == Void.TYPE) {
                geyserPresent = false;
            }
        } catch (Throwable t) {
            geyserPresent = false;
            geyserApiMethod = null;
            geyserConnectionByUuid = null;
        }
    }
}
