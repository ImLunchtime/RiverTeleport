package top.tmtec.riverTeleport.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.Form;
import org.geysermc.floodgate.api.FloodgateApi;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Bedrock platform detection and native Form sending.
 *
 * <p>Floodgate (soft dependency) is the preferred path: when present its API is
 * used both to recognise Bedrock players and to send GeyserMC Cumulus Forms. If
 * Floodgate is missing we fall back to a reflective Geyser check purely for
 * detection (so chat messages can pick the Bedrock variant), but menus are
 * refused because there is no working Form transport.</p>
 */
public final class Bedrock {

    private Bedrock() {
    }

    // ------------------------------------------------------------------
    // Floodgate (compile-time dependency, guarded by plugin presence)
    // ------------------------------------------------------------------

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
            return FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
        } catch (Throwable t) {
            return false;
        }
    }

    /** Sends a Cumulus form to a Floodgate (Bedrock) player. */
    public static boolean sendForm(Player player, Form form) {
        if (player == null || !canUseForms(player)) {
            return false;
        }
        try {
            return FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
        } catch (Throwable t) {
            return false;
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

    private static boolean resolved = false;
    private static boolean geyserPresent = false;
    private static Method apiMethod;
    private static Method connectionByUuid;

    private static boolean geyserBedrock(Player player) {
        resolveOnce();
        if (!geyserPresent || player == null) {
            return false;
        }
        try {
            Object api = apiMethod.invoke(null);
            if (api == null) {
                return false;
            }
            return connectionByUuid.invoke(api, player.getUniqueId()) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void resolveOnce() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            geyserPresent = Bukkit.getPluginManager().isPluginEnabled("Geyser-Spigot")
                    || Bukkit.getPluginManager().isPluginEnabled("Geyser");
            if (!geyserPresent) {
                return;
            }
            Class<?> apiClass = Class.forName("org.geysermc.geyser.api.GeyserApi");
            apiMethod = apiClass.getMethod("api");
            connectionByUuid = apiClass.getMethod("connectionByUuid", UUID.class);
            if (connectionByUuid.getReturnType() == Void.TYPE) {
                geyserPresent = false;
            }
        } catch (Throwable t) {
            geyserPresent = false;
        }
    }
}
