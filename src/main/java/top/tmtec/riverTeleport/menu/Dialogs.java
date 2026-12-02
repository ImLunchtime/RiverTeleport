package top.tmtec.riverTeleport.menu;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.DialogInstancesProvider;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import io.papermc.paper.registry.data.dialog.type.MultiActionType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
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
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Java-player renderer: builds Paper native Dialogs.
 *
 * <p>Menus are re-created per open with callbacks capturing the relevant UUIDs
 * (never the {@link Player} object, to avoid pinning players for the callback
 * lifetime). All resulting actions are dispatched back onto the viewer's region
 * thread. The TPA player search lives in its own confirm-only sub-dialog so it
 * can be mirrored 1:1 by the Bedrock Form renderer.</p>
 */
public final class Dialogs {

    private static final int BUTTON_COLUMNS = 1;
    private static final ClickCallback.Options CLICK_OPTIONS = ClickCallback.Options.builder()
            .lifetime(java.time.Duration.ofMinutes(30))
            .uses(ClickCallback.UNLIMITED_USES)
            .build();

    private final RiverTeleport plugin;
    private final HomeManager homes;
    private final TpaManager tpa;
    private final TeleportManager teleport;
    private final DeathManager deaths;

    public Dialogs(RiverTeleport plugin, HomeManager homes, TpaManager tpa, TeleportManager teleport,
                   DeathManager deaths) {
        this.plugin = plugin;
        this.homes = homes;
        this.tpa = tpa;
        this.teleport = teleport;
        this.deaths = deaths;
    }

    // ==================================================================
    // public entry points (safe to call from any thread)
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
        List<Death> list = deaths.deaths(viewer.getUniqueId());
        if (list.isEmpty()) {
            Lang.send(viewer, "back.no-death-location");
            return;
        }
        UUID viewerId = viewer.getUniqueId();
        List<ActionButton> actions = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Death death = list.get(i);
            Component label = Lang.dlg("dback-menu.row",
                    Lang.pl("index", i + 1),
                    Lang.pl("world", death.worldName()),
                    Lang.pl("coords", death.coords()));
            Component tooltip = Lang.dlg("dback-menu.row-tooltip",
                    Lang.pl("time", MenuUtil.formatTime(death.created())));
            actions.add(button(viewerId, label, tooltip, view -> deaths.teleportTo(viewer, death)));
        }
        showMultiAction(viewer, Lang.dlg("dback-menu.title"), List.of(), List.of(), actions);
    }

    // ==================================================================
    // TPA menu
    // ==================================================================

    /** Player list page. The search is edited on a separate confirm-only screen. */
    private void tpaMenu(Player viewer, String search, int page) {
        String query = search == null ? "" : search.trim();
        List<MenuUtil.OnlinePlayer> filtered =
                MenuUtil.filter(MenuUtil.visiblePlayers(viewer), query);

        int pages = MenuUtil.pageCount(filtered.size());
        int current = MenuUtil.clampPage(page, pages);
        List<MenuUtil.OnlinePlayer> slice = MenuUtil.slice(filtered, current);
        UUID viewerId = viewer.getUniqueId();
        boolean searching = !query.isEmpty();

        List<Component> bodyLines = new ArrayList<>();
        if (searching) {
            bodyLines.add(Lang.dlg("tpa-menu.active-search", Lang.pl("query", query)));
        }
        if (pages > 1) {
            bodyLines.add(Lang.dlg("common.page-info",
                    Lang.pl("page", current + 1), Lang.pl("pages", pages)));
        }
        if (filtered.isEmpty()) {
            bodyLines.add(Lang.dlg("tpa-menu.empty"));
        }

        List<ActionButton> actions = new ArrayList<>();
        // Opens the search sub-screen (no input here — mirrors the Form layout).
        actions.add(button(viewerId, Lang.dlg("tpa-menu.search-button"),
                Lang.dlg("tpa-menu.search-tooltip"), view -> searchScreen(viewer, query)));

        for (MenuUtil.OnlinePlayer p : slice) {
            UUID targetId = p.uuid();
            Component label = Component.text(p.name());
            Component tooltip = Lang.dlg("tpa-menu.player-tooltip", Lang.pl("player", p.name()));
            String backQuery = query;
            int backPage = current;
            actions.add(button(viewerId, label, tooltip, view ->
                    playerMenu(viewer, targetId, backQuery, backPage)));
        }

        if (searching) {
            actions.add(button(viewerId, Lang.dlg("tpa-menu.clear-search"), null,
                    view -> tpaMenu(viewer, "", 0)));
        }
        if (pages > 1) {
            if (current > 0) {
                actions.add(button(viewerId, Lang.dlg("common.prev-page"), null,
                        view -> tpaMenu(viewer, query, current - 1)));
            }
            if (current < pages - 1) {
                actions.add(button(viewerId, Lang.dlg("common.next-page"), null,
                        view -> tpaMenu(viewer, query, current + 1)));
            }
        }

        showMultiAction(viewer, Lang.dlg("tpa-menu.title"), bodyLines, List.of(), actions);
    }

    /** Confirm-only search screen: one text input + one 确定 button. */
    private void searchScreen(Player viewer, String prefill) {
        UUID viewerId = viewer.getUniqueId();
        DialogInput input = DialogInput.text("search", Lang.dlg("tpa-search.input"))
                .initial(prefill == null ? "" : prefill)
                .maxLength(32)
                .build();

        ActionButton confirm = button(viewerId, Lang.dlg("tpa-search.confirm"), null, view -> {
            String text = view.getText("search");
            tpaMenu(viewer, text == null ? "" : text.trim(), 0);
        });

        List<Component> body = List.of(Lang.dlg("tpa-search.hint"));
        DialogType type = DialogType.notice(confirm);
        show(viewer, Lang.dlg("tpa-search.title"), body, List.of(input), type);
    }

    private void playerMenu(Player viewer, UUID targetId, String backQuery, int backPage) {
        Player target = plugin.getServer().getPlayer(targetId);
        if (target == null || !target.isOnline()) {
            viewer.sendMessage(Lang.dlg("player-menu.player-offline"));
            tpaMenu(viewer, "", 0);
            return;
        }
        String name = target.getName();
        UUID viewerId = viewer.getUniqueId();
        Component title = Lang.dlg("player-menu.title", Lang.pl("player", name));
        List<Component> body = List.of(Lang.dlg("player-menu.body-line", Lang.pl("player", name)));
        List<ActionButton> actions = new ArrayList<>();
        actions.add(button(viewerId, Lang.dlg("player-menu.tpa-button"), null, view ->
                requestTo(viewer, targetId, backQuery, backPage, TpaManager.Mode.TPA)));
        actions.add(button(viewerId, Lang.dlg("player-menu.tpahere-button"), null, view ->
                requestTo(viewer, targetId, backQuery, backPage, TpaManager.Mode.TPA_HERE)));
        actions.add(button(viewerId, Lang.dlg("common.back"), null, view ->
                tpaMenu(viewer, backQuery, backPage)));

        showMultiAction(viewer, title, body, List.of(), actions);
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

        Component title = own
                ? Lang.dlg("home-menu.title", Lang.pl("count", list.size()))
                : Lang.dlg("home-menu-other.title",
                        Lang.pl("player", playerDisplayName(owner)),
                        Lang.pl("count", list.size()));

        List<Component> body = new ArrayList<>();
        if (list.isEmpty()) {
            body.add(Lang.dlg(own ? "home-menu.empty" : "home-menu-other.empty"));
        }

        List<ActionButton> actions = new ArrayList<>();
        if (own) {
            actions.add(button(viewerId, Lang.dlg("home-create.button"), null,
                    view -> homeCreate(viewer)));
        }
        for (int i = 0; i < list.size(); i++) {
            Home home = list.get(i);
            Component label = homeRowLabel(home, i == 0);
            Component tooltip = Lang.dlg("home-menu.row-tooltip",
                    Lang.pl("world", home.worldName()), Lang.pl("coords", home.coords()));
            actions.add(button(viewerId, label, tooltip, view ->
                    homeDetail(viewer, owner, home.name())));
        }

        showMultiAction(viewer, title, body, List.of(), actions);
    }

    /** Create-home screen: one name input with 确定 / 取消 (shared /sethome logic). */
    private void homeCreate(Player viewer) {
        UUID viewerId = viewer.getUniqueId();
        List<DialogInput> inputs = List.of(
                DialogInput.text("name", Lang.dlg("home-create.input-label"))
                        .initial("")
                        .maxLength(plugin.getConfig().getInt("homes.max-name-length", 24))
                        .build()
        );
        ActionButton confirm = button(viewerId, Lang.dlg("home-create.confirm-button"), null, view -> {
            String typed = view.getText("name");
            plugin.homes().setHome(viewer, typed == null ? "" : typed);
            homeMenu(viewer, viewerId);
        });
        ActionButton cancel = button(viewerId, Lang.dlg("home-create.cancel-button"), null,
                view -> homeMenu(viewer, viewerId));

        showConfirmation(viewer, Lang.dlg("home-create.title"), List.of(), inputs, confirm, cancel);
    }

    private Component homeRowLabel(Home home, boolean newest) {
        if (!newest) {
            return Lang.dlg("home-menu.row", Lang.pl("name", home.name()));
        }
        return Lang.parse(Lang.raw(Lang.DIALOG, "home-menu.row") + " " + Lang.raw(Lang.DIALOG, "home-menu.row-newest-tag"),
                Lang.pl("name", home.name()));
    }

    private void homeDetail(Player viewer, UUID owner, String homeName) {
        Home home = homes.get(owner, homeName);
        if (home == null) {
            Lang.send(viewer, "home.not-found", Lang.pl("name", homeName));
            homeMenu(viewer, owner);
            return;
        }
        UUID viewerId = viewer.getUniqueId();
        Component title = Lang.dlg("home-detail.title", Lang.pl("name", home.name()));
        List<Component> body = List.of(Lang.dlg("home-detail.body",
                Lang.pl("world", home.worldName()),
                Lang.pl("coords", home.coords()),
                Lang.pl("time", MenuUtil.formatTime(home.created()))));

        List<ActionButton> actions = new ArrayList<>();
        actions.add(button(viewerId, Lang.dlg("home-detail.teleport-button"), null, view ->
                teleportHome(viewer, home)));
        actions.add(button(viewerId, Lang.dlg("home-detail.rename-button"), null, view ->
                homeRename(viewer, owner, home.name())));
        actions.add(button(viewerId, Lang.dlg("home-detail.delete-button"), null, view ->
                homeDelete(viewer, owner, home.name())));
        actions.add(button(viewerId, Lang.dlg("common.back"), null, view ->
                homeMenu(viewer, owner)));

        showMultiAction(viewer, title, body, List.of(), actions);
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
        List<DialogInput> inputs = List.of(
                DialogInput.text("name", Lang.dlg("home-rename.input-label"))
                        .initial(homeName)
                        .maxLength(plugin.getConfig().getInt("homes.max-name-length", 24))
                        .build()
        );
        Component title = Lang.dlg("home-rename.title", Lang.pl("name", homeName));

        ActionButton confirm = button(viewerId, Lang.dlg("home-rename.confirm-button"), null, view -> {
            String typed = view.getText("name");
            applyRename(viewer, owner, homeName, typed == null ? "" : typed);
        });
        ActionButton cancel = button(viewerId, Lang.dlg("home-rename.cancel-button"), null,
                view -> homeDetail(viewer, owner, homeName));

        showConfirmation(viewer, title, List.of(), inputs, confirm, cancel);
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
        Component title = Lang.dlg("home-delete.title");
        List<Component> body = List.of(Lang.dlg("home-delete.body", Lang.pl("name", homeName)));

        ActionButton confirm = button(viewerId, Lang.dlg("home-delete.confirm-button"), null, view -> {
            if (homes.remove(owner, homeName)) {
                Lang.send(viewer, "home.removed", Lang.pl("name", homeName));
            } else {
                Lang.send(viewer, "home.not-found", Lang.pl("name", homeName));
            }
            homeMenu(viewer, owner);
        });
        ActionButton cancel = button(viewerId, Lang.dlg("home-delete.cancel-button"), null,
                view -> homeDetail(viewer, owner, homeName));

        showConfirmation(viewer, title, body, List.of(), confirm, cancel);
    }

    // ==================================================================
    // dialog construction helpers
    // ==================================================================

    /** Multi-action (list-like) dialog. */
    private void showMultiAction(Player viewer, Component title, List<Component> body,
                                 List<DialogInput> inputs, List<ActionButton> actions) {
        UUID viewerId = viewer.getUniqueId();
        ActionButton close = closeButton(viewerId);

        // MultiActionType forbids an empty action list — fall back to a notice
        // dialog (e.g. an admin viewing a player who has no homes).
        if (actions.isEmpty()) {
            show(viewer, title, body, inputs, DialogType.notice(close));
            return;
        }

        MultiActionType type = DialogType.multiAction(actions)
                .columns(BUTTON_COLUMNS)
                .exitAction(close)
                .build();

        show(viewer, title, body, inputs, type);
    }

    /** Two-button confirmation dialog (rename / delete). */
    private void showConfirmation(Player viewer, Component title, List<Component> body,
                                  List<DialogInput> inputs, ActionButton accept, ActionButton deny) {
        DialogType type = DialogType.confirmation(accept, deny);
        show(viewer, title, body, inputs, type);
    }

    private void show(Player viewer, Component title, List<Component> body,
                      List<DialogInput> inputs, DialogType type) {
        DialogBase base = DialogBase.builder(title)
                .afterAction(inputs.isEmpty()
                        ? DialogBase.DialogAfterAction.CLOSE
                        : DialogBase.DialogAfterAction.WAIT_FOR_RESPONSE)
                .canCloseWithEscape(true)
                .body(body.stream().map(c -> body(c)).collect(Collectors.toList()))
                .inputs(inputs)
                .build();

        Dialog dialog = Dialog.create(factory ->
                factory.empty().base(base).type(type));
        viewer.showDialog(dialog);
    }

    private ActionButton closeButton(UUID viewerId) {
        return button(viewerId, Lang.dlg("common.close"), null, view -> {
        });
    }

    /** Registers a button whose click runs {@code handler} on the viewer's region. */
    private ActionButton button(UUID viewerId, Component label, Component tooltip,
                                Consumer<io.papermc.paper.dialog.DialogResponseView> handler) {
        DialogActionCallback callback = (view, audience) -> {
            Player p = plugin.getServer().getPlayer(viewerId);
            if (p != null && p.isOnline()) {
                Tasks.onPlayer(plugin, p, () -> handler.accept(view));
            }
        };
        ActionButton.Builder b = ActionButton.builder(label);
        if (tooltip != null && tooltip != Component.empty()) {
            b.tooltip(tooltip);
        }
        b.action(DialogAction.customClick(callback, CLICK_OPTIONS));
        return b.build();
    }

    private static DialogBody body(Component text) {
        return DialogInstancesProvider.instance().plainMessageDialogBody(text);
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
