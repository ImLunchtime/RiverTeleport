package top.tmtec.riverTeleport.cmd;

import top.tmtec.riverTeleport.RiverTeleport;
import top.tmtec.riverTeleport.manager.HomeManager;
import top.tmtec.riverTeleport.manager.TpaManager;
import top.tmtec.riverTeleport.manager.WarpManager;
import top.tmtec.riverTeleport.model.Home;
import top.tmtec.riverTeleport.model.Warp;
import top.tmtec.riverTeleport.util.Lang;
import top.tmtec.riverTeleport.util.Names;

import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Bukkit {@link TabExecutor} for every command declared in plugin.yml.
 */
public final class RiverCommands implements TabExecutor {

    private final RiverTeleport plugin;

    public RiverCommands(RiverTeleport plugin) {
        this.plugin = plugin;
    }

    /** Binds this executor to every command declared in plugin.yml. */
    public void register() {
        String[] labels = {
                "tpmt", "tpmh", "homes", "sethome", "home", "delhome", "edithome",
                "tpa", "tpahere", "tpaall", "ta", "td",
                "warp", "setwarp", "delwarp", "back", "dback", "riverteleport"
        };
        for (String label : labels) {
            org.bukkit.command.PluginCommand command = plugin.getCommand(label);
            if (command != null) {
                command.setExecutor(this);
                command.setTabCompleter(this);
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName()) {
            case "tpmt":
                return menu(sender, player -> plugin.menus().openTpaMenu(player));
            case "tpmh":
                return menu(sender, player -> plugin.menus().openHomeMenu(player));
            case "homes":
                return homes(sender, args);
            case "sethome":
                return setHome(sender, args);
            case "home":
                return goHome(sender, args);
            case "delhome":
                return delHome(sender, args);
            case "edithome":
                return editHome(sender, args);
            case "tpa":
                return tpaRequest(sender, args, false);
            case "tpahere":
                return tpaRequest(sender, args, true);
            case "tpaall":
                return playerOnly(sender, player -> {
                    int count = plugin.tpaManager().requestAll(player);
                    if (count == 0) {
                        Lang.send(player, "tpa.tpaall-none");
                    } else {
                        Lang.send(player, "tpa.tpaall-sent", Lang.pl("count", count));
                    }
                });
            case "ta":
                return playerOnly(sender, player -> plugin.tpaManager().accept(player, firstArg(args)));
            case "td":
                return playerOnly(sender, player -> plugin.tpaManager().deny(player, firstArg(args)));
            case "warp":
                return warp(sender, args);
            case "setwarp":
                return setWarp(sender, args);
            case "delwarp":
                return delWarp(sender, args);
            case "back":
                return playerOnly(sender, player -> plugin.back().back(player));
            case "dback":
                return playerOnly(sender, player -> plugin.menus().openDeathMenu(player));
            case "riverteleport":
                return riverTeleportAdmin(sender, args);
            default:
                return false;
        }
    }

    // ------------------------------------------------------------------
    // admin
    // ------------------------------------------------------------------

    private boolean riverTeleportAdmin(CommandSender sender, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reload(sender);
            return true;
        }
        sender.sendMessage(Lang.parse("<red>用法: /riverteleport reload"));
        return true;
    }

    /** Reloads config.yml plus the language files (messages/dialog/form). */
    private void reload(CommandSender sender) {
        plugin.reloadConfig();
        Lang.load(plugin);
        Lang.send(sender, "admin.reload");
    }

    // ------------------------------------------------------------------
    // menu commands
    // ------------------------------------------------------------------

    private boolean menu(CommandSender sender, java.util.function.Consumer<Player> action) {
        return playerOnly(sender, action);
    }

    private boolean homes(CommandSender sender, String[] args) {
        return playerOnly(sender, viewer -> {
            if (args.length == 0) {
                plugin.menus().openHomeMenu(viewer);
                return;
            }
            if (!viewer.hasPermission("riverteleport.admin.viewhomes")) {
                Lang.send(viewer, "errors.no-permission");
                return;
            }
            OfflinePlayer target = resolveOffline(args[0]);
            if (target == null) {
                Lang.send(viewer, "errors.player-not-found", Lang.pl("player", args[0]));
                return;
            }
            plugin.menus().openHomeMenu(viewer, target.getUniqueId());
        });
    }

    // ------------------------------------------------------------------
    // home commands
    // ------------------------------------------------------------------

    private boolean setHome(CommandSender sender, String[] args) {
        return playerOnly(sender, player ->
                plugin.homes().setHome(player, String.join(" ", args)));
    }

    private boolean goHome(CommandSender sender, String[] args) {
        return playerOnly(sender, player -> {
            HomeManager homes = plugin.homes();
            UUID id = player.getUniqueId();
            Home home;
            if (args.length == 0) {
                home = homes.latest(id);
                if (home == null) {
                    Lang.send(player, "home.no-homes");
                    return;
                }
            } else {
                String name = String.join(" ", args);
                home = homes.get(id, name);
                if (home == null) {
                    Lang.send(player, "home.not-found", Lang.pl("name", name));
                    return;
                }
            }
            Location location = home.location();
            if (location == null) {
                Lang.send(player, "errors.world-not-loaded", Lang.pl("world", home.worldName()));
                return;
            }
            String homeName = home.name();
            plugin.teleport().startTeleport(player, location,
                    () -> Lang.send(player, "home.teleported", Lang.pl("name", homeName)));
        });
    }

    private boolean delHome(CommandSender sender, String[] args) {
        return playerOnly(sender, player -> {
            if (args.length == 0) {
                player.sendMessage(Lang.parse("<red>用法: /delhome <家名称>"));
                return;
            }
            String name = String.join(" ", args);
            if (plugin.homes().remove(player.getUniqueId(), name)) {
                Lang.send(player, "home.removed", Lang.pl("name", name));
            } else {
                Lang.send(player, "home.not-found", Lang.pl("name", name));
            }
        });
    }

    private boolean editHome(CommandSender sender, String[] args) {
        return playerOnly(sender, player -> {
            if (args.length == 0) {
                player.sendMessage(Lang.parse("<red>用法: /edithome <家名称>"));
                return;
            }
            String name = String.join(" ", args);
            if (!plugin.homes().containsName(player.getUniqueId(), name)) {
                Lang.send(player, "home.not-found", Lang.pl("name", name));
                return;
            }
            plugin.menus().openHomeDetail(player, name);
        });
    }

    // ------------------------------------------------------------------
    // tpa commands
    // ------------------------------------------------------------------

    private boolean tpaRequest(CommandSender sender, String[] args, boolean here) {
        return playerOnly(sender, player -> {
            if (args.length == 0) {
                player.sendMessage(Lang.parse(here ? "<red>用法: /tpahere <玩家>" : "<red>用法: /tpa <玩家>"));
                return;
            }
            Player target = plugin.getServer().getPlayer(args[0]);
            if (target == null) {
                Lang.send(player, "tpa.not-online", Lang.pl("player", args[0]));
                return;
            }
            plugin.tpaManager().request(player, target,
                    here ? TpaManager.Mode.TPA_HERE : TpaManager.Mode.TPA);
        });
    }

    // ------------------------------------------------------------------
    // warp commands
    // ------------------------------------------------------------------

    private boolean warp(CommandSender sender, String[] args) {
        return playerOnly(sender, player -> {
            WarpManager warps = plugin.warps();
            if (args.length == 0) {
                List<String> names = warps.all().stream().map(Warp::name).collect(Collectors.toList());
                player.sendMessage(Lang.parse(names.isEmpty()
                        ? "<red>当前没有传送点。"
                        : "<yellow>传送点: <white>" + String.join(", ", names)));
                return;
            }
            String name = String.join(" ", args);
            Warp warp = warps.get(name);
            if (warp == null) {
                Lang.send(player, "warp.not-found", Lang.pl("name", name));
                return;
            }
            Location location = warp.location();
            if (location == null) {
                Lang.send(player, "errors.world-not-loaded", Lang.pl("world", warp.worldName()));
                return;
            }
            plugin.teleport().startTeleport(player, location,
                    () -> Lang.send(player, "warp.teleported", Lang.pl("name", warp.name())));
        });
    }

    private boolean setWarp(CommandSender sender, String[] args) {
        return playerOnly(sender, player -> {
            if (args.length == 0) {
                player.sendMessage(Lang.parse("<red>用法: /setwarp <名称>"));
                return;
            }
            String name = Names.sanitize(String.join(" ", args), maxWarpNameLength());
            if (name == null) {
                Lang.send(player, "warp.invalid-name");
                return;
            }
            Warp saved = plugin.warps().save(Warp.of(name, player.getLocation(), System.currentTimeMillis()));
            Lang.send(player, "warp.set", Lang.pl("name", saved.name()));
        });
    }

    private boolean delWarp(CommandSender sender, String[] args) {
        return playerOnly(sender, player -> {
            if (args.length == 0) {
                player.sendMessage(Lang.parse("<red>用法: /delwarp <名称>"));
                return;
            }
            String name = String.join(" ", args);
            if (plugin.warps().remove(name)) {
                Lang.send(player, "warp.removed", Lang.pl("name", name));
            } else {
                Lang.send(player, "warp.not-found", Lang.pl("name", name));
            }
        });
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private static String firstArg(String[] args) {
        return args.length == 0 ? null : args[0];
    }

    private boolean playerOnly(CommandSender sender, java.util.function.Consumer<Player> action) {
        if (!(sender instanceof Player player)) {
            Lang.send(sender, "errors.not-a-player");
            return true;
        }
        action.accept(player);
        return true;
    }

    private OfflinePlayer resolveOffline(String name) {
        Player online = plugin.getServer().getPlayer(name);
        if (online != null) {
            return online;
        }
        OfflinePlayer offline = plugin.getServer().getOfflinePlayer(name);
        // Only treat it as a real player if they have actually joined before.
        return offline.hasPlayedBefore() ? offline : null;
    }

    private int maxWarpNameLength() {
        return plugin.getConfig().getInt("warps.max-name-length", 24);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!(sender instanceof Player player)) {
            return out;
        }
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(java.util.Locale.ROOT);
        switch (command.getName()) {
            case "tpa":
            case "tpahere":
            case "homes":
                if (args.length == 1) {
                    for (Player p : plugin.getServer().getOnlinePlayers()) {
                        if (!p.equals(player) && p.getName().toLowerCase(java.util.Locale.ROOT).startsWith(prefix)) {
                            out.add(p.getName());
                        }
                    }
                }
                break;
            case "home":
            case "delhome":
            case "edithome":
                if (args.length == 1) {
                    for (Home home : plugin.homes().homes(player.getUniqueId())) {
                        if (home.name().toLowerCase(java.util.Locale.ROOT).startsWith(prefix)) {
                            out.add(home.name());
                        }
                    }
                }
                break;
            case "warp":
            case "delwarp":
                if (args.length == 1) {
                    for (Warp warp : plugin.warps().all()) {
                        if (warp.name().toLowerCase(java.util.Locale.ROOT).startsWith(prefix)) {
                            out.add(warp.name());
                        }
                    }
                }
                break;
            case "ta":
            case "td":
                if (args.length == 1) {
                    for (String name : plugin.tpaManager().pendingSenderNames(player.getUniqueId())) {
                        if (name.toLowerCase(java.util.Locale.ROOT).startsWith(prefix)) {
                            out.add(name);
                        }
                    }
                }
                break;
            default:
                break;
        }
        return out;
    }
}
