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
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.logging.Logger;

public class Config {

    public static final int CURRENT_CONFIG_VERSION = 2;

    public static final String LEGACY_DEFAULT_DENY_MESSAGE =
            "<red>Your shaders are incompatible with minimap. Please delete Iris mod and rejoin server";

    public static FileConfiguration config;

    public static List<String> blockedCommands = new ArrayList<>();

    public static List<String> restrictedTranslations = new ArrayList<>();

    public static List<String> bypassChannels = new ArrayList<>();

    public static List<RestrictionRule> restrictions = new ArrayList<>();

    public static String langName;

    public static int checkDelay, timeoutRetryDelay, maxRetries;

    public static boolean autoUpdateConfig = true;

    public static boolean logResolvedTranslations, timeoutRetryEnable;

    public static void init() {
        var plugin = NMinimapIrisBlocker.getInstance();
        var dataFolder = plugin.getDataFolder();
        var configFile = new File(dataFolder, "config.yml");

        config = prepareConfigFile(
                dataFolder,
                configFile,
                () -> plugin.getResource("config.yml"),
                plugin.getLogger()
        );

        autoUpdateConfig = isAutoUpdateEnabled(config);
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

    public static boolean isAutoUpdateEnabled(FileConfiguration cfg) {
        if (cfg.contains("auto-update-config")) {
            return cfg.getBoolean("auto-update-config", true);
        }
        return cfg.getBoolean("config.allow-config-updates", true);
    }

    public static FileConfiguration prepareConfigFile(
            File dataFolder,
            File configFile,
            Supplier<InputStream> defaultConfigSupplier,
            Logger logger
    ) {
        if (!configFile.exists()) {
            copyStreamToFile(defaultConfigSupplier, "config.yml", configFile);
            return YamlConfiguration.loadConfiguration(configFile);
        }

        FileConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
        boolean allowUpdates = isAutoUpdateEnabled(cfg);
        if (!allowUpdates) {
            return cfg;
        }

        try {
            int version = cfg.getInt("config-version", 1);
            if (version < CURRENT_CONFIG_VERSION) {
                File backupFile = backupConfigFile(configFile, version);
                FileConfiguration defaults = loadYamlFromSupplier(defaultConfigSupplier, "config.yml");

                if (version < 2) {
                    migrateV1ToV2(cfg, defaults, dataFolder, logger);
                }

                cfg.set("config-version", CURRENT_CONFIG_VERSION);
                cfg.save(configFile);

                if (logger != null) {
                    logger.info("Migrated config.yml from version " + version + " to " + CURRENT_CONFIG_VERSION
                            + " (backup saved to " + backupFile.getName() + ").");
                }
            }

            List<String> ignoredSections = cfg.contains("restrictions")
                    ? List.of("restrictions")
                    : List.of();
            ConfigUpdater.update(defaultConfigSupplier, "config.yml", configFile, ignoredSections);

            return YamlConfiguration.loadConfiguration(configFile);
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }

    private static File backupConfigFile(File configFile, int version) throws IOException {
        File backup = new File(configFile.getParentFile(), "config.yml.v" + version + ".bak");
        Files.copy(configFile.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return backup;
    }

    private static FileConfiguration loadYamlFromSupplier(Supplier<InputStream> supplier, String resourceName) throws IOException {
        try (InputStream in = supplier.get()) {
            if (in == null) {
                throw new IllegalArgumentException("The embedded resource '" + resourceName + "' cannot be found");
            }
            try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(reader);
            }
        }
    }

    private static void copyStreamToFile(Supplier<InputStream> supplier, String resourceName, File dest) {
        if (dest.getParentFile() != null) {
            dest.getParentFile().mkdirs();
        }
        try (InputStream in = supplier.get()) {
            if (in == null) {
                throw new IllegalArgumentException("The embedded resource '" + resourceName + "' cannot be found");
            }
            Files.copy(in, dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }

    public static void migrateV1ToV2(
            FileConfiguration cfg,
            FileConfiguration defaults,
            File dataFolder,
            Logger logger
    ) {
        boolean hasCustomLegacyMessage = hasCustomizedLegacyMessage(cfg, dataFolder);
        boolean hasCustomBlockedCommands = hasCustomizedBlockedCommands(cfg, defaults);
        boolean hadLegacyWithoutIris = false;

        if (!cfg.contains("restrictions")
                && (cfg.contains("restricted-translations") || cfg.contains("bypass-channels"))) {
            List<String> oldTranslations = cfg.getStringList("restricted-translations");
            boolean hasBypassKey = cfg.contains("bypass-channels");
            List<String> oldBypassChannels = hasBypassKey ? cfg.getStringList("bypass-channels") : List.of();

            boolean hasIris = false;
            List<String> otherTranslations = new ArrayList<>();
            for (String key : oldTranslations) {
                if ("iris.shaders.reloaded".equals(key)) {
                    hasIris = true;
                } else {
                    otherTranslations.add(key);
                }
            }

            if (hasIris) {
                String base = "restrictions.iris";
                cfg.set(base + ".enabled", true);
                cfg.set(base + ".translations", List.of("iris.shaders.reloaded"));
                List<String> irisBypass = hasBypassKey
                        ? oldBypassChannels
                        : defaults.getStringList("restrictions.iris.neutralized-by.channels");
                cfg.set(base + ".neutralized-by.channels", irisBypass);
                cfg.set(base + ".neutralized-by.translations", List.of());
                cfg.set(base + ".neutralized-by.brands", List.of());
                if (!hasCustomBlockedCommands && defaults.contains("restrictions.iris.blocked-commands")) {
                    cfg.set(base + ".blocked-commands", defaults.getStringList("restrictions.iris.blocked-commands"));
                }
                if (!hasCustomLegacyMessage && defaults.contains("restrictions.iris.message")) {
                    cfg.set(base + ".message", defaults.get("restrictions.iris.message"));
                }
            }

            if (!otherTranslations.isEmpty()) {
                String customId = hasIris ? "custom" : "legacy";
                String base = "restrictions." + customId;
                cfg.set(base + ".enabled", true);
                cfg.set(base + ".translations", otherTranslations);
                cfg.set(base + ".neutralized-by.channels", hasBypassKey ? oldBypassChannels : List.of());
                cfg.set(base + ".neutralized-by.translations", List.of());
                cfg.set(base + ".neutralized-by.brands", List.of());
            }

            if (!hasIris && !oldTranslations.isEmpty()) {
                hadLegacyWithoutIris = true;
            }

            cfg.set("restricted-translations", null);
            cfg.set("bypass-channels", null);

            if (logger != null) {
                logger.info("Migrated legacy restricted-translations/bypass-channels config to 'restrictions' section.");
            }
        }

        // Remove obsolete backend setting (ProtocolLib support removed)
        cfg.set("backend", null);

        // Inject new default rules introduced in v2 (e.g. vulkanmod, unsupported-clients)
        ConfigurationSection defaultRestrictions = defaults.getConfigurationSection("restrictions");
        if (defaultRestrictions != null) {
            for (String ruleId : defaultRestrictions.getKeys(false)) {
                if ("iris".equals(ruleId) && hadLegacyWithoutIris) {
                    continue;
                }
                String rulePath = "restrictions." + ruleId;
                if (!cfg.contains(rulePath)) {
                    ConfigurationSection srcRule = defaultRestrictions.getConfigurationSection(ruleId);
                    if (srcRule != null) {
                        copySection(srcRule, cfg, rulePath);
                        if (hasCustomBlockedCommands) {
                            cfg.set(rulePath + ".blocked-commands", null);
                        }
                        if (logger != null) {
                            logger.info("Added new default restriction rule '" + ruleId + "' during config migration.");
                        }
                    }
                }
            }
        }
    }

    private static boolean hasCustomizedLegacyMessage(FileConfiguration cfg, File dataFolder) {
        if (dataFolder == null) {
            return false;
        }
        String lang = cfg.getString("language", "en_US");
        File langFile = new File(dataFolder, "lang/" + lang + ".yml");
        if (!langFile.exists()) {
            return false;
        }
        FileConfiguration langCfg = YamlConfiguration.loadConfiguration(langFile);
        String key = "delete_mods_to_access_the_command";
        if (langCfg.isList(key)) {
            return !langCfg.getStringList(key).isEmpty();
        }
        if (langCfg.isString(key)) {
            String value = langCfg.getString(key);
            return value != null && !value.isEmpty() && !LEGACY_DEFAULT_DENY_MESSAGE.equals(value);
        }
        return false;
    }

    private static boolean hasCustomizedBlockedCommands(FileConfiguration cfg, FileConfiguration defaults) {
        if (!cfg.contains("blocked-commands")) {
            return false;
        }
        List<String> current = cfg.getStringList("blocked-commands").stream()
                .map(s -> s.toLowerCase(Locale.ROOT))
                .toList();
        List<String> defaultList = defaults.getStringList("blocked-commands").stream()
                .map(s -> s.toLowerCase(Locale.ROOT))
                .toList();
        return !current.equals(defaultList);
    }

    private static void copySection(ConfigurationSection source, FileConfiguration target, String targetPath) {
        for (String key : source.getKeys(false)) {
            String childTargetPath = targetPath + "." + key;
            if (source.isConfigurationSection(key)) {
                ConfigurationSection child = source.getConfigurationSection(key);
                if (child != null) {
                    if (child.getKeys(false).isEmpty()) {
                        target.createSection(childTargetPath);
                    } else {
                        copySection(child, target, childTargetPath);
                    }
                }
            } else {
                target.set(childTargetPath, source.get(key));
            }
        }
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
        cfg.set(base + ".enabled", true);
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
                boolean enabled = ruleSection.getBoolean("enabled", true);
                if (!enabled) {
                    continue;
                }
                MatchCriteria detect = MatchCriteria.fromSection(ruleSection);
                MatchCriteria neutralizedBy = MatchCriteria.fromSection(ruleSection.getConfigurationSection("neutralized-by"));

                List<String> ruleBlockedCommands = ruleSection.contains("blocked-commands")
                        ? ruleSection.getStringList("blocked-commands")
                        : defaultBlockedCommands;

                List<String> ruleMessage = readMessageList(ruleSection, "message");

                if (!detect.isEmpty()) {
                    rules.add(new RestrictionRule(id, true, detect, neutralizedBy, ruleBlockedCommands, ruleMessage));
                }
            }
        } else if (cfg.contains("restricted-translations") || cfg.contains("bypass-channels")) {
            List<String> legacyTranslations = cfg.getStringList("restricted-translations");
            List<String> legacyBypassChannels = cfg.getStringList("bypass-channels");
            if (!legacyTranslations.isEmpty()) {
                rules.add(new RestrictionRule(
                        "legacy",
                        true,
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
