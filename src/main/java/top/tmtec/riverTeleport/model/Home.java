package top.tmtec.riverTeleport.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.text.DecimalFormat;
import java.util.UUID;

/**
 * A stored teleport location owned by one player.
 */
public final class Home {

    private static final DecimalFormat COORD = new DecimalFormat("#.##");

    private final UUID owner;
    private final String name;
    private final String world;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;
    private final long created;

    public Home(UUID owner, String name, String world, double x, double y, double z, float yaw, float pitch, long created) {
        this.owner = owner;
        this.name = name;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.created = created;
    }

    public static Home of(UUID owner, String name, Location location, long created) {
        World w = location.getWorld();
        return new Home(
                owner,
                name,
                w == null ? "" : w.getName(),
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getYaw(),
                location.getPitch(),
                created
        );
    }

    public UUID owner() {
        return owner;
    }

    public String name() {
        return name;
    }

    public String worldName() {
        return world;
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public long created() {
        return created;
    }

    /** The world this home lives in, or {@code null} if it is not currently loaded. */
    public World world() {
        return Bukkit.getWorld(world);
    }

    /** Rebuilds a {@link Location} if the world is loaded, otherwise {@code null}. */
    public Location location() {
        World w = world();
        if (w == null) {
            return null;
        }
        return new Location(w, x, y, z, yaw, pitch);
    }

    public String coords() {
        return COORD.format(x) + ", " + COORD.format(y) + ", " + COORD.format(z);
    }
}
