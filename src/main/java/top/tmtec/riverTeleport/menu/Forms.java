package top.tmtec.riverTeleport.menu;

import org.geysermc.cumulus.component.InputComponent;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.Form;
import org.geysermc.cumulus.form.ModalForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.floodgate.api.FloodgateApi;
import top.tmtec.riverTeleport.RiverTeleport;
import top.tmtec.riverTeleport.manager.DeathManager;
import top.tmtec.riverTeleport.manager.HomeManager;
import top.tmtec.riverTeleport.manager.TeleportManager;
import top.tmtec.riverTeleport.manager.TpaManager;
import top.tmtec.riverTeleport.model.Death;
import top.tmtec.riverTeleport.model.Home;
import top.tmtec.riverTeleport.util.Lang;
import top.tmtec.riverTeleport.util.Names;
import top.tmtec.riverTeleport.util.Tasks;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Bedrock-player renderer: sends native GeyserMC Cumulus Forms through Floodgate.
 *
 * <p>The screens mirror the Java {@link Dialogs} layout 1:1. Bedrock forms can't
 * mix text inputs with a button list, so (as on Java) the TPA search lives in its
 * own screen; a Bedrock custom form's built-in submit acts as the confirm button.
 * All text comes from form.yml via {@link Lang#formLegacy(String, net.kyori.adventure.text.minimessage.tag.resolver.TagResolver...)}.</p>
 *
 * <p>Everything (building, sending, and the response handlers) runs on the
 * viewer's region thread; handlers only capture UUIDs and re-dispatch through
 * {@link #schedule(UUID, Runnable)}.</p>
 */
public final class Forms implements BedrockMenu {

    private final RiverTeleport plugin;
    private final HomeManager homes;
    private final TpaManager tpa;
    private final TeleportManager teleport;
    private final DeathManager deaths;

    public Forms(RiverTeleport plugin, HomeManager homes, TpaManager tpa, TeleportManager teleport,
                 DeathManager deaths) {
        this.plugin = plugin;
        this.homes = homes;
        this.tpa = tpa;
        this.teleport = teleport;
        this.deaths = deaths;
    }

    // ==================================================================
    // public entry points (safe from any thread)
    // ==================================================================

    public void openTpaMenu(Player viewer) {
        Tasks.onPlayer(plugin, viewer, () -> tpaMenu(viewer, "", 0));
    }

    public void openHomeMenu(Player viewer) {
        Tasks.onPlayer(plugin, viewer, () -> homeMenu(viewer, viewer.getUniqueId()));
    }

    public void openHomeMenu(Player viewer, UUID owner) {
        Tasks.onPlayer(plugin, viewer, () -> homeMenu(viewer, owner));
    }

    public void openHomeDetail(Player viewer, String homeName) {
        Tasks.onPlayer(plugin, viewer, () -> homeDetail(viewer, viewer.getUniqueId(), homeName));
    }

    /** /dback: pick one of the player's recent death locations. */
    public void openDeathMenu(Player viewer) {
        Tasks.onPlayer(plugin, viewer, () -> deathMenu(viewer));
    }

    private void deathMenu(Player viewer) {
        UUID viewerId = viewer.getUniqueId();
        List<Death> list = deaths.deaths(viewerId);
        if (list.isEmpty()) {
            Lang.send(viewer, "back.no-death-location");
            return;
        }

        SimpleForm.Builder builder = SimpleForm.builder()
                .title(form("dback-menu.title"))
                .content(form("dback-menu.hint"));
        List<Runnable> actions = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Death death = list.get(i);
            builder = builder.button(form("dback-menu.row",
                    Lang.pl("index", i + 1),
                    Lang.pl("world", death.worldName()),
                    Lang.pl("coords", death.coords())));
            actions.add(() -> deaths.teleportTo(viewer, death));
        }
        builder = builder.button(form("common.close"));
        actions.add(() -> { });

        final List<Runnable> clickActions = List.copyOf(actions);
        send(viewer, builder.validResultHandler((f, resp) -> {
            int id = resp.clickedButtonId();
            if (id >= 0 && id < clickActions.size()) {
                schedule(viewerId, clickActions.get(id));
            }
        }).build());
    }

    // ==================================================================
    // TPA list + search + player actions
    // ==================================================================

    private void tpaMenu(Player viewer, String query, int page) {
        UUID viewerId = viewer.getUniqueId();
        List<MenuUtil.OnlinePlayer> filtered =
                MenuUtil.filter(MenuUtil.visiblePlayers(viewer), query);

        int pages = MenuUtil.pageCount(filtered.size());
        int current = MenuUtil.clampPage(page, pages);
        List<MenuUtil.OnlinePlayer> slice = MenuUtil.slice(filtered, current);
        boolean searching = query != null && !query.trim().isEmpty();
        String q = query == null ? "" : query.trim();

        StringBuilder content = new StringBuilder();
        if (searching) {
            content.append(form("tpa-menu.active-search", Lang.pl("query", q))).append('\n');
        }
        if (pages > 1) {
            content.append(form("common.page-info",
                    Lang.pl("page", current + 1), Lang.pl("pages", pages))).append('\n');
        }
        if (filtered.isEmpty()) {
            content.append(form("tpa-menu.empty"));
        }

        SimpleForm.Builder builder = SimpleForm.builder()
                .title(form("tpa-menu.title"))
                .content(content.toString());
        List<Runnable> actions = new ArrayList<>();

        // Search (opens the dedicated search screen).
        builder = builder.button(form("tpa-menu.search-button"));
        actions.add(() -> searchScreen(viewer, q));

        for (MenuUtil.OnlinePlayer p : slice) {
            builder = builder.button(p.name());
            UUID targetId = p.uuid();
            int backPage = current;
            actions.add(() -> playerMenu(viewer, targetId, q, backPage));
        }

        if (searching) {
            builder = builder.button(form("tpa-menu.clear-search"));
            actions.add(() -> tpaMenu(viewer, "", 0));
        }
        if (pages > 1) {
            if (current > 0) {
                builder = builder.button(form("common.prev-page"));
                actions.add(() -> tpaMenu(viewer, q, current - 1));
            }
            if (current < pages - 1) {
                builder = builder.button(form("common.next-page"));
                actions.add(() -> tpaMenu(viewer, q, current + 1));
            }
        }
        // Explicit close button (tapping outside the form also closes it).
        builder = builder.button(form("common.close"));
        actions.add(() -> { });

        final List<Runnable> clickActions = List.copyOf(actions);
        SimpleForm form = builder.validResultHandler((f, resp) -> {
            int id = resp.clickedButtonId();
            if (id >= 0 && id < clickActions.size()) {
                Runnable action = clickActions.get(id);
                schedule(viewerId, action);
            }
        }).build();

        send(viewer, form);
    }

    /** Confirm-only search screen (one input; Bedrock's submit acts as 确定). */
    private void searchScreen(Player viewer, String prefill) {
        UUID viewerId = viewer.getUniqueId();
        String previous = prefill == null ? "" : prefill;

        CustomForm.Builder builder = CustomForm.builder()
                .title(form("tpa-search.title"))
                .component(InputComponent.of(form("tpa-search.input"), "", previous));

        builder = builder.validResultHandler((f, resp) -> {
            String text = resp.asInput();
            String query = text == null ? "" : text.trim();
            schedule(viewerId, () -> tpaMenu(viewer, query, 0));
        });
        builder = builder.closedResultHandler(() ->
                schedule(viewerId, () -> tpaMenu(viewer, previous, 0)));

        send(viewer, builder.build());
    }

    private void playerMenu(Player viewer, UUID targetId, String backQuery, int backPage) {
        Player target = plugin.getServer().getPlayer(targetId);
        if (target == null || !target.isOnline()) {
            viewer.sendMessage(Lang.dlg("player-menu.player-offline"));
            tpaMenu(viewer, backQuery, backPage);
            return;
        }
        String name = target.getName();
        UUID viewerId = viewer.getUniqueId();

        SimpleForm.Builder builder = SimpleForm.builder()
                .title(form("player-menu.title", Lang.pl("player", name)))
                .content(form("player-menu.body-line", Lang.pl("player", name)));
        List<Runnable> actions = new ArrayList<>();

        builder = builder.button(form("player-menu.tpa-button"));
        actions.add(() -> requestTo(viewer, targetId, backQuery, backPage, TpaManager.Mode.TPA));
        builder = builder.button(form("player-menu.tpahere-button"));
        actions.add(() -> requestTo(viewer, targetId, backQuery, backPage, TpaManager.Mode.TPA_HERE));
        builder = builder.button(form("common.back"));
        actions.add(() -> tpaMenu(viewer, backQuery, backPage));
        builder = builder.button(form("common.close"));
        actions.add(() -> { });

        final List<Runnable> clickActions = List.copyOf(actions);
        SimpleForm form = builder.validResultHandler((f, resp) -> {
            int id = resp.clickedButtonId();
            if (id >= 0 && id < clickActions.size()) {
                schedule(viewerId, clickActions.get(id));
            }
        }).build();

        send(viewer, form);
    }

    private void requestTo(Player viewer, UUID targetId, String backQuery, int backPage, TpaManager.Mode mode) {
        Player target = plugin.getServer().getPlayer(targetId);
        if (target == null || !target.isOnline()) {
            viewer.sendMessage(Lang.dlg("player-menu.player-offline"));
            tpaMenu(viewer, backQuery, backPage);
            return;
        }
        tpa.request(viewer, target, mode);
    }

    // ==================================================================
    // Home menus
    // ==================================================================

    private void homeMenu(Player viewer, UUID owner) {
        boolean own = owner.equals(viewer.getUniqueId());
        List<Home> list = homes.homes(owner);
        UUID viewerId = viewer.getUniqueId();

        String title = own
                ? form("home-menu.title", Lang.pl("count", list.size()))
                : form("home-menu-other.title",
                        Lang.pl("player", playerDisplayName(owner)),
                        Lang.pl("count", list.size()));

        String content = list.isEmpty()
                ? form(own ? "home-menu.empty" : "home-menu-other.empty")
                : "";

        SimpleForm.Builder builder = SimpleForm.builder().title(title).content(content);
        List<Runnable> actions = new ArrayList<>();

        if (own) {
            builder = builder.button(form("home-create.button"));
            actions.add(() -> homeCreate(viewer));
        }
        for (int i = 0; i < list.size(); i++) {
            Home home = list.get(i);
            String label = form("home-menu.row", Lang.pl("name", home.name()));
            if (i == 0) {
                label = label + " " + form("home-menu.row-newest-tag");
            }
            builder = builder.button(label);
            String homeName = home.name();
            actions.add(() -> homeDetail(viewer, owner, homeName));
        }
        builder = builder.button(form("common.close"));
        actions.add(() -> { });

        final List<Runnable> clickActions = List.copyOf(actions);
        SimpleForm form = builder.validResultHandler((f, resp) -> {
            int id = resp.clickedButtonId();
            if (id >= 0 && id < clickActions.size()) {
                schedule(viewerId, clickActions.get(id));
            }
        }).build();

        send(viewer, form);
    }

    /** Create-home screen: one name input (Bedrock submit = 确定); shared /sethome logic. */
    private void homeCreate(Player viewer) {
        UUID viewerId = viewer.getUniqueId();

        CustomForm.Builder builder = CustomForm.builder()
                .title(form("home-create.title"))
                .component(InputComponent.of(form("home-create.input-label"), "", ""));

        builder = builder.validResultHandler((f, resp) -> {
            String text = resp.asInput();
            schedule(viewerId, () -> {
                plugin.homes().setHome(viewer, text == null ? "" : text);
                homeMenu(viewer, viewerId);
            });
        });
        builder = builder.closedResultHandler(() ->
                schedule(viewerId, () -> homeMenu(viewer, viewerId)));

        send(viewer, builder.build());
    }

    private void homeDetail(Player viewer, UUID owner, String homeName) {
        Home home = homes.get(owner, homeName);
        if (home == null) {
            Lang.send(viewer, "home.not-found", Lang.pl("name", homeName));
            homeMenu(viewer, owner);
            return;
        }
        UUID viewerId = viewer.getUniqueId();

        SimpleForm.Builder builder = SimpleForm.builder()
                .title(form("home-detail.title", Lang.pl("name", home.name())))
                .content(form("home-detail.body",
                        Lang.pl("world", home.worldName()),
                        Lang.pl("coords", home.coords()),
                        Lang.pl("time", MenuUtil.formatTime(home.created()))));
        List<Runnable> actions = new ArrayList<>();

        builder = builder.button(form("home-detail.teleport-button"));
        actions.add(() -> teleportHome(viewer, home));
        builder = builder.button(form("home-detail.rename-button"));
        actions.add(() -> homeRename(viewer, owner, homeName));
        builder = builder.button(form("home-detail.delete-button"));
        actions.add(() -> homeDelete(viewer, owner, homeName));
        builder = builder.button(form("common.back"));
        actions.add(() -> homeMenu(viewer, owner));
        builder = builder.button(form("common.close"));
        actions.add(() -> { });

        final List<Runnable> clickActions = List.copyOf(actions);
        SimpleForm form = builder.validResultHandler((f, resp) -> {
            int id = resp.clickedButtonId();
            if (id >= 0 && id < clickActions.size()) {
                schedule(viewerId, clickActions.get(id));
            }
        }).build();

        send(viewer, form);
    }

    private void teleportHome(Player viewer, Home home) {
        Location location = home.location();
        if (location == null) {
            Lang.send(viewer, "errors.world-not-loaded", Lang.pl("world", home.worldName()));
            return;
        }
        String name = home.name();
        teleport.startTeleport(viewer, location, () ->
                Lang.send(viewer, "home.teleported", Lang.pl("name", name)));
    }

    private void homeRename(Player viewer, UUID owner, String homeName) {
        UUID viewerId = viewer.getUniqueId();

        CustomForm.Builder builder = CustomForm.builder()
                .title(form("home-rename.title", Lang.pl("name", homeName)))
                .component(InputComponent.of(form("home-rename.input-label"), "", homeName));

        builder = builder.validResultHandler((f, resp) -> {
            String text = resp.asInput();
            schedule(viewerId, () -> applyRename(viewer, owner, homeName, text == null ? "" : text));
        });
        builder = builder.closedResultHandler(() ->
                schedule(viewerId, () -> homeDetail(viewer, owner, homeName)));

        send(viewer, builder.build());
    }

    private void applyRename(Player viewer, UUID owner, String oldName, String newNameRaw) {
        if (newNameRaw.equalsIgnoreCase(oldName)) {
            homeDetail(viewer, owner, oldName);
            return;
        }
        String cleaned = Names.sanitize(newNameRaw, plugin.getConfig().getInt("homes.max-name-length", 24));
        if (cleaned == null) {
            Lang.send(viewer, "home.invalid-name");
            homeDetail(viewer, owner, oldName);
            return;
        }
        if (homes.containsName(owner, cleaned)) {
            Lang.send(viewer, "home.name-exists", Lang.pl("name", cleaned));
            homeDetail(viewer, owner, oldName);
            return;
        }
        Home renamed = homes.rename(owner, oldName, cleaned);
        if (renamed == null) {
            Lang.send(viewer, "home.invalid-name");
        } else {
            Lang.send(viewer, "home.rename-success", Lang.pl("name", renamed.name()));
        }
        homeMenu(viewer, owner);
    }

    private void homeDelete(Player viewer, UUID owner, String homeName) {
        UUID viewerId = viewer.getUniqueId();

        ModalForm.Builder builder = ModalForm.builder()
                .title(form("home-delete.title"))
                .content(form("home-delete.body", Lang.pl("name", homeName)))
                .button1(form("home-delete.confirm-button"))
                .button2(form("home-delete.cancel-button"));

        builder = builder.validResultHandler((f, resp) -> {
            boolean confirmed = resp.clickedFirst();
            schedule(viewerId, () -> {
                if (confirmed) {
                    if (homes.remove(owner, homeName)) {
                        Lang.send(viewer, "home.removed", Lang.pl("name", homeName));
                    } else {
                        Lang.send(viewer, "home.not-found", Lang.pl("name", homeName));
                    }
                    homeMenu(viewer, owner);
                } else {
                    homeDetail(viewer, owner, homeName);
                }
            });
        });

        send(viewer, builder.build());
    }

    // ==================================================================
    // helpers
    // ==================================================================

    private void schedule(UUID viewerId, Runnable action) {
        Player p = plugin.getServer().getPlayer(viewerId);
        if (p != null && p.isOnline()) {
            Tasks.onPlayer(plugin, p, action);
        }
    }

    private void send(Player viewer, Form form) {
        // This class is only ever loaded when Floodgate is enabled (see RiverTeleport#onEnable),
        // so direct references to the Floodgate API are safe here.
        try {
            FloodgateApi.getInstance().sendForm(viewer.getUniqueId(), form);
        } catch (Throwable t) {
            plugin.getLogger().warning("发送基岩版 Form 失败: " + t.getMessage());
        }
    }

    private static String form(String path, net.kyori.adventure.text.minimessage.tag.resolver.TagResolver... resolvers) {
        return Lang.formLegacy(path, resolvers);
    }

    private String playerDisplayName(UUID uuid) {
        Player online = plugin.getServer().getPlayer(uuid);
        if (online != null) {
            return online.getName();
        }
        String name = plugin.getServer().getOfflinePlayer(uuid).getName();
        return name != null ? name : uuid.toString().substring(0, 8);
    }
}
