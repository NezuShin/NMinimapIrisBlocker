package su.nezushin.nminimapirisblocker.util.config;

import com.google.common.collect.Lists;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.md_5.bungee.chat.ComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import su.nezushin.nminimapirisblocker.NMinimapIrisBlocker;
import su.nezushin.nminimapirisblocker.util.config.updater.ConfigUpdater;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.logging.Logger;

public enum Message {

    delete_mods_to_access_the_command, list_players_header, list_players_entry, player_not_found,
    probe_result_header, probe_client_brand, probe_resolved_translations, probe_resolved_translations_entry,
    probe_bypass_channel, probe_active_restrictions, probe_active_restrictions_entry,
    probe_neutralized_restrictions, probe_neutralized_restrictions_entry,
    probe_start, reload_start, reload_complete, reload_failed,
    have_restricted, timeout, success, help, insufficient_permissions;

    private static final String DEFAULT_LANG = "en_US";
    private static final String DEFAULT_LANG_RESOURCE = "defaults/lang/" + DEFAULT_LANG + ".yml";

    private List<String> message = Lists.newArrayList();

    private static boolean isPaper;

    public static boolean isPaper() {
        return isPaper;
    }

    static {
        try {
            Class.forName("com.destroystokyo.paper.utils.PaperPluginLogger");
            isPaper = true;
        } catch (Exception ex) {
            isPaper = false;
        }
    }

    public static void load() {
        var plugin = NMinimapIrisBlocker.getInstance();
        load(
                plugin.getDataFolder(),
                Config.langName,
                Config.autoUpdateConfig,
                plugin::getResource,
                plugin.getLogger()
        );
    }

    public static void load(
            File dataFolder,
            String langName,
            boolean autoUpdate,
            Function<String, InputStream> resourceProvider,
            Logger logger
    ) {
        FileConfiguration fallbackDefaults = loadYamlResource(resourceProvider, DEFAULT_LANG_RESOURCE);

        var file = prepareLangFile(dataFolder, langName, autoUpdate, resourceProvider, logger);
        if (file == null) {
            if (logger != null) {
                logger.severe("Language file for lang " + langName + " is not found. Using " + DEFAULT_LANG + " instead");
            }
            file = prepareLangFile(dataFolder, DEFAULT_LANG, autoUpdate, resourceProvider, logger);
        }

        loadFromFile(file, fallbackDefaults);
    }

    public static File prepareLangFile(
            File dataFolder,
            String lang,
            boolean autoUpdate,
            Function<String, InputStream> resourceProvider,
            Logger logger
    ) {
        var file = new File(dataFolder, "lang/" + lang + ".yml");
        var resourcePath = "defaults/lang/" + lang + ".yml";
        boolean hasBundled = hasResource(resourceProvider, resourcePath);

        if (!file.exists()) {
            if (!hasBundled) {
                return null;
            }
            copyResourceToFile(resourceProvider, resourcePath, file);
            return file;
        }

        if (!autoUpdate) {
            return file;
        }

        String templatePath = hasBundled ? resourcePath : DEFAULT_LANG_RESOURCE;
        if (!hasResource(resourceProvider, templatePath)) {
            return file;
        }

        try {
            FileConfiguration templateConfig = loadYamlResource(resourceProvider, templatePath);
            FileConfiguration currentConfig = YamlConfiguration.loadConfiguration(file);
            List<String> missingKeys = new ArrayList<>();
            for (String key : templateConfig.getKeys(true)) {
                if (!templateConfig.isConfigurationSection(key) && !currentConfig.contains(key)) {
                    missingKeys.add(key);
                }
            }

            ConfigUpdater.update(() -> resourceProvider.apply(templatePath), templatePath, file);

            if (!missingKeys.isEmpty() && logger != null) {
                logger.info("Updated lang/" + lang + ".yml with " + missingKeys.size() + " new key(s)"
                        + (hasBundled ? "" : " (from " + DEFAULT_LANG + " defaults)")
                        + ": " + String.join(", ", missingKeys));
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        return file;
    }

    private static boolean hasResource(Function<String, InputStream> resourceProvider, String resourcePath) {
        try (InputStream in = resourceProvider.apply(resourcePath)) {
            return in != null;
        } catch (IOException ex) {
            return false;
        }
    }

    private static FileConfiguration loadYamlResource(Function<String, InputStream> resourceProvider, String resourcePath) {
        try (InputStream in = resourceProvider.apply(resourcePath)) {
            if (in == null) {
                return new YamlConfiguration();
            }
            try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(reader);
            }
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }

    private static void copyResourceToFile(Function<String, InputStream> resourceProvider, String resourcePath, File dest) {
        if (dest.getParentFile() != null) {
            dest.getParentFile().mkdirs();
        }
        try (InputStream in = resourceProvider.apply(resourcePath)) {
            if (in == null) {
                throw new IllegalArgumentException("The embedded resource '" + resourcePath + "' cannot be found");
            }
            Files.copy(in, dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }

    private static void loadFromFile(File file, FileConfiguration fallbackDefaults) {
        var config = file != null && file.exists()
                ? YamlConfiguration.loadConfiguration(file)
                : new YamlConfiguration();
        for (var msg : Message.values()) {
            msg.load(config, fallbackDefaults);
        }
    }

    public void load(FileConfiguration messages) {
        load(messages, null);
    }

    public void load(FileConfiguration messages, FileConfiguration fallbackDefaults) {
        var path = this.name();
        List<String> loaded = readMessage(messages, path);
        if (loaded == null && fallbackDefaults != null) {
            loaded = readMessage(fallbackDefaults, path);
        }
        message = loaded != null ? loaded : Lists.newArrayList();
    }

    private static List<String> readMessage(FileConfiguration cfg, String path) {
        if (cfg == null || !cfg.contains(path)) {
            return null;
        }
        if (cfg.isList(path)) {
            return new ArrayList<>(cfg.getStringList(path));
        }
        if (cfg.isString(path)) {
            String value = cfg.getString(path);
            return value != null ? Lists.newArrayList(value) : Lists.newArrayList();
        }
        return null;
    }

    public void send(CommandSender p) {
        new Sender(this.message).send(p);
    }

    public Sender replace(String... strings) {
        return new Sender(this.message).replace(strings);
    }

    public String asString() {
        return String.join("\n", message);
    }

    private static void sendComponent(CommandSender sender, Component component) {
        if (isPaper()) {
            sender.sendMessage(component);
            return;
        }

        if (sender instanceof Player player) {
            player.spigot().sendMessage(ComponentSerializer.parse(GsonComponentSerializer.gson().serialize(component)));
        } else {
            sender.sendMessage(LegacyComponentSerializer.legacySection().serialize(component));
        }
    }

    public static class Sender {

        private List<String> message;

        public Sender(List<String> message) {
            this.message = new ArrayList<>(message);
        }

        public Sender replace(String... strings) {
            var flag = false;
            var replace = "";
            for (var str : strings) {
                if (!flag) {
                    replace = str;
                } else {
                    for (var i = 0; i < this.message.size(); i++)
                        this.message.set(i, this.message.get(i).replace(replace, str));
                }
                flag = !flag;
            }
            return this;
        }

        public Sender send(CommandSender p) {
            for (var msg : message)
                sendComponent(p, MiniMessage.miniMessage().deserialize(msg));
            return this;
        }

    }
}
