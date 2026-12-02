package top.tmtec.riverTeleport.manager;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import top.tmtec.riverTeleport.RiverTeleport;
import top.tmtec.riverTeleport.util.Lang;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Executes teleports, applying the configured warm-up delay.
 *
 * <p>Everything is scheduled through the player's entity scheduler so it is safe
 * on both Paper and Folia. A warm-up can be cancelled by movement (handled from
 * {@code PlayerMoveEvent}) or when the player leaves.</p>
 */
public final class TeleportManager {

    public static final String BYPASS_PERMISSION = "riverteleport.bypasswarmup";

    private final RiverTeleport plugin;
    private final ConcurrentHashMap<UUID, ActiveTeleport> active = new ConcurrentHashMap<>();
    /** Player -> timestamp (ms) until which they are invulnerable after a teleport. */
    private final ConcurrentHashMap<UUID, Long> invulnerableUntil = new ConcurrentHashMap<>();
    /** Set by the plugin after both managers exist; records /back origins. */
    private BackManager backManager;

    public TeleportManager(RiverTeleport plugin) {
        this.plugin = plugin;
    }

    public void setBackManager(BackManager backManager) {
        this.backManager = backManager;
    }

    /**
     * Starts a teleport for {@code player} to {@code destination}. Applies the
     * warm-up unless disabled by config or skipped by permission. The task itself
     * is dispatched onto the player's region thread.
     *
     * @param onArrive run (on the player's thread) after the teleport succeeds
     */
    public void startTeleport(Player player, Location destination, Runnable onArrive) {
        startTeleport(player, destination, onArrive, false);
    }

    /**
     * Same as {@link #startTeleport(Player, Location, Runnable)} but, when
     * {@code restrictCrossWorld} is set and cross-world teleports are disabled in
     * the config, refuses the teleport if the destination is in another world.
     */
    public void startTeleport(Player player, Location destination, Runnable onArrive, boolean restrictCrossWorld) {
        if (player == null || !player.isOnline()) {
            return;
        }
        player.getScheduler().run(plugin, ignored -> begin(player, destination, onArrive, restrictCrossWorld), null);
    }

    /** Cancels the current warm-up, optionally notifying the player. */
    public boolean cancel(Player player, boolean notify) {
        ActiveTeleport at = active.remove(player.getUniqueId());
        if (at == null) {
            return false;
        }
        at.cancelled = true;
        if (at.ticker != null) {
            at.ticker.cancel();
        }
        if (notify && player.isOnline()) {
            Lang.send(player, "teleport.warmup-cancelled");
        }
        return true;
    }

    /** True while the player has an active warm-up. */
    public boolean isWarmingUp(Player player) {
        return active.containsKey(player.getUniqueId());
    }

    /** Called from {@code PlayerMoveEvent}: cancels a warm-up when the player strays. */
    public void onMove(Player player, double toX, double toZ) {
        ActiveTeleport at = active.get(player.getUniqueId());
        if (at == null || at.cancelled || at.done || !at.cancelOnMove) {
            return;
        }
        double dx = toX - at.startX;
        double dz = toZ - at.startZ;
        if (dx * dx + dz * dz > 0.25) { // ~0.5 block horizontal radius
            cancel(player, true);
        }
    }

    /** Called when the player disconnects. */
    public void onQuit(Player player) {
        ActiveTeleport at = active.remove(player.getUniqueId());
        if (at != null) {
            at.cancelled = true;
            if (at.ticker != null) {
                at.ticker.cancel();
            }
        }
        invulnerableUntil.remove(player.getUniqueId());
    }

    /**
     * Whether the player is still inside the post-teleport invulnerability window.
     * Used by the damage listeners.
     */
    public boolean isInvulnerable(Player player) {
        UUID id = player.getUniqueId();
        Long until = invulnerableUntil.get(id);
        if (until == null) {
            return false;
        }
        if (System.currentTimeMillis() >= until) {
            invulnerableUntil.remove(id, until);
            return false;
        }
        return true;
    }

    /** Grants the configured post-teleport invulnerability. */
    private void grantInvulnerability(Player player) {
        long seconds = plugin.getConfig().getLong("invulnerability.seconds", 3);
        if (seconds <= 0) {
            return;
        }
        invulnerableUntil.put(player.getUniqueId(), System.currentTimeMillis() + seconds * 1000L);
    }

    /** Cancels every pending warm-up (plugin shutdown). */
    public void shutdown() {
        for (ActiveTeleport at : active.values()) {
            at.cancelled = true;
            if (at.ticker != null) {
                at.ticker.cancel();
            }
        }
        active.clear();
    }

    // ------------------------------------------------------------------
    // internals
    // ------------------------------------------------------------------

    private void begin(Player player, Location destination, Runnable onArrive, boolean restrictCrossWorld) {
        if (!player.isOnline()) {
            return;
        }
        if (restrictCrossWorld && !plugin.getConfig().getBoolean("tpa.allow-cross-world", true)
                && destination != null && destination.getWorld() != null
                && destination.getWorld() != player.getWorld()) {
            Lang.send(player, "tpa.target-world-denied");
            return;
        }
        int seconds = plugin.getConfig().getInt("warmup.seconds", 3);
        if (seconds <= 0 || player.hasPermission(BYPASS_PERMISSION)) {
            performTeleport(player, destination, onArrive);
            return;
        }

        // A new teleport replaces any previous warm-up silently.
        UUID id = player.getUniqueId();
        ActiveTeleport previous = active.remove(id);
        if (previous != null) {
            previous.cancelled = true;
            if (previous.ticker != null) {
                previous.ticker.cancel();
            }
        }

        Location start = player.getLocation();
        ActiveTeleport at = new ActiveTeleport(
                player,
                destination,
                onArrive,
                start.getX(),
                start.getZ(),
                plugin.getConfig().getBoolean("warmup.cancel-on-move", true),
                seconds
        );
        active.put(id, at);
        at.start();
    }

    private void finish(ActiveTeleport at) {
        if (at.cancelled || at.done) {
            return;
        }
        at.done = true;
        active.remove(at.uuid);
        if (at.ticker != null) {
            at.ticker.cancel();
        }
        performTeleport(at.player, at.destination, at.onArrive);
    }

    /** The actual teleport. Safe to call from the player's region thread. */
    private void performTeleport(Player player, Location destination, Runnable onArrive) {
        if (!player.isOnline()) {
            return;
        }
        if (destination == null || destination.getWorld() == null) {
            String world = destination == null ? "?" : destination.getWorld().getName();
            Lang.send(player, "errors.world-not-loaded", Lang.pl("world", world));
            return;
        }
        // Remember where the player came from so /back can return here. Doing it
        // here (not in the teleport listener) also works on Folia, where
        // teleportAsync does not fire PlayerTeleportEvent.
        if (backManager != null) {
            backManager.recordOrigin(player, player.getLocation());
        }
        player.teleportAsync(destination).whenComplete((ok, err) -> {
            Player now = plugin.getServer().getPlayer(player.getUniqueId());
            if (now == null || !now.isOnline()) {
                return;
            }
            now.getScheduler().run(plugin, ignored -> {
                if (err != null || !Boolean.TRUE.equals(ok)) {
                    Lang.send(now, "teleport.failed");
                    return;
                }
                grantInvulnerability(now);
                if (onArrive != null) {
                    onArrive.run();
                }
            }, null);
        });
    }

    // ------------------------------------------------------------------
    // per-player warm-up state
    // ------------------------------------------------------------------

    private final class ActiveTeleport {
        final UUID uuid;
        final Player player;
        final Location destination;
        final Runnable onArrive;
        final double startX;
        final double startZ;
        final boolean cancelOnMove;
        final int seconds;
        int remaining;
        volatile boolean cancelled;
        volatile boolean done;
        volatile ScheduledTask ticker;

        ActiveTeleport(Player player, Location destination, Runnable onArrive,
                       double startX, double startZ, boolean cancelOnMove, int seconds) {
            this.uuid = player.getUniqueId();
            this.player = player;
            this.destination = destination;
            this.onArrive = onArrive;
            this.startX = startX;
            this.startZ = startZ;
            this.cancelOnMove = cancelOnMove;
            this.seconds = seconds;
            this.remaining = seconds;
        }

        void start() {
            if (!player.isOnline()) {
                return;
            }
            ticker = player.getScheduler().runAtFixedRate(
                    TeleportManager.this.plugin,
                    this::tick,
                    this::retire,
                    1,   // first count on the next tick (~instantly, delay must be > 0)
                    20
            );
        }

        void tick(ScheduledTask task) {
            if (cancelled || done) {
                task.cancel();
                return;
            }
            if (!player.isOnline()) {
                retire();
                task.cancel();
                return;
            }
            // Show the current second first, then teleport once we have also
            // shown 0 (e.g. for a 3s warm-up: 3, 2, 1, 0 → teleport).
            showTitle(player);
            remaining--;
            if (remaining < 0) {
                finish(this);
            }
        }

        private void showTitle(Player p) {
            Component title = parseRaw("teleport.warmup-title");
            Component subtitle = parseRaw("teleport.warmup-subtitle", String.valueOf(remaining));
            Title.Times times = Title.Times.times(Duration.ofMillis(100), Duration.ofSeconds(1), Duration.ofMillis(200));
            p.showTitle(Title.title(title, subtitle, times));
        }

        private void retire() {
            cancelled = true;
            active.remove(uuid);
        }
    }

    private static Component parseRaw(String path) {
        return Lang.parse(Lang.raw(Lang.MESSAGES, path));
    }

    private static Component parseRaw(String path, String seconds) {
        return Lang.parse(Lang.raw(Lang.MESSAGES, path), Lang.pl("seconds", seconds));
    }
}
