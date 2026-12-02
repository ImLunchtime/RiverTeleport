package top.tmtec.riverTeleport.manager;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import top.tmtec.riverTeleport.RiverTeleport;
import top.tmtec.riverTeleport.model.Death;
import top.tmtec.riverTeleport.util.Lang;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles {@code /back} (last teleport origin, else death spot) and
 * {@code /dback} (death spot only).
 *
 * <p>Teleport origins are collected from three sources so that teleports by
 * <em>any</em> plugin or mechanic are seen:</p>
 * <ol>
 *   <li>{@code PlayerTeleportEvent} — covers most Paper/vanilla teleports;</li>
 *   <li>a direct call from {@link TeleportManager} for this plugin's own
 *       teleports (Folia's {@code teleportAsync} fires no event);</li>
 *   <li>a position-jump detector: movement events plus a periodic sample per
 *       player that flag "impossible" jumps as a teleport. This is what catches
 *       other plugins using {@code teleportAsync} on Folia.</li>
 * </ol>
 *
 * <p>State is per-session (cleared on quit) and only ever touched on the
 * player's own region thread.</p>
 */
public final class BackManager {

    /** A single-tick jump larger than this is treated as a teleport. */
    private static final double MOVE_JUMP = 8.0;
    /** How often each online player's position is sampled (ticks). */
    private static final long SAMPLE_PERIOD = 10L;

    private final RiverTeleport plugin;
    private final TeleportManager teleport;
    private final DeathManager deaths;
    private final ConcurrentHashMap<UUID, BackState> states = new ConcurrentHashMap<>();

    public BackManager(RiverTeleport plugin, TeleportManager teleport, DeathManager deaths) {
        this.plugin = plugin;
        this.teleport = teleport;
        this.deaths = deaths;
    }

    private static final class BackState {
        /** Where the player stood just before their last teleport. */
        Location lastTeleportOrigin;
        /** Last position we observed, used to detect jumps caused by teleports. */
        Location lastLocation;
        /** Timestamp of the last periodic sample (for a time aware jump threshold). */
        long lastSampleMillis;
        /** Whether any teleport happened since the last respawn. */
        boolean teleportedSinceRespawn;
        /** The per-player sampling task. */
        ScheduledTask tracker;
    }

    private BackState state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), key -> new BackState());
    }

    // ==================================================================
    // tracking
    // ==================================================================

    /** Starts the per-player position sampler. Call on join (and on enable for online players). */
    public void onJoin(Player player) {
        BackState state = state(player);
        state.lastLocation = player.getLocation().clone();
        state.lastSampleMillis = System.currentTimeMillis();
        if (state.tracker != null) {
            state.tracker.cancel();
        }
        state.tracker = player.getScheduler().runAtFixedRate(
                plugin,
                task -> sample(player),
                () -> { },
                20L,          // first sample after 1s
                SAMPLE_PERIOD
        );
    }

    public void onQuit(Player player) {
        BackState state = states.remove(player.getUniqueId());
        if (state != null && state.tracker != null) {
            state.tracker.cancel();
        }
    }

    /**
     * Records the origin of a teleport (called by the listener and by
     * {@link TeleportManager} before performing a teleport).
     */
    public void recordOrigin(Player player, Location from) {
        BackState state = state(player);
        state.lastTeleportOrigin = from == null ? null : from.clone();
        state.teleportedSinceRespawn = true;
    }

    /** Alias used by the teleport listener. */
    public void onTeleport(Player player, Location from) {
        recordOrigin(player, from);
    }

    /**
     * Movement-based jump detection: {@code from} is the position at the start of
     * the move event, which normally equals our last observation. A large gap
     * means something teleported the player between ticks.
     */
    public void trackMovement(Player player, Location from, Location to) {
        BackState state = state(player);
        Location last = state.lastLocation;
        state.lastLocation = to.clone();
        if (last == null || from == null) {
            return;
        }
        if (!sameWorld(last, from) || last.distanceSquared(from) > MOVE_JUMP * MOVE_JUMP) {
            recordOrigin(player, last);
        }
    }

    /**
     * Periodic fallback so teleports are detected even while the player stands
     * still (e.g. another plugin's {@code /spawn}).
     */
    public void sample(Player player) {
        BackState state = states.get(player.getUniqueId());
        if (state == null || !player.isOnline()) {
            return;
        }
        Location current = player.getLocation();
        Location last = state.lastLocation;
        long now = System.currentTimeMillis();
        long elapsedMillis = Math.max(50L, now - state.lastSampleMillis);
        state.lastSampleMillis = now;
        state.lastLocation = current.clone();

        if (last == null) {
            return;
        }
        if (!sameWorld(last, current)) {
            recordOrigin(player, last);
            return;
        }
        // Riding / gliding / riptiding / airborne players legitimately cover a lot
        // of ground, so only judge jumps while safely on the ground.
        if (player.getVehicle() != null || player.isGliding() || player.isRiptiding() || !player.isOnGround()) {
            return;
        }
        double elapsedTicks = elapsedMillis / 50.0;
        double maxJump = 2.0 + 0.5 * elapsedTicks; // sprint-jumping is ~0.36 blocks/tick
        if (last.distanceSquared(current) > maxJump * maxJump) {
            recordOrigin(player, last);
        }
    }

    /** Records where the player died (persisted, newest {@value DeathManager#MAX_ENTRIES} kept). */
    public void onDeath(Player player) {
        deaths.record(player);
    }

    /** A new life starts: only teleports from now on count as "since respawn". */
    public void onRespawn(Player player) {
        state(player).teleportedSinceRespawn = false;
    }

    // ==================================================================
    // commands
    // ==================================================================

    /** {@code /back}: last teleport origin, otherwise the death spot. */
    public void back(Player player) {
        Location target = resolveBack(player);
        if (target == null) {
            Lang.send(player, "back.no-location");
            return;
        }
        teleport.startTeleport(player, target, () -> Lang.send(player, "back.teleported"));
    }

    private Location resolveBack(Player player) {
        BackState state = states.get(player.getUniqueId());
        if (state != null && state.teleportedSinceRespawn && state.lastTeleportOrigin != null) {
            return state.lastTeleportOrigin;
        }
        Death death = deaths.latest(player.getUniqueId());
        return death == null ? null : death.location();
    }

    private static boolean sameWorld(Location a, Location b) {
        return Objects.equals(a.getWorld(), b.getWorld());
    }
}
