package top.tmtec.riverTeleport.manager;

import top.tmtec.riverTeleport.RiverTeleport;
import top.tmtec.riverTeleport.util.Bedrock;
import top.tmtec.riverTeleport.util.Lang;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * TPA / TPAHere request handling.
 *
 * <p>Every receiver keeps a <b>queue of pending requests</b> (newest first), so
 * requests from multiple players no longer replace each other. A request can be
 * accepted/denied by sender name ({@code /ta <player>}, which is what the
 * clickable chat buttons use) or, when no name is given, the newest pending
 * request is processed — repeated {@code /ta} / {@code /td} walks the queue from
 * newest to oldest.</p>
 *
 * <p>Acceptance hands the actual teleport to {@link TeleportManager}, which
 * applies the warm-up.</p>
 */
public final class TpaManager {

    public enum Mode { TPA, TPA_HERE }

    private final RiverTeleport plugin;
    private final TeleportManager teleport;

    /** receiver -> pending requests, newest first. */
    private final ConcurrentHashMap<UUID, ConcurrentLinkedDeque<Request>> pending = new ConcurrentHashMap<>();
    /** sender -> last request timestamp (ms), used for the optional cooldown. */
    private final ConcurrentHashMap<UUID, Long> lastRequest = new ConcurrentHashMap<>();
    /** sender+target -> timestamp (ms) until which a new request is blocked after a deny. */
    private final ConcurrentHashMap<DenyKey, Long> denyCooldowns = new ConcurrentHashMap<>();

    public TpaManager(RiverTeleport plugin, TeleportManager teleport) {
        this.plugin = plugin;
        this.teleport = teleport;
    }

    private record Request(UUID sender, String senderName, Mode mode, long expiresAt) {
    }

    /** Pair of players, used as the key for the "denied" cooldown. */
    private record DenyKey(UUID sender, UUID target) {
    }

    // ==================================================================
    // sending requests
    // ==================================================================

    /**
     * Sends a request. Returns false when it was rejected (a message has already
     * been shown to the sender).
     */
    public boolean request(Player sender, Player target, Mode mode) {
        if (sender.equals(target)) {
            Lang.send(sender, "tpa.self");
            return false;
        }
        if (!cooldownOk(sender)) {
            Lang.send(sender, "tpa.cooldown");
            return false;
        }

        long now = System.currentTimeMillis();
        Long deniedUntil = denyCooldowns.get(new DenyKey(sender.getUniqueId(), target.getUniqueId()));
        if (deniedUntil != null && now < deniedUntil) {
            long remaining = (deniedUntil - now + 999L) / 1000L;
            Lang.send(sender, "tpa.deny-cooldown", Lang.pl("seconds", remaining));
            return false;
        }

        long timeoutMillis = plugin.getConfig().getLong("tpa.timeout-seconds", 60) * 1000L;
        enqueue(sender, target, mode, now, timeoutMillis, true);
        return true;
    }

    /**
     * Sends a TPAHere request from {@code sender} to every other online player.
     * The per-sender cooldown is intentionally skipped for this bulk action, but
     * players who recently denied this sender are skipped.
     *
     * @return how many requests were sent
     */
    public int requestAll(Player sender) {
        long now = System.currentTimeMillis();
        long timeoutMillis = plugin.getConfig().getLong("tpa.timeout-seconds", 60) * 1000L;
        int sent = 0;
        for (Player target : plugin.getServer().getOnlinePlayers()) {
            // Skip self and players hidden from the sender (e.g. vanished staff).
            if (target.equals(sender) || !target.isOnline() || !sender.canSee(target)) {
                continue;
            }
            Long deniedUntil = denyCooldowns.get(new DenyKey(sender.getUniqueId(), target.getUniqueId()));
            if (deniedUntil != null && now < deniedUntil) {
                continue;
            }
            enqueue(sender, target, Mode.TPA_HERE, now, timeoutMillis, false);
            sent++;
        }
        return sent;
    }

    /** Adds the request to the receiver's queue and notifies them. */
    private void enqueue(Player sender, Player target, Mode mode, long now, long timeoutMillis,
                         boolean notifySender) {
        Request request = new Request(sender.getUniqueId(), sender.getName(), mode, now + timeoutMillis);
        ConcurrentLinkedDeque<Request> queue =
                pending.computeIfAbsent(target.getUniqueId(), key -> new ConcurrentLinkedDeque<>());
        // A sender only keeps one outstanding request in this receiver's queue.
        queue.removeIf(existing -> existing.sender().equals(sender.getUniqueId()));
        queue.addFirst(request);
        lastRequest.put(sender.getUniqueId(), now);

        if (notifySender) {
            Lang.send(sender, mode == Mode.TPA ? "tpa.sent" : "tpa.sent-here",
                    Lang.pl("player", target.getName()));
        }

        sendReceivedNotice(target, sender, mode);
        playAlert(target);
    }

    /**
     * Receiver notification. The clickable Java buttons carry the sender name so
     * each request can be accepted/denied individually ({@code /ta <player>}).
     *
     * <p>MiniMessage does not substitute placeholders inside tag arguments, so
     * the sender name is injected into the raw text first via the literal
     * {@code {target}} token before parsing.</p>
     */
    private void sendReceivedNotice(Player target, Player sender, Mode mode) {
        boolean bedrock = Bedrock.isBedrock(target);
        String path;
        if (bedrock) {
            path = mode == Mode.TPA ? "tpa.received-bedrock.tpa" : "tpa.received-bedrock.tpahere";
        } else {
            path = mode == Mode.TPA ? "tpa.received-java.tpa" : "tpa.received-java.tpahere";
        }
        String raw = Lang.raw(Lang.MESSAGES, path);
        if (raw == null) {
            raw = path;
        }
        raw = raw.replace("{target}", sender.getName());
        target.sendMessage(Lang.withPrefix(Lang.parse(raw, Lang.pl("player", sender.getName()))));
    }

    /** Plays the configured alert sound to the receiver, on their own region thread. */
    private void playAlert(Player receiver) {
        if (!plugin.getConfig().getBoolean("tpa.alert-sound.enabled", true)) {
            return;
        }
        String type = plugin.getConfig().getString("tpa.alert-sound.type", "BLOCK_ANVIL_LAND");
        final Sound sound = resolveSound(type);
        final float volume = (float) plugin.getConfig().getDouble("tpa.alert-sound.volume", 0.8);
        final float pitch = (float) plugin.getConfig().getDouble("tpa.alert-sound.pitch", 1.0);
        receiver.getScheduler().run(plugin, ignored -> {
            if (receiver.isOnline()) {
                receiver.playSound(receiver.getLocation(), sound, volume, pitch);
            }
        }, null);
    }

    @SuppressWarnings("removal")
    private static Sound resolveSound(String type) {
        try {
            return Sound.valueOf(type.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return Sound.BLOCK_ANVIL_LAND;
        }
    }

    // ==================================================================
    // accepting / denying
    // ==================================================================

    /** Accept the newest pending request. */
    public void accept(Player receiver) {
        accept(receiver, null);
    }

    /** Accept the newest request, or the one from {@code targetName} when given. */
    public void accept(Player receiver, String targetName) {
        Request request = takeRequest(receiver, targetName);
        if (request == null) {
            if (targetName == null || targetName.isBlank()) {
                Lang.send(receiver, "tpa.no-requests");
            } else {
                Lang.send(receiver, "tpa.no-request-from", Lang.pl("player", targetName));
            }
            return;
        }
        Player sender = plugin.getServer().getPlayer(request.sender());
        if (sender == null || !sender.isOnline()) {
            Lang.send(receiver, "tpa.sender-offline");
            return;
        }

        Lang.send(receiver, "tpa.accepted-receiver", Lang.pl("player", request.senderName()));
        Lang.send(sender, "tpa.accepted-sender");

        if (request.mode() == Mode.TPA) {
            // Destination is the receiver's current spot — reading it here is fine
            // because we are on the receiver's region thread. The world-restriction
            // check happens on the traveler's own thread inside TeleportManager.
            Location destination = receiver.getLocation();
            teleport.startTeleport(sender, destination,
                    () -> Lang.send(sender, "teleport.completed"), true);
        } else {
            // TPAHere: the destination is the sender's spot, so capture it on his region first.
            Player senderRef = sender;
            senderRef.getScheduler().run(plugin, ignored -> {
                if (!senderRef.isOnline()) {
                    return;
                }
                Location destination = senderRef.getLocation();
                teleport.startTeleport(receiver, destination,
                        () -> Lang.send(receiver, "teleport.completed"), true);
            }, null);
        }
    }

    /** Deny the newest pending request. */
    public void deny(Player receiver) {
        deny(receiver, null);
    }

    /** Deny the newest request, or the one from {@code targetName} when given. */
    public void deny(Player receiver, String targetName) {
        Request request = takeRequest(receiver, targetName);
        if (request == null) {
            if (targetName == null || targetName.isBlank()) {
                Lang.send(receiver, "tpa.no-requests");
            } else {
                Lang.send(receiver, "tpa.no-request-from", Lang.pl("player", targetName));
            }
            return;
        }
        Lang.send(receiver, "tpa.denied-receiver", Lang.pl("player", request.senderName()));
        Player sender = plugin.getServer().getPlayer(request.sender());
        if (sender != null && sender.isOnline()) {
            Lang.send(sender, "tpa.denied-sender");
        }
        recordDeny(request.sender(), receiver.getUniqueId());
    }

    /**
     * Removes and returns the request to process: the newest one, or the one from
     * the named sender. Expired requests are pruned first.
     */
    private Request takeRequest(Player receiver, String targetName) {
        UUID receiverId = receiver.getUniqueId();
        ConcurrentLinkedDeque<Request> queue = pending.get(receiverId);
        if (queue == null) {
            return null;
        }
        pruneExpired(queue);
        if (queue.isEmpty()) {
            return null;
        }
        if (targetName == null || targetName.isBlank()) {
            return queue.pollFirst();
        }
        Player online = plugin.getServer().getPlayer(targetName);
        UUID onlineId = online == null ? null : online.getUniqueId();
        for (Request request : queue) {
            boolean matches = request.senderName().equalsIgnoreCase(targetName)
                    || (onlineId != null && request.sender().equals(onlineId));
            if (matches && queue.remove(request)) {
                return request;
            }
        }
        return null;
    }

    private static void pruneExpired(Deque<Request> queue) {
        long now = System.currentTimeMillis();
        queue.removeIf(request -> request.expiresAt() <= now);
    }

    /** Blocks the sender from re-requesting the same receiver for the configured time. */
    private void recordDeny(UUID sender, UUID target) {
        long seconds = plugin.getConfig().getLong("tpa.deny-cooldown-seconds", 30);
        if (seconds <= 0) {
            return;
        }
        denyCooldowns.put(new DenyKey(sender, target), System.currentTimeMillis() + seconds * 1000L);
    }

    // ==================================================================
    // bookkeeping
    // ==================================================================

    /** Names of the requests currently directed at the given receiver (for tab completion). */
    public List<String> pendingSenderNames(UUID receiver) {
        ConcurrentLinkedDeque<Request> queue = pending.get(receiver);
        if (queue == null) {
            return List.of();
        }
        pruneExpired(queue);
        List<String> names = new ArrayList<>();
        for (Request request : queue) {
            names.add(request.senderName());
        }
        return names;
    }

    /** Cleans up when a player logs off. */
    public void onQuit(UUID uuid) {
        // The player can no longer answer requests addressed to them.
        pending.remove(uuid);
        lastRequest.remove(uuid);
        // Requests this player SENT are deliberately kept until they expire:
        // receivers can still deny them normally, and accepting one later shows
        // the "sender is offline" message at that point in time.
    }

    /** Periodically drops expired requests. */
    public void sweepExpired() {
        long now = System.currentTimeMillis();
        for (ConcurrentLinkedDeque<Request> queue : pending.values()) {
            queue.removeIf(request -> request.expiresAt() <= now);
        }
        lastRequest.entrySet().removeIf(entry -> now - entry.getValue() > 60_000L);
        denyCooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
    }

    private boolean cooldownOk(Player sender) {
        long cooldownSeconds = plugin.getConfig().getLong("tpa.cooldown-seconds", 0);
        if (cooldownSeconds <= 0) {
            return true;
        }
        Long last = lastRequest.get(sender.getUniqueId());
        return last == null || System.currentTimeMillis() - last >= cooldownSeconds * 1000L;
    }
}
