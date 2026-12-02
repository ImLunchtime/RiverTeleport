package top.tmtec.riverTeleport.menu;

import top.tmtec.riverTeleport.manager.DeathManager;
import top.tmtec.riverTeleport.util.Bedrock;
import top.tmtec.riverTeleport.util.Lang;

import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Picks the renderer for a given viewer:
 * <ul>
 *   <li>Bedrock + Floodgate → native {@link Forms};</li>
 *   <li>Bedrock without Floodgate → refuse with a hint (menus can't be shown);</li>
 *   <li>Java → native {@link Dialogs}.</li>
 * </ul>
 */
public final class Menus {

    private final Dialogs dialogs;
    private final Forms forms;
    private final DeathManager deaths;

    public Menus(Dialogs dialogs, Forms forms, DeathManager deaths) {
        this.dialogs = dialogs;
        this.forms = forms;
        this.deaths = deaths;
    }

    public void openTpaMenu(Player viewer) {
        route(viewer, () -> dialogs.openTpaMenu(viewer), () -> forms.openTpaMenu(viewer));
    }

    public void openHomeMenu(Player viewer) {
        route(viewer, () -> dialogs.openHomeMenu(viewer), () -> forms.openHomeMenu(viewer));
    }

    public void openHomeMenu(Player viewer, UUID owner) {
        route(viewer, () -> dialogs.openHomeMenu(viewer, owner), () -> forms.openHomeMenu(viewer, owner));
    }

    public void openHomeDetail(Player viewer, String homeName) {
        route(viewer, () -> dialogs.openHomeDetail(viewer, homeName), () -> forms.openHomeDetail(viewer, homeName));
    }

    /** /dback chooser; refuses early when the player has no recorded deaths. */
    public void openDeathMenu(Player viewer) {
        if (deaths.deaths(viewer.getUniqueId()).isEmpty()) {
            Lang.send(viewer, "back.no-death-location");
            return;
        }
        route(viewer, () -> dialogs.openDeathMenu(viewer), () -> forms.openDeathMenu(viewer));
    }

    private void route(Player viewer, Runnable javaAction, Runnable bedrockAction) {
        if (Bedrock.canUseForms(viewer)) {
            bedrockAction.run();
        } else if (Bedrock.isBedrock(viewer)) {
            Lang.send(viewer, "errors.menu-floodgate-required");
        } else {
            javaAction.run();
        }
    }
}
