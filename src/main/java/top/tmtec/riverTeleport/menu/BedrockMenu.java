package top.tmtec.riverTeleport.menu;

import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Bedrock menu renderer contract. Exists so {@link Menus} can hold the
 * Floodgate/Form renderer through an interface that has <b>no</b> Floodgate or
 * Cumulus types in its signatures — the implementation ({@link Forms}) is only
 * loaded when Floodgate is installed.
 */
public interface BedrockMenu {

    void openTpaMenu(Player viewer);

    void openHomeMenu(Player viewer);

    void openHomeMenu(Player viewer, UUID owner);

    void openHomeDetail(Player viewer, String homeName);

    void openDeathMenu(Player viewer);
}
