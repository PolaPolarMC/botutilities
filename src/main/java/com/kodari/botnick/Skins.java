package com.kodari.botnick;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.regex.Pattern;

public final class Skins {

    private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9_]{4,16}");

    public static final class Skin {
        public final String owner;
        public final String value;
        public final String signature;
        private String displayNameCached;

        Skin(String owner, String value, String signature) {
            this.owner = owner;
            this.value = value;
            this.signature = signature;
        }

        public String displayName() {
            if (displayNameCached == null) {
                displayNameCached = owner;
                try {
                    String json = new String(java.util.Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
                    JsonObject o = JsonParser.parseString(json).getAsJsonObject();
                    if (o.has("profileName") && o.get("profileName").isJsonPrimitive()) {
                        String pName = o.get("profileName").getAsString();
                        if (!pName.isEmpty()) displayNameCached = pName;
                    }
                } catch (Exception ignored) {
                }
            }
            return displayNameCached;
        }
    }

    private static final class RateLimited extends IOException {
        RateLimited() {
            super("rate limited");
        }
    }

    private final BotNick plugin;
    private final File cacheFile;
    private final List<Skin> pool = new CopyOnWriteArrayList<>();
    private final AtomicInteger loadEpoch = new AtomicInteger(0);

    Skins(BotNick plugin) {
        this.plugin = plugin;
        this.cacheFile = new File(plugin.getDataFolder(), "skin-cache-players.yml");
    }

    public int size() {
        return pool.size();
    }

    Skin randomUnused(Set<String> blockedLower) {
        List<Skin> copy = new ArrayList<>(pool);
        Collections.shuffle(copy);
        for (Skin s : copy) {
            String n = s.displayName();
            if (n != null && VALID_NAME.matcher(n).matches()
                    && !blockedLower.contains(n.toLowerCase(Locale.ROOT))) {
                return s;
            }
        }
        return null;
    }

    Skin random() {
        List<Skin> copy = new ArrayList<>(pool);
        if (copy.isEmpty()) return null;
        return copy.get(ThreadLocalRandom.current().nextInt(copy.size()));
    }

    public synchronized boolean add(String owner, String value, String signature) {
        if (owner == null || owner.isEmpty() || value == null || signature == null) return false;
        String cleanOwner = owner.replace('.', '_').toLowerCase(Locale.ROOT);
        for (Skin s : pool) {
            if (s.owner.equalsIgnoreCase(cleanOwner)) return false;
        }
        pool.add(new Skin(cleanOwner, value, signature));
        return true;
    }

    public synchronized boolean remove(String owner) {
        if (owner == null || owner.isEmpty()) return false;
        String clean = owner.replace('.', '_').toLowerCase(Locale.ROOT);
        return pool.removeIf(s -> s.owner.equalsIgnoreCase(clean));
    }

    public synchronized void clear() {
        pool.clear();
    }

    public List<Skin> listSkins() {
        return new ArrayList<>(pool);
    }

    public synchronized void saveCachePublic() {
        saveCache();
    }

    public void addSkinFromMojangAsync(String playerName) {
        if (playerName == null || playerName.isEmpty()) return;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Skin skin = fetch(playerName);
                if (skin != null && add(skin.owner, skin.value, skin.signature)) {
                    saveCache();
                    plugin.getServer().getScheduler().runTask(plugin, plugin::skinPoolUpdated);
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Could not fetch skin for " + playerName + ": " + e.getMessage());
            }
        });
    }

    public void addSkinFromMojangAsync(UUID uuid) {
        if (uuid == null) return;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                String owner = uuid.toString().replace("-", "");
                Skin skin = fetchByUuid(uuid, owner);
                if (skin != null && add(skin.owner, skin.value, skin.signature)) {
                    saveCache();
                    plugin.getServer().getScheduler().runTask(plugin, plugin::skinPoolUpdated);
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Could not fetch skin for " + uuid + ": " + e.getMessage());
            }
        });
    }

    void load(List<String> sources) {
        final int epoch = loadEpoch.incrementAndGet();

        if (cacheFile.exists()) {
            YamlConfiguration yaml = new YamlConfiguration();
            try {
                yaml.load(cacheFile);
            } catch (IOException | org.bukkit.configuration.InvalidConfigurationException e) {
                plugin.getLogger().warning("Could not load skin cache: " + e.getMessage());
            }
            ConfigurationSection section = yaml.getConfigurationSection("skins");
            if (section != null) {
                for (String key : section.getKeys(false)) {
                    String value = section.getString(key + ".value");
                    String signature = section.getString(key + ".signature");
                    if (value != null && signature != null) {
                        add(key, value, signature);
                    }
                }
            }
        }

        int cap = Math.max(1, plugin.getConfig().getInt("skin.max-pool-size", 200));
        List<String> shuffled = new ArrayList<>(sources);
        Collections.shuffle(shuffled);
        List<String> missing = new ArrayList<>();
        for (String source : shuffled) {
            boolean have = false;
            for (Skin s : pool) {
                if (s.owner.equalsIgnoreCase(source)) {
                    have = true;
                    break;
                }
            }
            if (!have) missing.add(source);
        }

        List<OfflinePlayer> past = new ArrayList<>();
        if (plugin.getConfig().getBoolean("skin.harvest-past-players", false)) {
            for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
                if (op.getName() != null && !op.isOnline()) past.add(op);
            }
            Collections.shuffle(past);
            if (past.size() > 150) past = new ArrayList<>(past.subList(0, 150));
        }
        final List<OfflinePlayer> pastPlayers = past;

        boolean nameMcEnabled = plugin.getConfig().getBoolean("skin.namemc.enabled", false);
        List<String> nameMcSeeds = new ArrayList<>(plugin.getConfig().getStringList("skin.namemc.seed-profiles"));
        if (nameMcSeeds.isEmpty() && !plugin.getConfig().contains("skin.namemc.seed-profiles")) {
            nameMcSeeds.add("d550441b-5fcf-448c-a756-5fa391b89a46");
        }
        int nameMcMaxProfiles = Math.max(1, Math.min(100, plugin.getConfig().getInt("skin.namemc.max-profiles", 20)));
        final List<String> seeds = nameMcSeeds;

        if (pool.size() >= cap || (missing.isEmpty() && pastPlayers.isEmpty() && (!nameMcEnabled || seeds.isEmpty()))) {
            return;
        }

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            if (loadEpoch.get() != epoch) return;

            for (OfflinePlayer op : pastPlayers) {
                if (loadEpoch.get() != epoch || pool.size() >= cap) break;
                String opName = op.getName();
                if (opName == null) continue;
                String owner = opName.toLowerCase(Locale.ROOT);
                if (cached(owner) != null) continue;
                try {
                    Skin skin = fetchByUuid(op.getUniqueId(), owner);
                    if (skin != null && loadEpoch.get() == epoch) add(skin.owner, skin.value, skin.signature);
                    Thread.sleep(400L);
                } catch (RateLimited e) {
                    try {
                        Thread.sleep(60_000L);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Exception ignored) {
                }
            }

            int added = 0;
            for (String name : missing) {
                if (loadEpoch.get() != epoch || pool.size() >= cap) break;
                try {
                    Skin skin = fetch(name);
                    if (skin != null && loadEpoch.get() == epoch) {
                        add(skin.owner, skin.value, skin.signature);
                        added++;
                    }
                    Thread.sleep(400L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (RateLimited e) {
                    plugin.getLogger().warning("Mojang is rate limiting skin downloads; pausing for 60 seconds.");
                    try {
                        Thread.sleep(60_000L);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                } catch (Exception e) {
                    plugin.getLogger().log(Level.FINE, "Could not fetch skin for " + name + ": " + e.getMessage());
                }
            }

            if (loadEpoch.get() == epoch && nameMcEnabled && !seeds.isEmpty() && pool.size() < cap) {
                added += loadNameMcSkins(seeds, nameMcMaxProfiles, cap, epoch);
            }

            if (loadEpoch.get() == epoch) {
                plugin.getLogger().info("Skin pool ready: " + pool.size() + " skins (" + added + " newly downloaded).");
                saveCache();
                plugin.skinPoolUpdated();
            }
        });
    }

    private int loadNameMcSkins(List<String> seeds, int maxProfiles, int cap, int epoch) {
        ArrayDeque<UUID> queue = new ArrayDeque<>();
        Set<UUID> discovered = new HashSet<>();
        for (String seed : seeds) {
            try {
                UUID id = UUID.fromString(seed);
                if (discovered.add(id)) queue.add(id);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Invalid NameMC seed UUID: " + seed);
            }
        }

        int added = 0;
        int queried = 0;
        while (!queue.isEmpty() && queried++ < maxProfiles && pool.size() < cap
                && loadEpoch.get() == epoch && plugin.isEnabled() && !Thread.currentThread().isInterrupted()) {
            UUID seed = queue.remove();
            try {
                JsonElement result = getJsonElement("https://api.namemc.com/profile/" + seed + "/friends");
                if (result == null || !result.isJsonArray()) {
                    plugin.getLogger().warning("NameMC friends lookup failed; keeping the existing skin pool.");
                    break;
                }
                List<JsonElement> friends = new ArrayList<>();
                for (JsonElement friend : result.getAsJsonArray()) friends.add(friend);
                Collections.shuffle(friends);
                for (JsonElement friend : friends) {
                    if (loadEpoch.get() != epoch || pool.size() >= cap || !plugin.isEnabled()) break;
                    if (!friend.isJsonObject()) continue;
                    JsonObject profile = friend.getAsJsonObject();
                    if (!profile.has("uuid") || !profile.has("name")
                            || !profile.get("uuid").isJsonPrimitive() || !profile.get("name").isJsonPrimitive()) continue;
                    UUID id;
                    try {
                        id = UUID.fromString(profile.get("uuid").getAsString());
                    } catch (IllegalArgumentException e) {
                        continue;
                    }
                    String name = profile.get("name").getAsString();
                    if (!VALID_NAME.matcher(name).matches()) continue;
                    if (discovered.size() < 2000 && discovered.add(id)) queue.add(id);
                    if (cached(name) != null) continue;
                    try {
                        Skin skin = fetchByUuid(id, name.toLowerCase(Locale.ROOT));
                        if (skin != null && loadEpoch.get() == epoch) {
                            add(skin.owner, skin.value, skin.signature);
                            added++;
                        }
                        Thread.sleep(400L);
                    } catch (RateLimited e) {
                        plugin.getLogger().warning("Mojang is rate limiting skin downloads; stopping NameMC imports for now.");
                        return added;
                    } catch (IOException e) {
                        plugin.getLogger().log(Level.FINE, "Could not fetch skin for " + name + ": " + e.getMessage());
                    }
                }
                Thread.sleep(400L);
            } catch (RateLimited e) {
                plugin.getLogger().warning("NameMC is rate limiting requests; stopping skin imports for now.");
                break;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "NameMC skin discovery failed: " + e.getMessage());
                break;
            }
        }
        return added;
    }

    Skin cached(String owner) {
        if (owner == null) return null;
        for (Skin s : pool) {
            if (s.owner.equalsIgnoreCase(owner)) return s;
        }
        return null;
    }

    void ensureCachedAsync(String... names) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean dirty = false;
            for (String name : names) {
                if (name == null || name.isEmpty() || cached(name) != null) continue;
                try {
                    Skin s = fetch(name);
                    if (s != null) {
                        add(s.owner, s.value, s.signature);
                        dirty = true;
                    }
                    Thread.sleep(400L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Exception ignored) {
                }
            }
            if (dirty) {
                saveCache();
                plugin.skinPoolUpdated();
            }
        });
    }

    synchronized void saveCache() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Skin s : pool) {
            String safeKey = s.owner.replace('.', '_');
            yaml.set("skins." + safeKey + ".value", s.value);
            yaml.set("skins." + safeKey + ".signature", s.signature);
        }
        try {
            plugin.getDataFolder().mkdirs();
            File tmp = new File(plugin.getDataFolder(), "skin-cache-players.yml.tmp");
            Files.writeString(tmp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
            try {
                Files.move(tmp.toPath(), cacheFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp.toPath(), cacheFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save skin cache: " + e.getMessage());
        }
    }

    private static JsonObject getJson(String url) throws IOException {
        JsonElement result = getJsonElement(url);
        return result != null && result.isJsonObject() ? result.getAsJsonObject() : null;
    }

    private static JsonElement getJsonElement(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "BotNick");
        try {
            int code = c.getResponseCode();
            if (code == 429) throw new RateLimited();
            if (code != 200) return null;
            try (InputStreamReader reader = new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader);
            }
        } finally {
            c.disconnect();
        }
    }

    private static Skin fetchByUuid(UUID id, String owner) throws IOException {
        JsonObject profile = getJson("https://sessionserver.mojang.com/session/minecraft/profile/"
                + id.toString().replace("-", "") + "?unsigned=false");
        if (profile == null || !profile.has("properties")) return null;
        for (JsonElement e : profile.getAsJsonArray("properties")) {
            JsonObject p = e.getAsJsonObject();
            if ("textures".equals(p.get("name").getAsString()) && p.has("signature")) {
                return new Skin(owner, p.get("value").getAsString(), p.get("signature").getAsString());
            }
        }
        return null;
    }

    private static Skin fetch(String name) throws IOException {
        JsonObject lookup = getJson("https://api.mojang.com/users/profiles/minecraft/" + name);
        if (lookup == null || !lookup.has("id")) return null;
        String id = lookup.get("id").getAsString();
        JsonObject profile = getJson("https://sessionserver.mojang.com/session/minecraft/profile/" + id + "?unsigned=false");
        if (profile == null || !profile.has("properties")) return null;
        JsonArray props = profile.getAsJsonArray("properties");
        for (JsonElement e : props) {
            JsonObject p = e.getAsJsonObject();
            if ("textures".equals(p.get("name").getAsString()) && p.has("signature")) {
                String owner = lookup.has("name") ? lookup.get("name").getAsString() : name;
                return new Skin(owner.toLowerCase(Locale.ROOT), p.get("value").getAsString(), p.get("signature").getAsString());
            }
        }
        return null;
    }
}