package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class VoiceLinkBridge implements PluginMessageListener {
    static final String CHANNEL_VOICE = "pvpbot:voice";
    static final String CHANNEL_WORDS = "pvpbot:voice_words";
    private static final int MAX_WORDS = 256;
    private static final int MAX_WORD_BYTES = 64;
    private static final long COMMAND_COOLDOWN_MS = 1200L;

    private final BotNick plugin;
    private final PvPBotApi api;
    private volatile boolean enabled = true;
    private volatile boolean forwardToConsole = true;
    private volatile boolean muteOnCloak = true;
    private final Set<UUID> mutedSquadPlayers = ConcurrentHashMap.newKeySet();

    boolean isMutedOnCloak() { return muteOnCloak; }
    void setMuteOnCloak(boolean mute) { this.muteOnCloak = mute; }
    void setSquadMuted(UUID playerId, boolean muted) {
        if (playerId == null) return;
        if (muted) mutedSquadPlayers.add(playerId); else mutedSquadPlayers.remove(playerId);
    }
    boolean isSquadMuted(UUID playerId) { return playerId != null && mutedSquadPlayers.contains(playerId); }
    private volatile boolean feedbackToPlayer = true;

    private final Set<String> customWords = ConcurrentHashMap.newKeySet();
    private final Map<UUID, String> lastTranscript = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastTranscriptAt = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastDispatchAt = new ConcurrentHashMap<>();

    VoiceLinkBridge(BotNick plugin, PvPBotApi api) {
        this.plugin = plugin;
        this.api = api;
        customWords.addAll(Arrays.asList(
                "@everyone", "@bots", "@team", "@squad", "@army", "@void", "@soul", "@invis",
                // Formations & facing
                "formation", "form", "default", "column", "line", "wedge", "box", "flank",
                "diamond", "phalanx", "arrow", "circle", "echelon", "chevron", "boat", "ghast", "reset",
                "point", "face", "north", "south", "east", "west", "owner", "leader", "forward",
                // Team hide, ambush & surround
                "hide", "ambush", "reveal", "unhide", "horn", "cancel", "surround", "encircle",
                // Rally / march
                "rally", "march", "regroup", "return", "base", "home", "hold", "halt",
                // Builds & cannons
                "build", "stopbuild", "cannon", "cannons", "arrowcannon", "pearlcannon",
                "fire", "shoot", "volley", "arm", "disarm", "lineup",
                // Flight
                "fly", "takeoff", "land",
                // Glow, legions, spawns & body swap
                "glow", "lights", "legion", "hunt", "spawn", "natural", "swap", "bodyswap",
                "void", "null", "agyl", "soul", "reload"
        ));
    }

    void start() {
        var messenger = plugin.getServer().getMessenger();
        if (!messenger.isIncomingChannelRegistered(plugin, CHANNEL_VOICE)) {
            messenger.registerIncomingPluginChannel(plugin, CHANNEL_VOICE, this);
        }
        if (!messenger.isOutgoingChannelRegistered(plugin, CHANNEL_WORDS)) {
            messenger.registerOutgoingPluginChannel(plugin, CHANNEL_WORDS);
        }
        syncWordsToAll();
    }

    void shutdown() {
        var messenger = plugin.getServer().getMessenger();
        try { messenger.unregisterIncomingPluginChannel(plugin, CHANNEL_VOICE, this); } catch (Throwable ignored) {}
        try { messenger.unregisterOutgoingPluginChannel(plugin, CHANNEL_WORDS); } catch (Throwable ignored) {}
    }

    void onPlayerJoin(Player player) {
        if (player == null || !enabled) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) sendWords(player);
        }, 20L);
    }

    void syncWordsToAll() {
        if (!enabled) return;
        for (Player player : Bukkit.getOnlinePlayers()) sendWords(player);
    }

    void sendWords(Player player) {
        if (player == null || !player.isOnline() || !enabled) return;
        List<String> list = new ArrayList<>(customWords);
        if (list.size() > MAX_WORDS) list = list.subList(0, MAX_WORDS);
        try (ByteArrayOutputStream raw = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(raw)) {
            out.writeByte(1);
            writeVarInt(out, list.size());
            for (String w : list) writeUtfString(out, w, MAX_WORD_BYTES);
            player.sendPluginMessage(plugin, CHANNEL_WORDS, raw.toByteArray());
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to send VoiceLink words to " + player.getName() + ": " + ex.getMessage());
        }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!CHANNEL_VOICE.equals(channel) || !enabled || player == null || message == null) return;
        if (!player.hasPermission("botnick.admin")) return;

        String transcript = decodeVoicePayload(message);
        if (transcript == null || transcript.isBlank()) return;

        long now = System.currentTimeMillis();
        UUID id = player.getUniqueId();
        lastTranscript.put(id, transcript);
        lastTranscriptAt.put(id, now);

        Long prev = lastDispatchAt.get(id);
        if (prev != null && now - prev < COMMAND_COOLDOWN_MS) return;

        String cleaned = transcript.trim();
        String lower = cleaned.toLowerCase(Locale.ROOT);
        if (forwardToConsole) {
            plugin.getLogger().info("[VoiceLink] " + player.getName() + ": " + cleaned);
        }

        String command = resolveCommand(lower);
        if (command != null) {
            lastDispatchAt.put(id, now);
            dispatch(player, command);
        }
    }

    private String resolveCommand(String lower) {
        // === NEW: RALLY / MARCH ===
        // Put these first so rally commands take precedence over other patterns.
        if (any(lower, "stop march", "stop rally", "hold position", "halt march",
                "cancel march", "cancel rally", "abort march")) {
            return "rallypoint stop";
        }
        if (any(lower, "return to base", "return to home", "return home", "go home",
                "back to base", "back home")) {
            return "rallypoint goto base";
        }
        if (any(lower, "march to ", "rally to ", "rally at ", "rally on ",
                "regroup at ", "regroup on ")) {
            String target = extractAfterAny(lower,
                    "march to ", "rally to ", "rally at ", "rally on ",
                    "regroup at ", "regroup on ");
            if (target != null) return "rallypoint goto " + target;
        }

        // --- 1. TEAM HIDE / AMBUSH ---
        if (any(lower, "cancel hide", "stop hide", "cancel ambush", "abort ambush")) {
            return "teamhide cancel";
        }
        if (any(lower, "blow the horn", "sound the horn", "horn")) {
            String target = extractAfterAny(lower, "horn on ", "horn ");
            return target != null ? "teamhide horn " + target : "teamhide horn";
        }
        if (any(lower, "reveal", "ambush attack", "unhide", "spring the trap", "strike now")) {
            String target = extractAfterAny(lower, "reveal ", "ambush attack ", "unhide ");
            return target != null ? "teamhide attack " + target : "teamhide attack";
        }
        if (any(lower, "team hide", "hide on ", "hide ", "ambush ")) {
            String target = extractAfterAny(lower, "team hide ", "hide on ", "hide ", "ambush ");
            if (target != null) return "teamhide " + target;
        }

        // --- 2. SURROUND ---
        if (any(lower, "stop surround", "cancel surround", "break surround")) {
            return "botsurround stop";
        }
        if (any(lower, "surround attack", "close in", "collapse")) {
            return "botsurround attack";
        }
        if (any(lower, "surround ", "encircle ")) {
            String target = extractAfterAny(lower, "surround ", "encircle ");
            if (target != null) return "botsurround " + target;
        }

        // --- 3. BUILDS ---
        if (any(lower, "stop build", "cancel build", "halt build")) {
            return "botbuild stop";
        }
        if (lower.contains("build ")) {
            String file = extractAfter(lower, "build ");
            if (file != null) return "botbuild " + file;
        }

        // --- 4. CANNONS ---
        if (any(lower, "fire the cannons", "fire cannons", "fire all cannons",
                "shoot the cannons", "fire cannon", "fire arrow", "open fire", "volley")) {
            return "arrowcannon fire";
        }
        if (any(lower, "disarm pearl", "cancel pearl")) {
            return "pearlcannon disarm";
        }
        if (any(lower, "lineup pearl", "line up pearl", "prep pearl")) {
            return "pearlcannon lineup all";
        }

        // --- 5. FORMATIONS & FACING ---
        if (any(lower, "boat form", "boatform", "boat formation")) {
            return "boatform all";
        }
        if (any(lower, "ghast form", "ghastform", "ghast formation")) {
            return "ghastform all";
        }
        if (any(lower, "point ", "face ")) {
            String dir = extractAfterAny(lower, "point ", "face ");
            if (dir != null && List.of("owner", "leader", "forward", "north", "south",
                    "east", "west", "reset").contains(dir)) {
                return "botpoint " + dir + " all";
            }
        }
        if (any(lower, "form ", "formation ", "get into ", "switch to ")) {
            for (String style : List.of("default", "column", "line", "wedge", "box", "flank",
                    "diamond", "phalanx", "arrow", "circle", "echelon", "chevron",
                    "boat", "ghast", "reset")) {
                if (lower.contains(style)) return "botform " + style + " all";
            }
        }

        // --- 6. FLIGHT ---
        if (any(lower, "fly up", "take off", "takeoff", "airborne")) {
            return "botfly up all";
        }
        if (any(lower, "fly down", "land", "touch down")) {
            return "botfly down all";
        }

        // --- 7. GLOW ---
        if (any(lower, "glow on", "turn on glow", "lights on")) return "botglow on";
        if (any(lower, "glow off", "turn off glow", "lights off")) return "botglow off";
        if (any(lower, "toggle glow", "glow toggle")) return "botglow toggle";

        // --- 8. NATURAL SPAWNS ---
        if (any(lower, "natural spawns on", "spawns on", "enable spawns")) return "botnatural on";
        if (any(lower, "natural spawns off", "spawns off", "disable spawns")) return "botnatural off";
        if (any(lower, "spawn wave", "spawn now")) return "botnatural spawn";

        // --- 9. BODY SWAP ---
        if (any(lower, "swap back", "return body", "my body")) return "bodyswap back";

        // --- 10. ADMIN ---
        if (any(lower, "reload bots", "reload botnick")) return "botnick reload";

        return null;
    }

    private static boolean any(String text, String... phrases) {
        for (String p : phrases) if (text.contains(p)) return true;
        return false;
    }

    private String extractAfterAny(String lower, String... markers) {
        for (String m : markers) {
            String res = extractAfter(lower, m);
            if (res != null) return res;
        }
        return null;
    }

    private String extractAfter(String lower, String marker) {
        int idx = lower.indexOf(marker);
        if (idx >= 0) {
            String rest = lower.substring(idx + marker.length()).trim();
            String[] parts = rest.split("[^a-z0-9_.-]+");
            if (parts.length > 0 && !parts[0].isBlank()) return parts[0];
        }
        return null;
    }

    private void dispatch(Player speaker, String commandLine) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), commandLine);
                if (feedbackToPlayer && speaker != null && speaker.isOnline()) {
                    msg(speaker, "&7[VoiceLink] &a/" + commandLine);
                }
            } catch (Throwable ex) {
                plugin.getLogger().warning("VoiceLink command failed (" + commandLine + "): " + ex.getMessage());
            }
        });
    }

    boolean command(CommandSender sender, String[] args) {
        if (args.length == 0) {
            msg(sender, "&eUsage: /voicelink <status|on|off|feedback|sync|words|addword|removeword|last|test <transcript>>");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status" -> msg(sender, "&eVoiceLink Bridge: &f" + (enabled ? "enabled" : "disabled")
                    + " &7| feedback=&f" + (feedbackToPlayer ? "on" : "off")
                    + " &7| words=&f" + customWords.size()
                    + " &7| api=&f" + (api != null ? "hooked" : "none"));
            case "on" -> { enabled = true; syncWordsToAll(); msg(sender, "&aVoiceLink bridge enabled and synced."); }
            case "off" -> { enabled = false; msg(sender, "&eVoiceLink bridge disabled."); }
            case "feedback" -> {
                feedbackToPlayer = !feedbackToPlayer;
                msg(sender, "&eVoiceLink action feedback: &f" + (feedbackToPlayer ? "on" : "off"));
            }
            case "sync" -> {
                syncWordsToAll();
                msg(sender, "&aSynced " + customWords.size() + " voice words to "
                        + Bukkit.getOnlinePlayers().size() + " player(s).");
            }
            case "words" -> {
                List<String> sorted = new ArrayList<>(new LinkedHashSet<>(customWords));
                msg(sender, "&eVoiceLink words (&f" + sorted.size() + "&e): &f" + String.join(", ", sorted));
            }
            case "addword" -> {
                if (args.length < 2) { msg(sender, "&cUsage: /voicelink addword <word>"); return true; }
                String w = args[1].trim().toLowerCase(Locale.ROOT);
                if (w.isEmpty() || w.length() > MAX_WORD_BYTES) { msg(sender, "&cInvalid word length."); return true; }
                customWords.add(w);
                syncWordsToAll();
                msg(sender, "&aAdded voice word &f" + w + "&a.");
            }
            case "removeword", "delword" -> {
                if (args.length < 2) { msg(sender, "&cUsage: /voicelink removeword <word>"); return true; }
                String w = args[1].trim().toLowerCase(Locale.ROOT);
                customWords.remove(w);
                syncWordsToAll();
                msg(sender, "&aRemoved voice word &f" + w + "&a.");
            }
            case "last" -> {
                if (!(sender instanceof Player p)) { msg(sender, "&cOnly players can run /voicelink last."); return true; }
                String last = lastTranscript.get(p.getUniqueId());
                msg(sender, last == null ? "&7No transcript recorded yet." : "&eLast transcript: &f" + last);
            }
            case "test" -> {
                if (!(sender instanceof Player p)) { msg(sender, "&cOnly players can run /voicelink test."); return true; }
                if (args.length < 2) { msg(sender, "&cUsage: /voicelink test <transcript>"); return true; }
                String transcript = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                lastDispatchAt.remove(p.getUniqueId());
                onPluginMessageReceived(CHANNEL_VOICE, p, encodeVoicePayload(transcript));
                msg(sender, "&aSimulated voice transcript: &f" + transcript);
            }
            default -> msg(sender, "&eUsage: /voicelink <status|on|off|feedback|sync|words|addword|removeword|last|test <transcript>>");
        }
        return true;
    }

    List<String> complete(String[] args) {
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (String s : List.of("status", "on", "off", "feedback", "sync", "words",
                    "addword", "removeword", "last", "test")) {
                if (s.startsWith(p)) out.add(s);
            }
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("removeword")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return customWords.stream().filter(w -> w.startsWith(p)).sorted().toList();
        }
        return List.of();
    }

    private static String decodeVoicePayload(byte[] data) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            if (in.available() < 2) return null;
            int version = in.readUnsignedByte();
            if (version != 1) return null;
            int strLen = readVarInt(in);
            if (strLen < 0 || strLen > 1024 || in.available() < strLen) return null;
            byte[] buf = in.readNBytes(strLen);
            String s = new String(buf, StandardCharsets.UTF_8).trim();
            return s.length() > 256 ? s.substring(0, 256) : s;
        } catch (IOException ex) {
            return null;
        }
    }

    private static byte[] encodeVoicePayload(String transcript) {
        try (ByteArrayOutputStream raw = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(raw)) {
            out.writeByte(1);
            writeUtfString(out, transcript, 256);
            return raw.toByteArray();
        } catch (IOException ex) {
            return new byte[0];
        }
    }

    private static void writeUtfString(DataOutputStream out, String s, int maxChars) throws IOException {
        String clipped = s.length() > maxChars ? s.substring(0, maxChars) : s;
        byte[] bytes = clipped.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, bytes.length);
        out.write(bytes);
    }

    private static void writeVarInt(DataOutputStream out, int value) throws IOException {
        while ((value & -128) != 0) {
            out.writeByte((value & 127) | 128);
            value >>>= 7;
        }
        out.writeByte(value);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int numRead = 0;
        int result = 0;
        byte read;
        do {
            read = in.readByte();
            int value = (read & 127);
            result |= (value << (7 * numRead));
            numRead++;
            if (numRead > 5) throw new IOException("VarInt too big");
        } while ((read & 128) != 0);
        return result;
    }

    private static void msg(CommandSender sender, String text) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', text));
    }
}