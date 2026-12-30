package su.nezushin.nminimapirisblocker.util.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import su.nezushin.nminimapirisblocker.restrictions.RestrictionRule;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class ConfigAndLangMigrationTest {

    private static final Logger TEST_LOGGER = Logger.getLogger("ConfigAndLangMigrationTest");

    private static final Supplier<InputStream> DEFAULT_CONFIG =
            () -> ConfigAndLangMigrationTest.class.getClassLoader().getResourceAsStream("config.yml");

    private static final Function<String, InputStream> RESOURCE_PROVIDER =
            path -> ConfigAndLangMigrationTest.class.getClassLoader().getResourceAsStream(path);

    private static final String V102_DEFAULT_CONFIG = """
            language: en_US

            blocked-commands:
              - minimap
              - mm

            restricted-translations:
              - 'iris.shaders.reloaded'

            check-delay: 0

            retries:
              enable: true
              max-retries: 4
              delay: 10

            backend: ProtocolLib

            log-resolved-translations: true
            """;

    @Test
    void freshInstallCreatesCurrentVersionConfig(@TempDir Path tempDir) {
        File dataFolder = tempDir.toFile();
        File configFile = new File(dataFolder, "config.yml");

        FileConfiguration cfg = Config.prepareConfigFile(dataFolder, configFile, DEFAULT_CONFIG, TEST_LOGGER);

        assertTrue(configFile.exists());
        assertEquals(Config.CURRENT_CONFIG_VERSION, cfg.getInt("config-version"));
        assertTrue(cfg.getBoolean("auto-update-config"));
        List<RestrictionRule> rules = Config.loadRestrictions(cfg, cfg.getStringList("blocked-commands"));
        List<String> ids = rules.stream().map(RestrictionRule::id).toList();
        assertEquals(List.of("iris", "vulkanmod", "unsupported-clients"), ids);
    }

    @Test
    void migrateFromV102DefaultConfig(@TempDir Path tempDir) throws Exception {
        File dataFolder = tempDir.toFile();
        File configFile = new File(dataFolder, "config.yml");
        Files.writeString(configFile.toPath(), V102_DEFAULT_CONFIG, StandardCharsets.UTF_8);

        FileConfiguration cfg = Config.prepareConfigFile(dataFolder, configFile, DEFAULT_CONFIG, TEST_LOGGER);

        // Backup was created
        File backupFile = new File(dataFolder, "config.yml.v1.bak");
        assertTrue(backupFile.exists());
        assertTrue(Files.readString(backupFile.toPath(), StandardCharsets.UTF_8).contains("backend: ProtocolLib"));

        // Version bumped and legacy keys removed
        assertEquals(Config.CURRENT_CONFIG_VERSION, cfg.getInt("config-version"));
        assertFalse(cfg.contains("backend"));
        assertFalse(cfg.contains("restricted-translations"));
        assertFalse(cfg.contains("bypass-channels"));

        // Iris migrated with Stitch neutralizer and updated Stitch message
        assertEquals(List.of("iris.shaders.reloaded"), cfg.getStringList("restrictions.iris.translations"));
        assertEquals(List.of("stitch:installed"), cfg.getStringList("restrictions.iris.neutralized-by.channels"));
        assertNotNull(cfg.getString("restrictions.iris.message"));
        assertTrue(cfg.getString("restrictions.iris.message").contains("Stitch"));

        // New default rules automatically injected
        assertTrue(cfg.contains("restrictions.vulkanmod"));
        assertTrue(cfg.contains("restrictions.unsupported-clients"));

        // Re-parsing saved YAML succeeds and long lines weren't corrupted
        String raw = Files.readString(configFile.toPath(), StandardCharsets.UTF_8);
        YamlConfiguration reparsed = new YamlConfiguration();
        assertDoesNotThrow(() -> reparsed.loadFromString(raw));
        assertEquals(cfg.getString("restrictions.iris.message"), reparsed.getString("restrictions.iris.message"));

        // Running again on restart is idempotent
        FileConfiguration secondPass = Config.prepareConfigFile(dataFolder, configFile, DEFAULT_CONFIG, TEST_LOGGER);
        assertEquals(Config.CURRENT_CONFIG_VERSION, secondPass.getInt("config-version"));
        assertEquals(List.of("iris", "vulkanmod", "unsupported-clients"),
                Config.loadRestrictions(secondPass, secondPass.getStringList("blocked-commands"))
                        .stream().map(RestrictionRule::id).toList());
    }

    @Test
    void migrateFromV102WithCustomLangMessagePreservesCustomMessage(@TempDir Path tempDir) throws Exception {
        File dataFolder = tempDir.toFile();
        File langDir = new File(dataFolder, "lang");
        assertTrue(langDir.mkdirs());
        File ruLang = new File(langDir, "ru_RU.yml");
        Files.writeString(ruLang.toPath(), """
                delete_mods_to_access_the_command: "<red>Удалите мод Iris и перезайдите на сервер"
                """, StandardCharsets.UTF_8);

        File configFile = new File(dataFolder, "config.yml");
        Files.writeString(configFile.toPath(), V102_DEFAULT_CONFIG.replace("language: en_US", "language: ru_RU"), StandardCharsets.UTF_8);

        FileConfiguration cfg = Config.prepareConfigFile(dataFolder, configFile, DEFAULT_CONFIG, TEST_LOGGER);

        // Should NOT inject English message into restrictions.iris so the custom Russian lang message stays active
        assertFalse(cfg.contains("restrictions.iris.message"));
        assertEquals(List.of("stitch:installed"), cfg.getStringList("restrictions.iris.neutralized-by.channels"));
        assertTrue(cfg.contains("restrictions.vulkanmod"));
        assertTrue(cfg.contains("restrictions.unsupported-clients"));
    }

    @Test
    void migrateFromV102WithCustomTranslationsAndBlockedCommands(@TempDir Path tempDir) throws Exception {
        File dataFolder = tempDir.toFile();
        File configFile = new File(dataFolder, "config.yml");
        Files.writeString(configFile.toPath(), """
                language: en_US
                blocked-commands:
                  - map
                  - m
                restricted-translations:
                  - 'iris.shaders.reloaded'
                  - 'somemod.translation.key'
                check-delay: 5
                retries:
                  enable: true
                  max-retries: 4
                  delay: 10
                backend: ProtocolLib
                log-resolved-translations: false
                """, StandardCharsets.UTF_8);

        FileConfiguration cfg = Config.prepareConfigFile(dataFolder, configFile, DEFAULT_CONFIG, TEST_LOGGER);

        assertEquals(List.of("map", "m"), cfg.getStringList("blocked-commands"));
        assertEquals(5, cfg.getInt("check-delay"));
        assertFalse(cfg.getBoolean("log-resolved-translations"));

        // Iris split out with Stitch neutralizer, other translations preserved under custom
        assertEquals(List.of("iris.shaders.reloaded"), cfg.getStringList("restrictions.iris.translations"));
        assertEquals(List.of("stitch:installed"), cfg.getStringList("restrictions.iris.neutralized-by.channels"));
        assertEquals(List.of("somemod.translation.key"), cfg.getStringList("restrictions.custom.translations"));

        // All rules inherit the custom top-level blocked-commands [map, m]
        List<RestrictionRule> rules = Config.loadRestrictions(cfg, cfg.getStringList("blocked-commands"));
        assertEquals(4, rules.size());
        for (RestrictionRule rule : rules) {
            assertTrue(rule.blocksCommand("map"), "Rule " + rule.id() + " should block 'map'");
            assertTrue(rule.blocksCommand("m"), "Rule " + rule.id() + " should block 'm'");
            assertFalse(rule.blocksCommand("minimap"), "Rule " + rule.id() + " should not override with default 'minimap'");
        }
    }

    @Test
    void migrateFromV102WhereAdminRemovedIrisRespectsRemoval(@TempDir Path tempDir) throws Exception {
        File dataFolder = tempDir.toFile();
        File configFile = new File(dataFolder, "config.yml");
        Files.writeString(configFile.toPath(), """
                language: en_US
                blocked-commands:
                  - minimap
                restricted-translations:
                  - 'only.custom.mod'
                """, StandardCharsets.UTF_8);

        FileConfiguration cfg = Config.prepareConfigFile(dataFolder, configFile, DEFAULT_CONFIG, TEST_LOGGER);

        assertFalse(cfg.contains("restrictions.iris"));
        assertEquals(List.of("only.custom.mod"), cfg.getStringList("restrictions.legacy.translations"));
        assertTrue(cfg.contains("restrictions.vulkanmod"));
        assertTrue(cfg.contains("restrictions.unsupported-clients"));
    }

    @Test
    void deletedRuleIsNotResurrectedAfterVersion2(@TempDir Path tempDir) throws Exception {
        File dataFolder = tempDir.toFile();
        File configFile = new File(dataFolder, "config.yml");
        Files.writeString(configFile.toPath(), V102_DEFAULT_CONFIG, StandardCharsets.UTF_8);

        // First startup migrates v1 -> v2
        FileConfiguration migrated = Config.prepareConfigFile(dataFolder, configFile, DEFAULT_CONFIG, TEST_LOGGER);
        assertTrue(migrated.contains("restrictions.vulkanmod"));

        // Admin deletes vulkanmod rule
        migrated.set("restrictions.vulkanmod", null);
        migrated.save(configFile);

        // Second startup at config-version 2 must NOT resurrect vulkanmod
        FileConfiguration afterRestart = Config.prepareConfigFile(dataFolder, configFile, DEFAULT_CONFIG, TEST_LOGGER);
        assertFalse(afterRestart.contains("restrictions.vulkanmod"));
        assertTrue(afterRestart.contains("restrictions.iris"));
        assertTrue(afterRestart.contains("restrictions.unsupported-clients"));
    }

    @Test
    void disabledRuleIsSkippedByLoadRestrictions(@TempDir Path tempDir) throws Exception {
        File dataFolder = tempDir.toFile();
        File configFile = new File(dataFolder, "config.yml");

        FileConfiguration cfg = Config.prepareConfigFile(dataFolder, configFile, DEFAULT_CONFIG, TEST_LOGGER);
        cfg.set("restrictions.vulkanmod.enabled", false);
        cfg.save(configFile);

        FileConfiguration reloaded = Config.prepareConfigFile(dataFolder, configFile, DEFAULT_CONFIG, TEST_LOGGER);
        List<String> loadedIds = Config.loadRestrictions(reloaded, reloaded.getStringList("blocked-commands"))
                .stream().map(RestrictionRule::id).toList();

        assertEquals(List.of("iris", "unsupported-clients"), loadedIds);
    }

    @Test
    void autoUpdateDisabledDoesNotModifyDiskAndStillLoadsLegacy(@TempDir Path tempDir) throws Exception {
        File dataFolder = tempDir.toFile();
        File configFile = new File(dataFolder, "config.yml");
        String legacyNoUpdate = """
                auto-update-config: false
                language: en_US
                blocked-commands:
                  - minimap
                restricted-translations:
                  - 'iris.shaders.reloaded'
                """;
        Files.writeString(configFile.toPath(), legacyNoUpdate, StandardCharsets.UTF_8);

        FileConfiguration cfg = Config.prepareConfigFile(dataFolder, configFile, DEFAULT_CONFIG, TEST_LOGGER);

        assertEquals(legacyNoUpdate, Files.readString(configFile.toPath(), StandardCharsets.UTF_8));
        assertFalse(new File(dataFolder, "config.yml.v1.bak").exists());

        List<RestrictionRule> rules = Config.loadRestrictions(cfg, cfg.getStringList("blocked-commands"));
        assertEquals(1, rules.size());
        assertEquals(List.of("iris.shaders.reloaded"), rules.get(0).detect().translations());
    }

    @Test
    void customLanguageFileUpdatesSafelyWithUtf8Preserved(@TempDir Path tempDir) throws Exception {
        File dataFolder = tempDir.toFile();
        File langDir = new File(dataFolder, "lang");
        assertTrue(langDir.mkdirs());
        File ruLang = new File(langDir, "ru_RU.yml");
        Files.writeString(ruLang.toPath(), """
                reload_start: "<#008f9a>Перезагрузка..."
                delete_mods_to_access_the_command: "<red>Удалите мод Iris и перезайдите на сервер"
                list_players_header: "<#008f9a>Игроки с ограничениями:"
                """, StandardCharsets.UTF_8);

        assertDoesNotThrow(() -> Message.load(dataFolder, "ru_RU", true, RESOURCE_PROVIDER, TEST_LOGGER));

        // Existing Russian translations preserved verbatim in UTF-8 (no unicode escape sequences)
        String raw = Files.readString(ruLang.toPath(), StandardCharsets.UTF_8);
        assertTrue(raw.contains("Перезагрузка..."));
        assertTrue(raw.contains("Удалите мод Iris и перезайдите на сервер"));
        assertFalse(raw.contains("\\u04"));

        // New keys appended from en_US defaults and loaded
        assertTrue(raw.contains("probe_client_brand:"));
        assertTrue(raw.contains("probe_active_restrictions:"));
        assertEquals("<red>Удалите мод Iris и перезайдите на сервер", Message.delete_mods_to_access_the_command.asString());
        assertTrue(Message.probe_client_brand.asString().contains("{brand}"));
    }

    @Test
    void languageInMemoryFallbackWorksWhenAutoUpdateDisabled(@TempDir Path tempDir) throws Exception {
        File dataFolder = tempDir.toFile();
        File langDir = new File(dataFolder, "lang");
        assertTrue(langDir.mkdirs());
        File ruLang = new File(langDir, "ru_RU.yml");
        String original = """
                reload_start: "<#008f9a>Перезагрузка..."
                """;
        Files.writeString(ruLang.toPath(), original, StandardCharsets.UTF_8);

        Message.load(dataFolder, "ru_RU", false, RESOURCE_PROVIDER, TEST_LOGGER);

        // Disk file untouched
        assertEquals(original, Files.readString(ruLang.toPath(), StandardCharsets.UTF_8));

        // Custom value loaded + missing keys fall back to embedded en_US in memory
        assertEquals("<#008f9a>Перезагрузка...", Message.reload_start.asString());
        assertFalse(Message.probe_active_restrictions.asString().isEmpty());
        assertTrue(Message.probe_neutralized_restrictions_entry.asString().contains("{neutralizer}"));
    }
}
