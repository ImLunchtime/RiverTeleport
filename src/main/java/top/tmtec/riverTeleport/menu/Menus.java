package top.tmtec.riverTeleport.menu;

import top.tmtec.riverTeleport.manager.DeathManager;
import top.tmtec.riverTeleport.util.Bedrock;
import top.tmtec.riverTeleport.util.Lang;

import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Picks the renderer for a given viewer:
 * <ul>
 *   <li>Bedrock + Floodgate → native Form menus ({@link Forms});</li>
 *   <li>Bedrock without Floodgate (or Form support unavailable) → refuse with a hint;</li>
 *   <li>Java → native {@link Dialogs}.</li>
 * </ul>
 *
 * <p>The Bedrock renderer is held through {@link BedrockMenu} and may be
 * {@code null}: Floodgate is an optional dependency and the Form implementation
 * is only instantiated when it is installed.</p>
 */
public final class Menus {

    private final Dialogs dialogs;
    private final BedrockMenu bedrockMenus;
    private final DeathManager deaths;

    public Menus(Dialogs dialogs, BedrockMenu bedrockMenus, DeathManager deaths) {
        this.dialogs = dialogs;
        this.bedrockMenus = bedrockMenus;
        this.deaths = deaths;
    }

    public void openTpaMenu(Player viewer) {
        route(viewer, () -> dialogs.openTpaMenu(viewer), forms -> forms.openTpaMenu(viewer));
    }

    public void openHomeMenu(Player viewer) {
        route(viewer, () -> dialogs.openHomeMenu(viewer), forms -> forms.openHomeMenu(viewer));
    }

    public void openHomeMenu(Player viewer, UUID owner) {
        route(viewer, () -> dialogs.openHomeMenu(viewer, owner), forms -> forms.openHomeMenu(viewer, owner));
    }

    public void openHomeDetail(Player viewer, String homeName) {
        route(viewer, () -> dialogs.openHomeDetail(viewer, homeName),
                forms -> forms.openHomeDetail(viewer, homeName));
    }

    /** /dback chooser; refuses early when the player has no recorded deaths. */
    public void openDeathMenu(Player viewer) {
        if (deaths.deaths(viewer.getUniqueId()).isEmpty()) {
            Lang.send(viewer, "back.no-death-location");
            return;
        }
        route(viewer, () -> dialogs.openDeathMenu(viewer), forms -> forms.openDeathMenu(viewer));
    }

    private void route(Player viewer, Runnable javaAction, java.util.function.Consumer<BedrockMenu> bedrockAction) {
        if (Bedrock.canUseForms(viewer)) {
            if (bedrockMenus != null) {
                bedrockAction.accept(bedrockMenus);
            } else {
                Lang.send(viewer, "errors.menu-floodgate-required");
            }
        } else if (Bedrock.isBedrock(viewer)) {
            Lang.send(viewer, "errors.menu-floodgate-required");
        } else {
            javaAction.run();
        }
    }
}
