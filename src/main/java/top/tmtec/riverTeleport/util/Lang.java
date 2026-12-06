package top.tmtec.riverTeleport.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.List;

/**
 * Access to the text resources (messages.yml, dialog.yml, form.yml).
 *
 * <p>The files live in the plugin data folder so server admins can edit them.
 * Text is parsed with MiniMessage; placeholders use the angle-bracket syntax
 * {@code <name>} and are substituted through the resolver varargs. Bedrock Form
 * screens read form.yml and need plain/legacy text, hence
 * {@link #formLegacy(String, TagResolver...)}.</p>
 */
public final class Lang {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    public static YamlConfiguration MESSAGES;
    public static YamlConfiguration DIALOG;
    public static YamlConfiguration FORM;

    private Lang() {
    }

    /** (Re)load the text files, copying defaults out of the jar on first run. */
    public static void load(Plugin plugin) {
        MESSAGES = loadResource(plugin, "messages.yml");
        DIALOG = loadResource(plugin, "dialog.yml");
        FORM = loadResource(plugin, "form.yml");
    }

    private static YamlConfiguration loadResource(Plugin plugin, String name) {
        File file = new File(plugin.getDataFolder(), name);
        if (!file.exists()) {
            plugin.saveResource(name, false);
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    public static TagResolver pl(String key, Object value) {
        return Placeholder.unparsed(key, value == null ? "" : String.valueOf(value));
    }

    /** Joins a YAML list into one text block, or returns the plain string value. */
    public static String raw(YamlConfiguration cfg, String path) {
        Object value = cfg.get(path);
        if (value instanceof List<?> list) {
            StringBuilder sb = new StringBuilder();
            for (Object o : list) {
                if (o != null) {
                    sb.append(o).append('\n');
                }
            }
            if (sb.length() > 0) {
                sb.setLength(sb.length() - 1);
            }
            return sb.toString();
        }
        return value == null ? null : String.valueOf(value);
    }

    public static Component parse(String text, TagResolver... resolvers) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }
        try {
            return MM.deserialize(text, resolvers);
        } catch (Exception ex) {
            // Never break gameplay because of a bad config line.
            return Component.text(text);
        }
    }

    /**
     * Prepends the configured {@code prefix} from messages.yml. Set
     * {@code prefix: ""} to disable it. Dialog/Form menu text intentionally does
     * <b>not</b> get the chat prefix.
     */
    public static Component withPrefix(Component message) {
        String rawPrefix = raw(MESSAGES, "prefix");
        if (rawPrefix == null || rawPrefix.isEmpty()) {
            return message;
        }
        return parse(rawPrefix).append(message);
    }

    /** A parsed message from messages.yml, including the configured chat prefix. */
    public static Component msg(String path, TagResolver... resolvers) {
        String raw = raw(MESSAGES, path);
        Component body = raw == null
                ? parse("<red>[missing message] " + path, resolvers)
                : parse(raw, resolvers);
        return withPrefix(body);
    }

    /** A parsed text from dialog.yml. Falls back to a visible placeholder path. */
    public static Component dlg(String path, TagResolver... resolvers) {
        String raw = raw(DIALOG, path);
        return raw == null ? parse("<red>[missing dialog] " + path, resolvers) : parse(raw, resolvers);
    }

    /** A plain/legacy string from form.yml, used inside Bedrock Form screens. */
    public static String formLegacy(String path, TagResolver... resolvers) {
        String raw = raw(FORM, path);
        if (raw == null) {
            return "[missing form] " + path;
        }
        return LEGACY.serialize(parse(raw, resolvers));
    }

    public static void send(CommandSender sender, String path, TagResolver... resolvers) {
        Component c = msg(path, resolvers);
        if (c != Component.empty()) {
            sender.sendMessage(c);
        }
    }

    /** Sends an ad-hoc MiniMessage string (with the chat prefix). */
    public static void sendRaw(CommandSender sender, String text, TagResolver... resolvers) {
        sender.sendMessage(withPrefix(parse(text, resolvers)));
    }
}
