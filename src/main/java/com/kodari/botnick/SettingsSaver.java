package com.kodari.botnick;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

final class SettingsSaver {
    private final BotNick plugin;
    private final File file;
    private PvPBotApi api;
    private Object settings;
    private String lastSaved = "";
    private int consecutiveFailures;

    SettingsSaver(BotNick plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "pvpbot-settings.yml");
    }

    void start() {
        api = PvPBotApi.connect(plugin, "settings saving");
        if (api == null) return;
        try {
            settings = api.globalSettings();
            if (file.exists()) {
                YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
                api.loadSettings(settings, yaml.getConfigurationSection("settings"));
                plugin.getLogger().info("Loaded saved PvPBot settings from pvpbot-settings.yml.");
            }
            lastSaved = serialize();
            if (!file.exists()) write(lastSaved);
            long ticks = Math.max(20L, plugin.getConfig().getLong("settings-saver.interval-seconds", 5L) * 20L);
            plugin.getServer().getScheduler().runTaskTimer(plugin, this::saveIfChanged, ticks, ticks);
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not hook PvPBot settings saving: " + t);
        }
    }

    void saveIfChanged() {
        if (api == null || settings == null) return;
        try {
            String now = serialize();
            if (!now.equals(lastSaved)) {
                write(now);
                lastSaved = now;
            }
            consecutiveFailures = 0;
        } catch (Throwable t) {
            // Do NOT disable saving forever on a transient error. Only log on first failure
            // and every 12th consecutive failure to avoid spamming the console.
            consecutiveFailures++;
            if (consecutiveFailures == 1 || consecutiveFailures % 12 == 0) {
                plugin.getLogger().warning("PvPBot settings save failed (attempt "
                        + consecutiveFailures + "): " + t);
            }
        }
    }

    private String serialize() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        api.saveSettings(settings, yaml.createSection("settings"));
        return yaml.saveToString();
    }

    private void write(String yaml) throws IOException {
        plugin.getDataFolder().mkdirs();
        File tmp = new File(plugin.getDataFolder(), "pvpbot-settings.yml.tmp");
        Files.write(tmp.toPath(), yaml.getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), file.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
}