package su.nezushin.nminimapirisblocker.util.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import su.nezushin.nminimapirisblocker.NMinimapIrisBlocker;
import su.nezushin.nminimapirisblocker.restrictions.MatchCriteria;
import su.nezushin.nminimapirisblocker.restrictions.RestrictionRule;
import su.nezushin.nminimapirisblocker.util.config.updater.ConfigUpdater;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

public class Config {

    public static FileConfiguration config;

    public static List<String> blockedCommands = new ArrayList<>();

    public static List<String> restrictedTranslations = new ArrayList<>();

    public static List<String> bypassChannels = new ArrayList<>();

    public static List<RestrictionRule> restrictions = new ArrayList<>();

    public static String langName;

    public static int checkDelay, timeoutRetryDelay, maxRetries;

    public static boolean logResolvedTranslations, timeoutRetryEnable;

    public static void init() {
        var plugin = NMinimapIrisBlocker.getInstance();
        var configFile = new File(plugin.getDataFolder() + File.separator + "config.yml");
        if (!configFile.exists()) {
            plugin.getConfig().options().copyDefaults(true);
            plugin.saveDefaultConfig();

            config = YamlConfiguration.loadConfiguration(configFile);
        } else {
            config = YamlConfiguration.loadConfiguration(configFile);
            boolean allowUpdates = config.getBoolean("config.allow-config-updates", true);

            boolean migrated = false;
            if (allowUpdates && !config.contains("restrictions")
                    && (config.contains("restricted-translations") || config.contains("bypass-channels"))) {
                migrateLegacyConfig(config);
                try {
                    config.save(configFile);
                    migrated = true;
                } catch (IOException ex) {
                    throw new RuntimeException(ex);
                }
            }

            if (allowUpdates) {
                try {
                    if (config.contains("restrictions")) {
                        ConfigUpdater.update(plugin, "config.yml", configFile, "restrictions");
                    } else {
                        ConfigUpdater.update(plugin, "config.yml", configFile);
                    }

                    config = YamlConfiguration.loadConfiguration(configFile);
                } catch (IOException ex) {
                    throw new RuntimeException(ex);
                }
            }

            if (migrated) {
                plugin.getLogger().info("Migrated legacy restricted-translations/bypass-channels config to 'restrictions' section.");
            }
        }

        langName = config.getString("language", "en_US");

        blockedCommands = config.getStringList("blocked-commands").stream()
                .map(cmd -> cmd.toLowerCase(Locale.ROOT))
                .toList();

        restrictions = loadRestrictions(config, blockedCommands);

        // Keep legacy fields populated for backwards compatibility with any external code
        LinkedHashSet<String> allTranslations = new LinkedHashSet<>();
        LinkedHashSet<String> allBypassChannels = new LinkedHashSet<>();
        for (RestrictionRule rule : restrictions) {
            allTranslations.addAll(rule.detect().translations());
            allBypassChannels.addAll(rule.neutralizedBy().channels());
        }
        restrictedTranslations = new ArrayList<>(allTranslations);
        bypassChannels = new ArrayList<>(allBypassChannels);

        checkDelay = config.getInt("check-delay", 0);

        logResolvedTranslations = config.getBoolean("log-resolved-translations", true);

        timeoutRetryEnable = config.getBoolean("retries.enable", true);
        timeoutRetryDelay = config.getInt("retries.delay", 20);
        maxRetries = config.getInt("retries.max-retries");

        Message.load();
    }

    public static void migrateLegacyConfig(FileConfiguration cfg) {
        List<String> oldTranslations = cfg.getStringList("restricted-translations");
        boolean hasBypassKey = cfg.contains("bypass-channels");
        List<String> oldBypassChannels = hasBypassKey ? cfg.getStringList("bypass-channels") : List.of();

        boolean isDefaultIrisOnly = oldTranslations.size() == 1
                && "iris.shaders.reloaded".equals(oldTranslations.get(0));
        String ruleId = isDefaultIrisOnly ? "iris" : "legacy";

        if (!hasBypassKey && isDefaultIrisOnly) {
            oldBypassChannels = List.of("stitch:installed");
        }

        String base = "restrictions." + ruleId;
        cfg.set(base + ".translations", oldTranslations);
        cfg.set(base + ".neutralized-by.channels", oldBypassChannels);
        cfg.set(base + ".neutralized-by.translations", List.of());
        cfg.set(base + ".neutralized-by.brands", List.of());

        cfg.set("restricted-translations", null);
        cfg.set("bypass-channels", null);
    }

    public static List<RestrictionRule> loadRestrictions(FileConfiguration cfg, List<String> defaultBlockedCommands) {
        List<RestrictionRule> rules = new ArrayList<>();
        ConfigurationSection restrictionsSection = cfg.getConfigurationSection("restrictions");
        if (restrictionsSection != null) {
            for (String id : restrictionsSection.getKeys(false)) {
                ConfigurationSection ruleSection = restrictionsSection.getConfigurationSection(id);
                if (ruleSection == null) {
                    continue;
                }
                MatchCriteria detect = MatchCriteria.fromSection(ruleSection);
                MatchCriteria neutralizedBy = MatchCriteria.fromSection(ruleSection.getConfigurationSection("neutralized-by"));

                List<String> ruleBlockedCommands = ruleSection.contains("blocked-commands")
                        ? ruleSection.getStringList("blocked-commands")
                        : defaultBlockedCommands;

                List<String> ruleMessage = readMessageList(ruleSection, "message");

                if (!detect.isEmpty()) {
                    rules.add(new RestrictionRule(id, detect, neutralizedBy, ruleBlockedCommands, ruleMessage));
                }
            }
        } else if (cfg.contains("restricted-translations") || cfg.contains("bypass-channels")) {
            List<String> legacyTranslations = cfg.getStringList("restricted-translations");
            List<String> legacyBypassChannels = cfg.getStringList("bypass-channels");
            if (!legacyTranslations.isEmpty()) {
                rules.add(new RestrictionRule(
                        "legacy",
                        new MatchCriteria(legacyTranslations, List.of(), List.of()),
                        new MatchCriteria(List.of(), legacyBypassChannels, List.of()),
                        defaultBlockedCommands,
                        List.of()
                ));
            }
            var plugin = NMinimapIrisBlocker.getInstance();
            if (plugin != null) {
                plugin.getLogger().warning(
                        "Using legacy 'restricted-translations'/'bypass-channels' config keys. Consider migrating to the 'restrictions' section.");
            }
        }
        return rules;
    }

    private static List<String> readMessageList(ConfigurationSection section, String path) {
        if (section.isList(path)) {
            return section.getStringList(path);
        }
        if (section.isString(path)) {
            String value = section.getString(path);
            if (value != null && !value.isEmpty()) {
                return List.of(value);
            }
        }
        return List.of();
    }

    public static boolean isRelevantChannel(String channel) {
        if (channel == null) {
            return false;
        }
        for (RestrictionRule rule : restrictions) {
            if (rule.detect().channels().contains(channel) || rule.neutralizedBy().channels().contains(channel)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasBrandRules() {
        for (RestrictionRule rule : restrictions) {
            if (rule.detect().hasBrands() || rule.neutralizedBy().hasBrands()) {
                return true;
            }
        }
        return false;
    }

    public static String getResourceAsString(String resourcePath) {
        try (InputStream in = NMinimapIrisBlocker.getInstance().getResource(resourcePath.replace('\\', '/'));) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }

    public static void copyDefaults(String resourcePath, File dest, boolean force) {
        if (dest.exists()) {
            if (!force)
                return;
            dest.delete();
        }
        dest.getParentFile().mkdirs();
        try (InputStream in = NMinimapIrisBlocker.getInstance().getResource(resourcePath.replace('\\', '/')); OutputStream out = new FileOutputStream(dest);) {
            if (in == null) {
                throw new IllegalArgumentException("The embedded resource '" + resourcePath + "' cannot be found in " + resourcePath);
            }
            byte[] buf = new byte[1024];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }

}
