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
import java.util.ArrayList;
import java.util.List;

public enum Message {

    delete_mods_to_access_the_command, list_players_header, list_players_entry, player_not_found,
    probe_result_header, probe_client_brand, probe_resolved_translations, probe_resolved_translations_entry,
    probe_bypass_channel, probe_active_restrictions, probe_active_restrictions_entry,
    probe_neutralized_restrictions, probe_neutralized_restrictions_entry,
    probe_start, reload_start, reload_complete, reload_failed,
    have_restricted, timeout, success, help, insufficient_permissions;
    private List<String> message;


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
        var file = getLangFile(Config.langName);

        if (file == null) {
            NMinimapIrisBlocker.getInstance().getLogger().severe("Language file for lang " + Config.langName + " is not found. Using en_US instead");
            file = getLangFile("en_US");
        }

        loadFromFile(file);
    }

    private static File getLangFile(String lang) {
        var file = new File(NMinimapIrisBlocker.getInstance().getDataFolder(), "lang/" + lang + ".yml");
        var resourcePath = "defaults/lang/" + lang + ".yml";
        if (!file.exists()) {
            try {
                Config.copyDefaults(resourcePath, file, false);
            } catch (IllegalArgumentException ex) {
                return null;

            }
        } else {
            try {
                ConfigUpdater.update(NMinimapIrisBlocker.getInstance(), resourcePath, file);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }

        return file;
    }

    private static void loadFromFile(File file) {
        var config = YamlConfiguration.loadConfiguration(file);
        for (var msg : Message.values())
            msg.load(config);
    }

    public void load(FileConfiguration messages) {
        var path = this.name();
        if (messages.isList(path)) {
            message = messages.getStringList(path);
        } else if (messages.isString(path)) {
            message = Lists.newArrayList(messages.getString(path));
        } else {
            message = Lists.newArrayList();
        }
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
