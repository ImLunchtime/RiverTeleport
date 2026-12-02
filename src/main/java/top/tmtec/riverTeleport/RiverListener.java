package top.tmtec.riverTeleport;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * Movement / teleport / death / disconnect hooks for warm-up cancellation,
 * request cleanup and the {@code /back} history.
 */
public final class RiverListener implements Listener {

    private final RiverTeleport plugin;

    public RiverListener(RiverTeleport plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        // Ignore pure rotation / look changes.
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()) {
            return;
        }
        plugin.teleport().onMove(event.getPlayer(), to.getX(), to.getZ());
        // Jump detection for /back (catches teleports from other plugins too).
        plugin.back().trackMovement(event.getPlayer(), from, to);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        plugin.back().onJoin(event.getPlayer());
    }

    /** Records the origin of any successful teleport (from any plugin or mechanic). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        plugin.back().onTeleport(event.getPlayer(), event.getFrom());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        plugin.back().onDeath(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        plugin.back().onRespawn(event.getPlayer());
    }

    /** Post-teleport invulnerability: the protected player takes no damage. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onIncomingDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && plugin.teleport().isInvulnerable(player)) {
            event.setCancelled(true);
        }
    }

    /** Post-teleport invulnerability: the protected player deals no damage. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onOutgoingDamage(EntityDamageByEntityEvent event) {
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker != null && plugin.teleport().isInvulnerable(attacker)) {
            event.setCancelled(true);
        }
    }

    private static Player resolveAttacker(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) {
            return shooter;
        }
        return null;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        plugin.teleport().onQuit(player);
        plugin.tpaManager().onQuit(player.getUniqueId());
        plugin.back().onQuit(player);
    }
}
