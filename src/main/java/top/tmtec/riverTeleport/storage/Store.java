package top.tmtec.riverTeleport.storage;

import top.tmtec.riverTeleport.model.Death;
import top.tmtec.riverTeleport.model.Home;
import top.tmtec.riverTeleport.model.Warp;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * SQLite persistence for homes and warps.
 *
 * <p>The plugin keeps the authoritative state in memory (HomeManager /
 * WarpManager) and mirrors every mutation here. A single connection is shared
 * and every operation is synchronized, which is perfectly adequate for the
 * write volume of a teleport plugin and keeps SQLite simple and safe.</p>
 */
public final class Store implements AutoCloseable {

    private final Object lock = new Object();
    private final File file;
    private Connection connection;

    public Store(File file) {
        this.file = file;
    }

    public void open() throws SQLException {
        synchronized (lock) {
            if (file.getParentFile() != null) {
                file.getParentFile().mkdirs();
            }
            connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA synchronous=NORMAL");
                st.execute("PRAGMA busy_timeout=5000");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS homes (
                            owner     TEXT    NOT NULL,
                            name      TEXT    NOT NULL,
                            world     TEXT    NOT NULL,
                            x         REAL    NOT NULL,
                            y         REAL    NOT NULL,
                            z         REAL    NOT NULL,
                            yaw       REAL    NOT NULL,
                            pitch     REAL    NOT NULL,
                            created   INTEGER NOT NULL,
                            PRIMARY KEY (owner, name)
                        )
                        """);
                st.execute("""
                        CREATE TABLE IF NOT EXISTS warps (
                            name    TEXT    NOT NULL PRIMARY KEY,
                            world   TEXT    NOT NULL,
                            x       REAL    NOT NULL,
                            y       REAL    NOT NULL,
                            z       REAL    NOT NULL,
                            yaw     REAL    NOT NULL,
                            pitch   REAL    NOT NULL,
                            created INTEGER NOT NULL
                        )
                        """);
                st.execute("""
                        CREATE TABLE IF NOT EXISTS deaths (
                            id      INTEGER PRIMARY KEY AUTOINCREMENT,
                            owner   TEXT    NOT NULL,
                            world   TEXT    NOT NULL,
                            x       REAL    NOT NULL,
                            y       REAL    NOT NULL,
                            z       REAL    NOT NULL,
                            yaw     REAL    NOT NULL,
                            pitch   REAL    NOT NULL,
                            created INTEGER NOT NULL
                        )
                        """);
                st.execute("CREATE INDEX IF NOT EXISTS idx_deaths_owner ON deaths (owner, id DESC)");
            }
        }
    }

    // ---- load ----

    public List<Home> loadHomes() throws SQLException {
        synchronized (lock) {
            List<Home> homes = new ArrayList<>();
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT owner,name,world,x,y,z,yaw,pitch,created FROM homes")) {
                while (rs.next()) {
                    homes.add(new Home(
                            UUID.fromString(rs.getString("owner")),
                            rs.getString("name"),
                            rs.getString("world"),
                            rs.getDouble("x"),
                            rs.getDouble("y"),
                            rs.getDouble("z"),
                            rs.getFloat("yaw"),
                            rs.getFloat("pitch"),
                            rs.getLong("created")
                    ));
                }
            }
            return homes;
        }
    }

    public List<Warp> loadWarps() throws SQLException {
        synchronized (lock) {
            List<Warp> warps = new ArrayList<>();
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT name,world,x,y,z,yaw,pitch,created FROM warps")) {
                while (rs.next()) {
                    warps.add(new Warp(
                            rs.getString("name"),
                            rs.getString("world"),
                            rs.getDouble("x"),
                            rs.getDouble("y"),
                            rs.getDouble("z"),
                            rs.getFloat("yaw"),
                            rs.getFloat("pitch"),
                            rs.getLong("created")
                    ));
                }
            }
            return warps;
        }
    }

    public List<Death> loadDeaths() throws SQLException {
        synchronized (lock) {
            List<Death> deaths = new ArrayList<>();
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT owner,world,x,y,z,yaw,pitch,created FROM deaths ORDER BY id DESC")) {
                while (rs.next()) {
                    deaths.add(new Death(
                            UUID.fromString(rs.getString("owner")),
                            rs.getString("world"),
                            rs.getDouble("x"),
                            rs.getDouble("y"),
                            rs.getDouble("z"),
                            rs.getFloat("yaw"),
                            rs.getFloat("pitch"),
                            rs.getLong("created")
                    ));
                }
            }
            return deaths;
        }
    }

    // ---- death writes ----

    /** Stores a death and keeps only the {@code keep} newest rows for that owner. */
    public void recordDeath(Death death, int keep) throws SQLException {
        synchronized (lock) {
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO deaths (owner,world,x,y,z,yaw,pitch,created)
                    VALUES (?,?,?,?,?,?,?,?)
                    """)) {
                ps.setString(1, death.owner().toString());
                ps.setString(2, death.worldName());
                ps.setDouble(3, death.x());
                ps.setDouble(4, death.y());
                ps.setDouble(5, death.z());
                ps.setFloat(6, death.yaw());
                ps.setFloat(7, death.pitch());
                ps.setLong(8, death.created());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = connection.prepareStatement("""
                    DELETE FROM deaths
                    WHERE owner = ?
                      AND id NOT IN (SELECT id FROM deaths WHERE owner = ? ORDER BY id DESC LIMIT ?)
                    """)) {
                ps.setString(1, death.owner().toString());
                ps.setString(2, death.owner().toString());
                ps.setInt(3, keep);
                ps.executeUpdate();
            }
        }
    }

    // ---- home writes ----

    public void upsertHome(Home home) throws SQLException {
        synchronized (lock) {
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT OR REPLACE INTO homes
                        (owner,name,world,x,y,z,yaw,pitch,created)
                    VALUES (?,?,?,?,?,?,?,?,?)
                    """)) {
                ps.setString(1, home.owner().toString());
                ps.setString(2, home.name());
                ps.setString(3, home.worldName());
                ps.setDouble(4, home.x());
                ps.setDouble(5, home.y());
                ps.setDouble(6, home.z());
                ps.setFloat(7, home.yaw());
                ps.setFloat(8, home.pitch());
                ps.setLong(9, home.created());
                ps.executeUpdate();
            }
        }
    }

    public void deleteHome(UUID owner, String name) throws SQLException {
        synchronized (lock) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM homes WHERE owner=? AND name=?")) {
                ps.setString(1, owner.toString());
                ps.setString(2, name);
                ps.executeUpdate();
            }
        }
    }

    // ---- warp writes ----

    public void upsertWarp(Warp warp) throws SQLException {
        synchronized (lock) {
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT OR REPLACE INTO warps
                        (name,world,x,y,z,yaw,pitch,created)
                    VALUES (?,?,?,?,?,?,?,?)
                    """)) {
                ps.setString(1, warp.name());
                ps.setString(2, warp.worldName());
                ps.setDouble(3, warp.x());
                ps.setDouble(4, warp.y());
                ps.setDouble(5, warp.z());
                ps.setFloat(6, warp.yaw());
                ps.setFloat(7, warp.pitch());
                ps.setLong(8, warp.created());
                ps.executeUpdate();
            }
        }
    }

    public void deleteWarp(String name) throws SQLException {
        synchronized (lock) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM warps WHERE name=?")) {
                ps.setString(1, name);
                ps.executeUpdate();
            }
        }
    }

    @Override
    public void close() throws SQLException {
        synchronized (lock) {
            if (connection != null && !connection.isClosed()) {
                connection.close();
            }
            connection = null;
        }
    }
}
