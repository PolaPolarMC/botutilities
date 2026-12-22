package com.kodari.botnick;

import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/**
 * Public API for other plugins to control BotNick behaviour:
 * skin pool, bot detection, null ranks, and per-bot nick/skin overrides.
 *
 * <p>Obtain with {@code BotNick.getBotNickApi()} or via Bukkit's ServicesManager:
 * {@code Bukkit.getServicesManager().load(BotNickApi.class)}.</p>
 */
public final class BotNickApi {

    private final BotNick plugin;

    BotNickApi(BotNick plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ skins

    public int skinCount() {
        return plugin.skinPool().size();
    }

    public boolean addSkin(String owner, String value, String signature) {
        boolean added = plugin.skinPool().add(owner, value, signature);
        if (added) {
            plugin.skinPool().saveCachePublic();
            plugin.skinPoolUpdated();
        }
        return added;
    }

    public void addSkinFromMojang(String playerName) {
        plugin.skinPool().addSkinFromMojangAsync(playerName);
    }

    public void addSkinFromMojang(UUID uuid) {
        plugin.skinPool().addSkinFromMojangAsync(uuid);
    }

    public boolean removeSkin(String owner) {
        boolean removed = plugin.skinPool().remove(owner);
        if (removed) {
            plugin.skinPool().saveCachePublic();
            plugin.skinPoolUpdated();
        }
        return removed;
    }

    public void clearSkins() {
        plugin.skinPool().clear();
        plugin.skinPool().saveCachePublic();
        plugin.skinPoolUpdated();
    }

    public List<Skins.Skin> listSkins() {
        return plugin.skinPool().listSkins();
    }

    // ------------------------------------------------------------------ bot queries

    public boolean isBot(Player player) {
        return plugin.isBotEntity(player);
    }

    public String currentNick(Player bot) {
        return plugin.currentNickOf(bot);
    }

    public String originalName(Player bot) {
        return plugin.originalNameOf(bot);
    }

    // ------------------------------------------------------------------ bot overrides

    public void setCustomNickAndSkin(Player target, String nick, ProfileProperty skin) {
        plugin.setCustomNickAndSkin(target, nick, skin);
    }

    public void reapplyNickForInvisBot(Player bot) {
        plugin.applyNickAndSkinForInvis(bot);
    }

    // ------------------------------------------------------------------ null ranks

    /** True if this bot has been assigned the null-general or null-commander rank. */
    public String nullRankOf(Player bot) {
        return plugin.invisBots() == null ? null : plugin.invisBots().nullRankOf(bot);
    }

    /** Force-assign the null-general or null-commander rank to a bot (nick, skin, kit, unarmed). */
    public void assignNullRank(Player bot, String rank) {
        plugin.assignNullRankExternal(bot, rank);
    }

    /** Assign a random rank (general 2/3, commander 1/3). */
    public void assignRandomNullRank(Player bot) {
        boolean commander = java.util.concurrent.ThreadLocalRandom.current().nextInt(3) == 0;
        assignNullRank(bot, commander ? "commander" : "general");
    }

    /** Current nick pool for null generals. */
    public List<String> nullGeneralNames() {
        return plugin.invisBots() == null ? List.of() : plugin.invisBots().nullGeneralNamesCopy();
    }

    /** Current nick pool for null commanders. */
    public List<String> nullCommanderNames() {
        return plugin.invisBots() == null ? List.of() : plugin.invisBots().nullCommanderNamesCopy();
    }

    /** Add a name to the null-general pool. Rejected if it already exists or is 17+ chars. */
    public boolean addNullGeneralName(String name) {
        return plugin.invisBots() != null && plugin.invisBots().addNullRankName("general", name);
    }

    /** Add a name to the null-commander pool. */
    public boolean addNullCommanderName(String name) {
        return plugin.invisBots() != null && plugin.invisBots().addNullRankName("commander", name);
    }

    /** Reset both rank name lists back to the built-in defaults. */
    public void resetNullRankNames() {
        if (plugin.invisBots() != null) plugin.invisBots().resetNullRankNames();
    }

    /**
     * Pull up to {@code max} random usernames from the server's player database
     * (players who have joined before), **skipping currently-online players**,
     * and add them to the given rank's name pool.
     *
     * @param rank "general" or "commander"
     * @return number of new names actually added
     */
    public int harvestOfflinePlayersForNullNames(String rank, int max) {
        return plugin.invisBots() == null ? 0 : plugin.invisBots().harvestOfflinePlayersForNullRank(rank, max);
    }

    // ------------------------------------------------------------------ spawn

    /**
     * Spawn a fresh null-rank bot at {@code location}. Note: PvPBot requires a
     * player command sender to spawn, so this uses the first online admin player
     * as the source. If no admin is online, the call is a no-op and returns false.
     */
    public boolean spawnNullRank(Location location, String rank, String faction) {
        return plugin.invisBots() != null && plugin.invisBots().spawnNullRankExternal(location, rank, faction);
    }
}