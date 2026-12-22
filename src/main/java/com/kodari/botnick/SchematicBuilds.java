package com.kodari.botnick;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.block.BlockTypes;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.world.block.BaseBlock;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

final class SchematicBuilds {
    private final BotNick plugin;
    private final NativePvPBots nativeBots;
    private final File root;
    private boolean busy;
    private int generation;
    private BuildTask active;
    private final Set<Chunk> chunkTickets = new HashSet<>();
    private final Map<UUID, ItemStack> pendingHandRestores = new LinkedHashMap<>();

    SchematicBuilds(BotNick plugin, NativePvPBots nativeBots, File root) {
        this.plugin = plugin;
        this.nativeBots = nativeBots;
        this.root = root;
    }

    void stop(Player player) {
        if (!busy) {
            CannonCommands.message(player, "&eNo schematic build is running.");
            return;
        }
        generation++;
        busy = false;
        if (active != null) active.finish("&eBuild stopped. Placed blocks and any remaining scaffolding stay in place.");
        else {
            releaseChunkTickets();
            CannonCommands.message(player, "&eSchematic loading cancelled.");
        }
    }

    void build(Player player, String folder, String filename, Location base) {
        if (busy) {
            CannonCommands.message(player, "&cA schematic is already loading or building. Use /botbuild stop first.");
            return;
        }
        if (!filename.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}")) {
            CannonCommands.message(player, "&cUse a filename without folders or special characters.");
            return;
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        File directory = folder.isEmpty() ? root : new File(root, folder);
        File candidateFile = new File(directory, filename + (lower.endsWith(".schem")
                || lower.endsWith(".schematic")
                || lower.endsWith(".litematica")
                || lower.endsWith(".litematic") ? "" : ".schem"));
        if (!lower.endsWith(".schem") && !lower.endsWith(".schematic")
                && !lower.endsWith(".litematica") && !lower.endsWith(".litematic")
                && !candidateFile.exists()) {
            for (String ext : new String[]{".litematic", ".litematica", ".schematic"}) {
                File candidate = new File(directory, filename + ext);
                if (candidate.exists()) {
                    candidateFile = candidate;
                    break;
                }
            }
        }
        final File file = candidateFile;
        long maxBytes = Math.max(1, Math.min(128, plugin.getConfig().getInt("construction.max-file-mb", 16))) * 1024L * 1024L;
        long maxVolume = Math.max(1L, Math.min(2_000_000L, plugin.getConfig().getLong("construction.max-volume", 250000L)));
        long nbtLimit = Math.max(32L * 1024L * 1024L, Math.min(512L * 1024L * 1024L, maxVolume * 64L));
        int token = ++generation;
        busy = true;
        CannonCommands.message(player, "&eLoading " + file.getName() + "...");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Path rootDirectory = root.toPath().toRealPath();
                Path expectedDirectory = directory.toPath().toRealPath();
                Path path = file.toPath().toRealPath();
                if (!expectedDirectory.startsWith(rootDirectory)
                        || !path.getParent().equals(expectedDirectory) || !Files.isRegularFile(path)) {
                    throw new IllegalArgumentException("File must be inside the selected schematic folder.");
                }
                if (Files.size(path) > maxBytes) throw new IllegalArgumentException("Schematic file is too large.");
                String fileNameLower = path.getFileName().toString().toLowerCase(Locale.ROOT);
                if (fileNameLower.endsWith(".litematica") || fileNameLower.endsWith(".litematic")) {
                    LitematicaRaw raw = null;
                    Clipboard fallbackClipboard = null;
                    Exception parserError = null;
                    try {
                        raw = readLitematicaRaw(path, maxVolume, nbtLimit);
                    } catch (Exception ex) {
                        parserError = ex;
                    }
                    if (raw == null) {
                        // Use bounded built-in NBT parsing, then optionally use an already-installed
                        // WorldEdit reader. No external Litematica parser is loaded or downloaded.
                        ClipboardFormat format = ClipboardFormats.findByFile(path.toFile());
                        if (format == null) format = ClipboardFormats.findByAlias("litematic");
                        if (format == null) throw parserError == null
                                ? new IllegalArgumentException("No built-in or WorldEdit Litematica reader is available.") : parserError;
                        try (InputStream input = Files.newInputStream(path); ClipboardReader reader = format.getReader(input)) {
                            fallbackClipboard = reader.read();
                            if (parserError != null) {
                                plugin.getLogger().warning("Built-in Litematica reader rejected " + file.getName()
                                        + "; loaded with WorldEdit fallback: " + parserError.getMessage());
                            }
                        } catch (Exception fallbackError) {
                            if (parserError != null) parserError.addSuppressed(fallbackError);
                            throw parserError == null ? fallbackError : parserError;
                        }
                    }
                    if (raw != null) {
                        LitematicaRaw finalRaw = raw;
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (token != generation || !plugin.isEnabled()) return;
                            mapLitematicaPalettesIncrementally(finalRaw, player, file, base, token);
                        });
                        return;
                    }
                    queueBegin(player, file, base, fallbackClipboard, token);
                    return;
                }

                Clipboard clipboard = readSchematicWithFallbacks(path);
                queueBegin(player, file, base, clipboard, token);
            } catch (Exception ex) {
                failLoad(player, file, token, ex);
            }
        });
    }

    private void queueBegin(Player player, File file, Location base, Clipboard clipboard, int token) {
        if (clipboard == null) {
            failLoad(player, file, token, new IllegalArgumentException("Schematic reader returned no clipboard."));
            return;
        }
        if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> begin(player, file.getName(), base, clipboard, token));
    }

    private void failLoad(Player player, File file, int token, Throwable error) {
        plugin.getLogger().log(java.util.logging.Level.WARNING, "Failed to load schematic " + file.getName(), error);
        if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> {
            if (token != generation) return;
            busy = false;
            String msg = error.getMessage();
            if (msg == null || msg.isBlank()) msg = error.getClass().getSimpleName();
            if (player.isOnline()) CannonCommands.message(player, "&cCould not load schematic: " + msg);
        });
    }

    private void begin(Player owner, String schematicName, Location base, Clipboard clipboard, int token) {
        if (token != generation) return;
        if (!owner.isOnline() || base.getWorld() == null) {
            busy = false;
            return;
        }
        BlockVector3 size = clipboard.getDimensions();
        int width = size.x();
        int height = size.y();
        int depth = size.z();
        long maxVolume = Math.max(1L, Math.min(2_000_000L,
                plugin.getConfig().getLong("construction.max-volume", 250000L)));
        String requestedMode = plugin.getConfig().getString("construction.paste-mode", "pvpbot");
        if (requestedMode != null && (requestedMode.equalsIgnoreCase("pvpbot")
                || requestedMode.equalsIgnoreCase("ai") || requestedMode.equalsIgnoreCase("builder"))) {
            long pvpBotLimit = Math.max(1L, Math.min(150_000L,
                    plugin.getConfig().getLong("construction.pvpbot-max-volume", 75000L)));
            maxVolume = Math.min(maxVolume, pvpBotLimit);
        }
        long volume;
        try {
            if (width <= 0 || height <= 0 || depth <= 0) throw new ArithmeticException("non-positive dimensions");
            volume = Math.multiplyExact(Math.multiplyExact((long) width, (long) height), (long) depth);
        } catch (ArithmeticException invalidSize) {
            busy = false;
            CannonCommands.message(owner, "&cSchematic bounds rejected: " + width + "x" + height + "x" + depth + " (dimension overflow).");
            return;
        }
        if (volume > maxVolume) {
            busy = false;
            CannonCommands.message(owner, "&cSchematic bounds rejected: " + width + "x" + height + "x" + depth
                    + " (volume " + volume + ", limit " + maxVolume + ").");
            return;
        }

        final int rotation;
        final String mirror;
        try {
            rotation = configuredRotation();
            mirror = configuredMirror();
        } catch (IllegalArgumentException ex) {
            busy = false;
            CannonCommands.message(owner, "&cInvalid construction transform: " + ex.getMessage());
            return;
        }
        int placedWidth = rotation == 90 || rotation == 270 ? depth : width;
        int placedDepth = rotation == 90 || rotation == 270 ? width : depth;
        int minY = base.getBlockY();
        long maxY = (long) minY + height - 1L;
        if (minY < base.getWorld().getMinHeight() || maxY >= base.getWorld().getMaxHeight()) {
            busy = false;
            CannonCommands.message(owner, "&cSchematic Y bounds outside world: " + minY + ".." + maxY);
            return;
        }
        long maxX = (long) base.getBlockX() + placedWidth - 1L;
        long maxZ = (long) base.getBlockZ() + placedDepth - 1L;
        if (Math.abs((long) base.getBlockX()) > 29_999_984L || Math.abs((long) base.getBlockZ()) > 29_999_984L
                || Math.abs(maxX) > 29_999_984L || Math.abs(maxZ) > 29_999_984L) {
            busy = false;
            CannonCommands.message(owner, "&cSchematic X/Z bounds exceed Minecraft world limits.");
            return;
        }
        World world = base.getWorld();
        if (!world.getWorldBorder().isInside(new Location(world, base.getBlockX(), minY, base.getBlockZ()))
                || !world.getWorldBorder().isInside(new Location(world, maxX, minY, maxZ))) {
            busy = false;
            CannonCommands.message(owner, "&cSchematic target exceeds world border.");
            return;
        }

        int minChunkX = Math.floorDiv(base.getBlockX(), 16);
        int maxChunkX = Math.floorDiv((int) maxX, 16);
        int minChunkZ = Math.floorDiv(base.getBlockZ(), 16);
        int maxChunkZ = Math.floorDiv((int) maxZ, 16);
        long chunkCount = (long) (maxChunkX - minChunkX + 1) * (maxChunkZ - minChunkZ + 1);
        int maxChunks = Math.max(1, Math.min(512, plugin.getConfig().getInt("construction.max-chunks", 256)));
        if (chunkCount > maxChunks) {
            busy = false;
            CannonCommands.message(owner, "&cSchematic needs " + chunkCount + " chunks; limit is " + maxChunks + ". Reduce size or raise construction.max-chunks.");
            return;
        }

        final int finalWidth = width;
        final int finalHeight = height;
        final int finalDepth = depth;
        loadTargetChunks(world, minChunkX, maxChunkX, minChunkZ, maxChunkZ, token, owner, () -> {
            if (token != generation) return;
            if (!owner.isOnline()) {
                busy = false;
                releaseChunkTickets();
                return;
            }
            List<LivingEntity> builders = collectBuilders(owner, base);
            if (builders.isEmpty()) {
                busy = false;
                releaseChunkTickets();
                CannonCommands.message(owner, "&cNo nearby bots available to build.");
                return;
            }
            if (nativeBots != null) {
                for (LivingEntity bot : builders) nativeBots.setBuilding(bot.getUniqueId(), true);
            }
            active = new BuildTask(owner, schematicName, base, clipboard, builders, finalWidth, finalHeight, finalDepth, rotation, mirror);
            active.runTaskTimer(plugin, 1L, 1L);
            CannonCommands.message(owner, "&aStarting schematic build with " + builders.size()
                    + " bot(s) (" + placedWidth + "x" + finalHeight + "x" + placedDepth + ", rotation " + rotation + ", mirror " + mirror + ").");
        });
    }

    private int configuredRotation() {
        int rotation = plugin.getConfig().getInt("construction.rotation", 0);
        if (rotation != 0 && rotation != 90 && rotation != 180 && rotation != 270) {
            throw new IllegalArgumentException("construction.rotation must be 0, 90, 180, or 270.");
        }
        return rotation;
    }

    private String configuredMirror() {
        String mirror = plugin.getConfig().getString("construction.mirror", "none");
        mirror = mirror == null ? "none" : mirror.trim().toLowerCase(Locale.ROOT);
        if (!mirror.equals("none") && !mirror.equals("left_right") && !mirror.equals("front_back")) {
            throw new IllegalArgumentException("construction.mirror must be none, left_right, or front_back.");
        }
        return mirror;
    }

    private void loadTargetChunks(World world, int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ,
                                  int token, Player owner, Runnable whenLoaded) {
        List<CompletableFuture<org.bukkit.Chunk>> requests = new ArrayList<>();
        try {
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                    requests.add(world.getChunkAtAsync(cx, cz, true));
                }
            }
        } catch (RuntimeException ex) {
            releaseChunkTickets();
            busy = false;
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Could not queue schematic chunk loads", ex);
            CannonCommands.message(owner, "&cCould not load schematic chunks: " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
            return;
        }
        CompletableFuture.allOf(requests.toArray(CompletableFuture[]::new)).whenComplete((ignored, error) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (token != generation) return;
                if (error != null) {
                    busy = false;
                    Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "Schematic chunk load failed", cause);
                    if (owner.isOnline()) CannonCommands.message(owner, "&cSchematic chunk load failed: " + cause.getClass().getSimpleName() + ": " + cause.getMessage());
                    return;
                }
                try {
                    // Keep region resident for entire incremental build; release tickets on every finish/cancel path.
                    for (CompletableFuture<Chunk> request : requests) {
                        Chunk chunk = request.getNow(null);
                        if (chunk == null || !chunk.isLoaded()) throw new IllegalStateException("Chunk load completed without a loaded chunk.");
                        if (!plugin.retainPluginChunkTicket(chunk)) {
                            throw new IllegalStateException("Could not retain chunk ticket for "
                                    + chunk.getWorld().getName() + " " + chunk.getX() + "," + chunk.getZ());
                        }
                        chunkTickets.add(chunk);
                    }
                    whenLoaded.run();
                } catch (RuntimeException ex) {
                    releaseChunkTickets();
                    busy = false;
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "Could not retain schematic target chunks", ex);
                    if (owner.isOnline()) CannonCommands.message(owner, "&cCould not retain schematic chunks: " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
                }
            });
        });
    }

    private List<LivingEntity> collectBuilders(Player owner, Location base) {
        List<LivingEntity> out = new ArrayList<>();
        int radius = Math.max(8, Math.min(256, plugin.getConfig().getInt("construction.builder-radius", 64)));
        double maxDistSq = (double) radius * radius;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.getUniqueId().equals(owner.getUniqueId())
                    && plugin.isBotEntity(p)
                    && p.getWorld() == base.getWorld()
                    && p.getLocation().distanceSquared(base) <= maxDistSq) {
                out.add(p);
            }
        }
        return out;
    }

    private static final class BuildStep {
        final BlockVector3 target;
        final BaseBlock state;
        final BlockData data;
        final Material mat;

        BuildStep(BlockVector3 target, BaseBlock state, BlockData data, Material mat) {
            this.target = target;
            this.state = state;
            this.data = data;
            this.mat = mat;
        }
    }

    private final class BuildTask extends BukkitRunnable {
        private final Player owner;
        private final String schematicName;
        private final Location base;
        private final List<LivingEntity> builders;
        private final List<LivingEntity> reservedBuilders;
        private final com.sk89q.worldedit.world.World weWorld;
        private final World bukkitWorld;
        private final List<BuildStep> steps = new ArrayList<>();
        private final List<BuildStep> attachSteps = new ArrayList<>();
        private final List<Block> placedScaffolding = new ArrayList<>();
        private final BlockVector3 sourceMinimum;
        private final int sourceWidth;
        private final int sourceHeight;
        private final int sourceDepth;
        private long prepareCursor;
        private boolean preparing = true;
        private final Material scaffoldMaterial;
        private final boolean instaSupply;
        private final int rotation;
        private final String mirror;
        private final Clipboard currentClipboard;
        private final Map<UUID, ItemStack> originalMainHands = new HashMap<>();
        private final PvPBotBuildBridge pvpBotBridge = new PvPBotBuildBridge(plugin);
        private PvPBotBuildBridge.Session pvpBotSession;
        private final List<PvPBotBuildBridge.Placement> pvpBotPlacements = new ArrayList<>();
        private int pvpBotPlacementCursor;
        private int stepIndex = 0;
        private int placed = 0;
        private int scaffoldBroken = 0;
        private int builderIndex = 0;
        private boolean tearingDown = false;
        private int teardownIndex = 0;

        BuildTask(Player owner, String schematicName, Location base, Clipboard clipboard, List<LivingEntity> builders, int width, int height, int depth, int rotation, String mirror) {
            this.owner = owner;
            this.schematicName = schematicName;
            this.currentClipboard = clipboard;
            this.rotation = rotation;
            this.mirror = mirror;
            this.base = base;
            this.builders = builders;
            this.reservedBuilders = new ArrayList<>(builders);
            this.bukkitWorld = base.getWorld();
            this.weWorld = BukkitAdapter.adapt(this.bukkitWorld);
            this.instaSupply = plugin.getConfig().getBoolean("construction.insta-supply", true);

            String scaffName = plugin.getConfig().getString("construction.scaffold-material", "SCAFFOLDING");
            Material parsedScaff = Material.matchMaterial(scaffName == null ? "SCAFFOLDING" : scaffName);
            this.scaffoldMaterial = (parsedScaff != null && parsedScaff.isBlock()) ? parsedScaff : Material.SCAFFOLDING;

            // Precompute block plan over multiple ticks; large clipboard must not freeze main thread.
            this.sourceMinimum = clipboard.getMinimumPoint();
            this.sourceWidth = width;
            this.sourceHeight = height;
            this.sourceDepth = depth;
        }

        private int[] transformXZ(int x, int z, int width, int depth, int rotation, String mirror) {
            int mx = x;
            int mz = z;
            if ("left_right".equals(mirror)) mx = width - 1 - mx;
            else if ("front_back".equals(mirror)) mz = depth - 1 - mz;
            return switch (rotation) {
                case 90 -> new int[]{depth - 1 - mz, mx};
                case 180 -> new int[]{width - 1 - mx, depth - 1 - mz};
                case 270 -> new int[]{mz, width - 1 - mx};
                default -> new int[]{mx, mz};
            };
        }

        private BaseBlock transformBlockState(BaseBlock state, int rotation, String mirror) {
            if (rotation == 0 && "none".equals(mirror)) return state;
            BlockData data = BukkitAdapter.adapt(state);
            if ("left_right".equals(mirror)) data.mirror(Mirror.LEFT_RIGHT);
            else if ("front_back".equals(mirror)) data.mirror(Mirror.FRONT_BACK);
            switch (rotation) {
                case 90 -> data.rotate(StructureRotation.CLOCKWISE_90);
                case 180 -> data.rotate(StructureRotation.CLOCKWISE_180);
                case 270 -> data.rotate(StructureRotation.COUNTERCLOCKWISE_90);
                default -> { }
            }
            return BukkitAdapter.adapt(data).toBaseBlock();
        }

        private boolean isAttachable(Material mat) {
            String n = mat.name();
            return n.contains("TORCH") || n.contains("SIGN") || n.contains("BUTTON")
                    || n.contains("LEVER") || n.contains("DOOR") || n.contains("TRAPDOOR")
                    || n.contains("LANTERN") || n.contains("CARPET") || n.contains("PRESSURE_PLATE")
                    || n.contains("RAIL") || n.contains("REDSTONE") || n.contains("REPEATER")
                    || n.contains("COMPARATOR") || n.contains("LADDER") || n.contains("VINE")
                    || n.contains("BANNER") || n.contains("FLOWER") || n.contains("SAPLING");
        }

        @Override
        public void run() {
            if (!owner.isOnline()) {
                finish("&eBuild stopped because its owner disconnected.");
                return;
            }
            builders.removeIf(bot -> !bot.isValid() || bot.isDead() || bot.getWorld() != bukkitWorld);
            if (builders.isEmpty()) {
                finish("&cBuild stopped: no builders remain.");
                return;
            }

            boolean pvpBotBuild = isPvPBotBuildMode();
            boolean directPaste = isDirectPasteMode();
            int configuredBudget = plugin.getConfig().getInt("construction.blocks-per-tick", directPaste ? 512 : 4);
            int budget = Math.max(1, Math.min(directPaste ? 2048 : 20, configuredBudget));

            try {
                if (preparing) {
                    int prepareBudget = Math.max(100, Math.min(10000,
                            plugin.getConfig().getInt("construction.preparation-blocks-per-tick", 1500)));
                    prepareSteps(prepareBudget);
                    return;
                }
                if (pvpBotBuild) {
                    runPvPBotBuildPhase();
                    return;
                }
                if (!tearingDown) {
                    runBuildPhase(budget);
                } else {
                    runTeardownPhase(budget);
                }
            } catch (Exception ex) {
                BuildStep failed = stepIndex > 0 && stepIndex <= steps.size() ? steps.get(stepIndex - 1) : null;
                String detail = failed == null ? "phase=" + (preparing ? "palette-prepare" : tearingDown ? "teardown" : "build")
                        : "block=" + (failed.mat == null ? "unknown" : failed.mat.name()) + " state=" + failed.state.getAsString()
                        + " coords=" + failed.target.x() + "," + failed.target.y() + "," + failed.target.z();
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Schematic build failure " + detail + " cause=" + ex, ex);
                finish("&cBuild failed at " + detail + " cause=" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
            }
        }

        private void prepareSteps(int budget) {
            long total = (long) sourceWidth * sourceHeight * sourceDepth;
            boolean airSkip = plugin.getConfig().getBoolean("construction.air-skip", true);
            for (int n = 0; n < budget && prepareCursor < total; n++, prepareCursor++) {
                int x = (int) (prepareCursor % sourceWidth);
                int z = (int) ((prepareCursor / sourceWidth) % sourceDepth);
                int y = (int) (prepareCursor / ((long) sourceWidth * sourceDepth));
                BlockVector3 source = sourceMinimum.add(x, y, z);
                int[] transformed = transformXZ(x, z, sourceWidth, sourceDepth, rotation, mirror);
                BlockVector3 target = BlockVector3.at(base.getBlockX() + transformed[0], base.getBlockY() + y,
                        base.getBlockZ() + transformed[1]);
                BaseBlock rawState = null;
                try {
                    rawState = clipboardState(source);
                    if (rawState == null || rawState.getBlockType() == null) {
                        throw new IllegalStateException("Clipboard returned null blockstate");
                    }
                    if (rawState.getBlockType().getMaterial().isAir() && airSkip) continue;
                    BaseBlock state = transformBlockState(rawState, rotation, mirror);
                    BlockData blockData = BukkitAdapter.adapt(state);
                    if (blockData == null) throw new IllegalStateException("BukkitAdapter returned null BlockData");
                    Material mat = blockData.getMaterial();
                    BuildStep step = new BuildStep(target, state, blockData, mat);
                    if (mat != null && isAttachable(mat)) attachSteps.add(step);
                    else steps.add(step);
                } catch (RuntimeException ex) {
                    String raw = rawState == null ? "<null>" : rawState.getAsString();
                    throw new IllegalStateException("Palette/blockstate mapping failed: "
                            + raw + " source=" + source.x() + "," + source.y() + "," + source.z()
                            + " target=" + target.x() + "," + target.y() + "," + target.z()
                            + "; cause=" + ex.getClass().getSimpleName() + ": " + ex.getMessage(), ex);
                }
            }
            if (prepareCursor >= total) {
                steps.addAll(attachSteps);
                attachSteps.clear();
                preparing = false;
                CannonCommands.message(owner, "&eBlock plan ready (" + steps.size() + " placements). Building...");
            }
        }

        private BaseBlock clipboardState(BlockVector3 source) {
            // Kept as a tiny wrapper so palette lookup failures include exact source coordinates.
            return currentClipboard.getFullBlock(source);
        }

        private String pasteMode() {
            String mode = plugin.getConfig().getString("construction.paste-mode", "pvpbot");
            return mode == null ? "pvpbot" : mode.trim().toLowerCase(Locale.ROOT);
        }

        private boolean isDirectPasteMode() {
            String mode = pasteMode();
            return mode.equals("direct") || mode.equals("blimp");
        }

        private boolean isPvPBotBuildMode() {
            String mode = pasteMode();
            return mode.equals("pvpbot") || mode.equals("ai") || mode.equals("builder");
        }

        /** Delegate real building to PvPBot's native AI BuildController/BuildJob pipeline. */
        private void runPvPBotBuildPhase() throws Exception {
            if (pvpBotSession == null) {
                int placementBudget = Math.max(100, Math.min(10000,
                        plugin.getConfig().getInt("construction.pvpbot-placement-preparation-blocks-per-tick", 2000)));
                int end = Math.min(steps.size(), pvpBotPlacementCursor + placementBudget);
                while (pvpBotPlacementCursor < end) {
                    BuildStep step = steps.get(pvpBotPlacementCursor++);
                    pvpBotPlacements.add(new PvPBotBuildBridge.Placement(step.target.x(), step.target.y(),
                            step.target.z(), step.data));
                }
                if (pvpBotPlacementCursor < steps.size()) return;

                String scaffoldName = plugin.getConfig().getString("construction.pvpbot-scaffold-material", "COBBLESTONE");
                Material parsedScaffold = scaffoldName == null ? Material.COBBLESTONE : Material.matchMaterial(scaffoldName);
                Material scaffold = parsedScaffold != null && parsedScaffold.isBlock() && parsedScaffold.isItem()
                        ? parsedScaffold : Material.COBBLESTONE;
                pvpBotSession = pvpBotBridge.start(schematicName, bukkitWorld,
                        base.getBlockX(), base.getBlockY(), base.getBlockZ(), pvpBotPlacements, builders,
                        instaSupply, scaffold);
                pvpBotPlacements.clear();
                int total = pvpBotBridge.total(pvpBotSession);
                CannonCommands.message(owner, "&aPvPBot AI assigned " + pvpBotSession.builders.size()
                        + " builder(s) to " + total + " block task(s). Bots will pathfind, scaffold, clear obstructions and place blocks.");
                return;
            }

            placed = pvpBotBridge.completed(pvpBotSession);
            if (pvpBotBridge.isCancelled(pvpBotSession)) {
                pvpBotBridge.cancel(pvpBotSession);
                pvpBotSession = null;
                finish("&cPvPBot build was cancelled.");
                return;
            }
            if (pvpBotBridge.liveBuilders(pvpBotSession) == 0) {
                pvpBotBridge.cancel(pvpBotSession);
                pvpBotSession = null;
                finish("&cPvPBot build stopped: all assigned builders disconnected or died.");
                return;
            }
            if (pvpBotBridge.isFinished(pvpBotSession)) {
                int total = pvpBotBridge.total(pvpBotSession);
                pvpBotBridge.finish(pvpBotSession);
                pvpBotSession = null;
                finish("&aPvPBot builders completed structure: " + placed + "/" + total + " block task(s).");
            }
        }

        /**
         * Blimp-style paste: apply prepared blockstates directly in a bounded per-tick batch.
         * This avoids one WorldEdit operation, bot movement and inventory swap per block.
         */
        private void runDirectPastePhase(int budget) {
            if (stepIndex >= steps.size()) {
                finishBuildOrTeardown();
                return;
            }

            // Keep one builder visibly involved per batch; block placement itself stays atomic and batched.
            BuildStep first = steps.get(stepIndex);
            Block firstBlock = bukkitWorld.getBlockAt(first.target.x(), first.target.y(), first.target.z());
            LivingEntity builder = builders.get(builderIndex++ % builders.size());
            moveNearExisting(builder, firstBlock);
            faceBlock(builder, firstBlock);
            builder.swingMainHand();

            boolean effects = plugin.getConfig().getBoolean("construction.direct-paste-effects", false);
            for (int i = 0; i < budget && stepIndex < steps.size(); i++) {
                BuildStep step = steps.get(stepIndex++);
                Block block = bukkitWorld.getBlockAt(step.target.x(), step.target.y(), step.target.z());
                try {
                    block.setBlockData(step.data, false);
                } catch (RuntimeException ex) {
                    throw new IllegalStateException("Direct schematic paste failed for "
                            + (step.mat == null ? "unknown" : step.mat.name()) + " at "
                            + step.target.x() + "," + step.target.y() + "," + step.target.z()
                            + " state=" + step.state.getAsString(), ex);
                }
                if (effects && (i == 0 || i % 32 == 0)) playPlaceEffects(block, step.mat);
                placed++;
            }

            if (stepIndex >= steps.size()) finishBuildOrTeardown();
        }

        private void finishBuildOrTeardown() {
            if (placedScaffolding.isEmpty()) {
                finish("&aBuild finished: placed " + placed + " blocks.");
            } else {
                tearingDown = true;
                Collections.reverse(placedScaffolding);
                teardownIndex = 0;
                CannonCommands.message(owner, "&eStructure complete! Bots are breaking " + placedScaffolding.size() + " scaffold block(s)...");
            }
        }

        private void runBuildPhase(int budget) {
            if (isDirectPasteMode()) {
                runDirectPastePhase(budget);
                return;
            }
            for (int i = 0; i < budget && stepIndex < steps.size(); i++) {
                BuildStep step = steps.get(stepIndex++);
                Block block = bukkitWorld.getBlockAt(step.target.x(), step.target.y(), step.target.z());
                LivingEntity bot = builders.get(builderIndex++ % builders.size());

                // Insta-supply block into bot's main hand/inventory
                if (instaSupply && step.mat != null && step.mat.isItem()) {
                    ensureBotHasItem(bot, step.mat);
                }

                // Scaffold beneath the bot if placing high above solid ground
                scaffoldAndMoveNear(bot, block);

                // Look directly at the block being right-clicked
                faceBlock(bot, block);

                // Simulate right-click placement animation & sound/particles
                bot.swingMainHand();
                boolean worldEditPlaced = false;
                WorldEditException worldEditFailure = null;
                try {
                    worldEditPlaced = weWorld.setBlock(step.target, step.state);
                } catch (WorldEditException primary) {
                    worldEditFailure = primary;
                }
                if (!worldEditPlaced) {
                    try {
                        BlockData exactState = BukkitAdapter.adapt(step.state);
                        block.setBlockData(exactState, false);
                    } catch (RuntimeException fallback) {
                        Throwable cause = worldEditFailure != null ? worldEditFailure
                                : new IllegalStateException("WorldEdit returned false without an exception.");
                        cause.addSuppressed(fallback);
                        throw new IllegalStateException("Block-state placement failed for "
                                + (step.mat == null ? "unknown" : step.mat.name()) + " at "
                                + step.target.x() + "," + step.target.y() + "," + step.target.z()
                                + " state=" + step.state.getAsString(), cause);
                    }
                }
                playPlaceEffects(block, step.mat);
                placed++;
            }

            if (stepIndex >= steps.size()) finishBuildOrTeardown();
        }

        private void runTeardownPhase(int budget) {
            for (int i = 0; i < budget && teardownIndex < placedScaffolding.size(); i++) {
                Block scaff = placedScaffolding.get(teardownIndex++);
                if (scaff.getType() != scaffoldMaterial) continue;

                LivingEntity bot = builders.get(builderIndex++ % builders.size());
                moveNearExisting(bot, scaff);
                faceBlock(bot, scaff);

                // Simulate breaking the scaffold block
                bot.swingMainHand();
                BlockData data = scaff.getBlockData();
                Location center = scaff.getLocation().add(0.5, 0.5, 0.5);
                bukkitWorld.spawnParticle(Particle.BLOCK, center, 10, 0.25, 0.25, 0.25, data);
                bukkitWorld.playSound(center, data.getSoundGroup().getBreakSound(), 0.7f, 1.0f);
                scaff.setType(Material.AIR, false);
                scaffoldBroken++;
            }

            if (teardownIndex >= placedScaffolding.size()) {
                finish("&aBuild finished: placed " + placed + " blocks and removed " + scaffoldBroken + " scaffold block(s).");
            }
        }

        private void ensureBotHasItem(LivingEntity bot, Material mat) {
            if (!(bot instanceof Player player) || mat == null || !mat.isItem()) return;
            if (plugin.isInventoryActionLocked(player)) return;
            UUID id = player.getUniqueId();
            // A previous build may have queued restoration while this bot was eating. Apply
            // that saved hand before capturing a new snapshot, or the next build saves a
            // temporary schematic item instead of the player's real item.
            ItemStack pending = pendingHandRestores.remove(id);
            if (pending != null) player.getInventory().setItemInMainHand(
                    pending.getType().isAir() ? null : pending.clone());
            originalMainHands.computeIfAbsent(id, ignored -> {
                ItemStack held = player.getInventory().getItemInMainHand();
                return held == null || held.getType().isAir() ? new ItemStack(Material.AIR) : held.clone();
            });
            player.getInventory().setItemInMainHand(new ItemStack(mat, Math.min(64, mat.getMaxStackSize())));
        }

        private void scaffoldAndMoveNear(LivingEntity bot, Block targetBlock) {
            Location current = bot.getLocation();
            Location targetCenter = targetBlock.getLocation().add(0.5, 0.5, 0.5);
            if (current.distanceSquared(targetCenter) <= 16.0) return;

            // Try to find a natural standing spot next to the target block
            for (int[] offset : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Block feet = targetBlock.getRelative(offset[0], 0, offset[1]);
                if (!isChunkLoadedAt(feet.getX(), feet.getZ())) continue;
                if (feet.isPassable() && feet.getRelative(0, 1, 0).isPassable()
                        && feet.getRelative(0, -1, 0).getType().isSolid()) {
                    Location stand = feet.getLocation().add(0.5, 0.0, 0.5);
                    stand.setDirection(targetCenter.toVector().subtract(stand.toVector()));
                    moveBotSmoothly(bot, stand);
                    return;
                }
            }

            // Build a temporary scaffold pillar beneath a nearby spot so the bot can stand and reach the block
            Block baseSpot = null;
            for (int[] offset : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Block candidate = targetBlock.getRelative(offset[0], 0, offset[1]);
                if (!isChunkLoadedAt(candidate.getX(), candidate.getZ())) continue;
                if (candidate.isPassable()) { baseSpot = candidate; break; }
            }
            if (baseSpot == null) return;

            Block under = baseSpot.getRelative(0, -1, 0);
            int maxHeight = 24;
            int added = 0;
            while (added < maxHeight && under.getY() > bukkitWorld.getMinHeight() && under.isPassable()) {
                under.setType(scaffoldMaterial, false);
                placedScaffolding.add(under);
                Location c = under.getLocation().add(0.5, 0.5, 0.5);
                bukkitWorld.playSound(c, under.getBlockData().getSoundGroup().getPlaceSound(), 0.45f, 1.0f);
                under = under.getRelative(0, -1, 0);
                added++;
            }

            Location stand = baseSpot.getLocation().add(0.5, 0.0, 0.5);
            stand.setDirection(targetCenter.toVector().subtract(stand.toVector()));
            moveBotSmoothly(bot, stand);
        }

        private void moveNearExisting(LivingEntity bot, Block targetBlock) {
            Location current = bot.getLocation();
            Location targetCenter = targetBlock.getLocation().add(0.5, 0.5, 0.5);
            if (current.distanceSquared(targetCenter) <= 20.25) return;
            Location stand = targetBlock.getLocation().add(1.5, 0.0, 0.5);
            stand.setDirection(targetCenter.toVector().subtract(stand.toVector()));
            moveBotSmoothly(bot, stand);
        }

        private void moveBotSmoothly(LivingEntity bot, Location dest) {
            Location cur = bot.getLocation();
            if (cur.getWorld() != dest.getWorld()) return;
            double distSq = cur.distanceSquared(dest);
            if (distSq > 256.0 && Collide.chunkLoaded(dest)) {
                bot.teleport(dest);
                return;
            }
            if (distSq > 0.25) {
                Vector delta = dest.toVector().subtract(cur.toVector());
                double distance = delta.length();
                if (distance > 1.0e-4) bot.setVelocity(delta.multiply(Math.min(0.45, 0.45 / distance)));
            }
            bot.setRotation(dest.getYaw(), dest.getPitch());
        }

        private void faceBlock(LivingEntity bot, Block block) {
            Location eye = bot.getEyeLocation();
            Location target = block.getLocation().add(0.5, 0.5, 0.5);
            Vector direction = target.toVector().subtract(eye.toVector());
            Location look = bot.getLocation().clone();
            look.setDirection(direction);
            bot.setRotation(look.getYaw(), look.getPitch());
        }

        private void playPlaceEffects(Block block, Material mat) {
            if (mat == null || mat.isAir()) return;
            Location center = block.getLocation().add(0.5, 0.5, 0.5);
            BlockData data = block.getBlockData();
            bukkitWorld.playSound(center, data.getSoundGroup().getPlaceSound(), 0.75f, 0.95f + (float) (Math.random() * 0.1));
            bukkitWorld.spawnParticle(Particle.BLOCK, center, 6, 0.2, 0.2, 0.2, data);
        }

        private ItemStack takeOriginalMainHand(UUID id) {
            return originalMainHands.remove(id);
        }

        void finish(String text) {
            cancel();
            if (pvpBotSession != null) {
                pvpBotBridge.cancel(pvpBotSession);
                pvpBotSession = null;
            }
            for (LivingEntity bot : reservedBuilders) {
                if (nativeBots != null) nativeBots.setBuilding(bot.getUniqueId(), false);
                if (bot instanceof Player player && player.isOnline()) {
                    ItemStack original = originalMainHands.remove(player.getUniqueId());
                    if (original != null) {
                        UUID id = player.getUniqueId();
                        if (plugin.isEnabled() && plugin.isInventoryActionLocked(player)) {
                            pendingHandRestores.put(id, original.clone());
                            plugin.runWhenInventoryUnlocked(player, () -> {
                                ItemStack pending = pendingHandRestores.remove(id);
                                if (pending != null && player.isOnline()) {
                                    player.getInventory().setItemInMainHand(pending.getType().isAir() ? null : pending.clone());
                                }
                            });
                        } else {
                            player.getInventory().setItemInMainHand(original.getType().isAir() ? null : original.clone());
                        }
                    }
                }
            }
            active = null;
            busy = false;
            releaseChunkTickets();
            if (owner.isOnline()) CannonCommands.message(owner, text);
        }
    }

    private boolean isChunkLoadedAt(int blockX, int blockZ) {
        return active != null && active.bukkitWorld.isChunkLoaded(Math.floorDiv(blockX, 16), Math.floorDiv(blockZ, 16));
    }

    private void releaseChunkTickets() {
        for (Chunk chunk : new ArrayList<>(chunkTickets)) {
            plugin.releasePluginChunkTicket(chunk);
        }
        chunkTickets.clear();
    }

    /** Restore any temporary builder hand before its player inventory is saved on disconnect. */
    void onQuit(Player player) {
        if (player == null) return;
        UUID id = player.getUniqueId();
        ItemStack pending = pendingHandRestores.remove(id);
        if (pending == null && active != null) pending = active.takeOriginalMainHand(id);
        if (pending != null) player.getInventory().setItemInMainHand(pending.getType().isAir() ? null : pending.clone());
    }

    void shutdown() {
        generation++;
        busy = false;
        if (active != null) active.finish("&eBuild stopped because plugin is disabling.");
        else releaseChunkTickets();
        for (Map.Entry<UUID, ItemStack> entry : new ArrayList<>(pendingHandRestores.entrySet())) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && player.isOnline()) {
                ItemStack original = entry.getValue();
                player.getInventory().setItemInMainHand(original.getType().isAir() ? null : original.clone());
            }
            pendingHandRestores.remove(entry.getKey());
        }
    }

    private static final class LitematicaRawRegion {
        final String name;
        final int originX, originY, originZ;
        final int stepX, stepY, stepZ;
        final int sizeX, sizeY, sizeZ;
        final int bits;
        final long cellCount;
        final String[] palette;
        final long[] blockStates;
        final int[] decodedPaletteIndices;

        LitematicaRawRegion(String name, int originX, int originY, int originZ,
                            int stepX, int stepY, int stepZ, int sizeX, int sizeY, int sizeZ,
                            int bits, long cellCount, String[] palette, long[] blockStates) {
            this(name, originX, originY, originZ, stepX, stepY, stepZ, sizeX, sizeY, sizeZ,
                    bits, cellCount, palette, blockStates, null);
        }

        LitematicaRawRegion(String name, int originX, int originY, int originZ,
                            int stepX, int stepY, int stepZ, int sizeX, int sizeY, int sizeZ,
                            int bits, long cellCount, String[] palette, long[] blockStates,
                            int[] decodedPaletteIndices) {
            this.name = name;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.stepX = stepX;
            this.stepY = stepY;
            this.stepZ = stepZ;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.bits = bits;
            this.cellCount = cellCount;
            this.palette = palette;
            this.blockStates = blockStates;
            this.decodedPaletteIndices = decodedPaletteIndices;
        }
    }

    private static final class LitematicaRaw {
        final List<LitematicaRawRegion> regions;
        final int minX, minY, minZ, maxX, maxY, maxZ;
        final int blockEntityCount;

        LitematicaRaw(List<LitematicaRawRegion> regions, int minX, int minY, int minZ,
                      int maxX, int maxY, int maxZ, int blockEntityCount) {
            this.regions = regions;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
            this.blockEntityCount = blockEntityCount;
        }
    }

    @SuppressWarnings("unchecked")
    private LitematicaRaw readLitematicaRaw(Path path, long maxVolume, long nbtLimit) throws Exception {
        Map<String, Object> root;
        try (InputStream raw = Files.newInputStream(path);
             PushbackInputStream probe = new PushbackInputStream(new BufferedInputStream(raw), 2)) {
            byte[] signature = probe.readNBytes(2);
            if (signature.length != 2) throw new IllegalArgumentException("Litematica file is truncated before NBT header.");
            probe.unread(signature);
            InputStream decoded = (signature[0] == (byte) 0x1f && signature[1] == (byte) 0x8b)
                    ? new GZIPInputStream(probe) : probe;
            try (DataInputStream in = new DataInputStream(new BoundedInputStream(decoded, nbtLimit))) {
            int rootType = in.readUnsignedByte();
            if (rootType != 10) throw new IllegalArgumentException("Invalid Litematica NBT root tag.");
            readNbtString(in);
            Object parsed = readNbtPayload(in, 10, 0);
            if (!(parsed instanceof Map<?, ?> map)) throw new IllegalArgumentException("Malformed Litematica root.");
            root = (Map<String, Object>) map;
            }
        }
        Object regionsObj = root.get("Regions");
        if (!(regionsObj instanceof Map<?, ?> regionsMap) || regionsMap.isEmpty()) {
            throw new IllegalArgumentException("Litematica file contains no Regions.");
        }

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        int blockEntityCount = 0;
        long totalCells = 0L;
        List<LitematicaRawRegion> regions = new ArrayList<>();

        for (Map.Entry<?, ?> regionEntry : regionsMap.entrySet()) {
            Object regObj = regionEntry.getValue();
            if (!(regObj instanceof Map<?, ?> reg)) continue;
            Object posObj = reg.get("Position");
            Object sizeObj = reg.get("Size");
            if (!(posObj instanceof Map<?, ?> pos) || !(sizeObj instanceof Map<?, ?> size)) {
                throw new IllegalArgumentException("Litematica region " + regionEntry.getKey() + " is missing Position or Size.");
            }
            int px = toIntRequired(pos.get("x"), "region Position.x");
            int py = toIntRequired(pos.get("y"), "region Position.y");
            int pz = toIntRequired(pos.get("z"), "region Position.z");
            int sx = toIntRequired(size.get("x"), "region Size.x");
            int sy = toIntRequired(size.get("y"), "region Size.y");
            int sz = toIntRequired(size.get("z"), "region Size.z");
            if (sx == 0 || sy == 0 || sz == 0 || sx == Integer.MIN_VALUE || sy == Integer.MIN_VALUE || sz == Integer.MIN_VALUE) {
                throw new IllegalArgumentException("Litematica region " + regionEntry.getKey() + " has invalid Size " + sx + "x" + sy + "x" + sz + ".");
            }
            long absSxLong = Math.abs((long) sx);
            long absSyLong = Math.abs((long) sy);
            long absSzLong = Math.abs((long) sz);
            long regionCells;
            try {
                regionCells = Math.multiplyExact(Math.multiplyExact(absSxLong, absSyLong), absSzLong);
                totalCells = Math.addExact(totalCells, regionCells);
            } catch (ArithmeticException overflow) {
                throw new IllegalArgumentException("Litematica region " + regionEntry.getKey() + " dimensions overflow.", overflow);
            }
            if (absSxLong > Integer.MAX_VALUE || absSyLong > Integer.MAX_VALUE || absSzLong > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Litematica region " + regionEntry.getKey() + " dimension exceeds integer bounds.");
            }
            int absSx = (int) absSxLong, absSy = (int) absSyLong, absSz = (int) absSzLong;
            if (regionCells > maxVolume || totalCells > maxVolume) {
                throw new IllegalArgumentException("Litematica volume " + totalCells + " exceeds construction.max-volume " + maxVolume + ".");
            }

            int endX = Math.addExact(px, sx < 0 ? sx + 1 : sx - 1);
            int endY = Math.addExact(py, sy < 0 ? sy + 1 : sy - 1);
            int endZ = Math.addExact(pz, sz < 0 ? sz + 1 : sz - 1);
            minX = Math.min(minX, Math.min(px, endX));
            minY = Math.min(minY, Math.min(py, endY));
            minZ = Math.min(minZ, Math.min(pz, endZ));
            maxX = Math.max(maxX, Math.max(px, endX));
            maxY = Math.max(maxY, Math.max(py, endY));
            maxZ = Math.max(maxZ, Math.max(pz, endZ));

            Object paletteObj = reg.get("BlockStatePalette");
            if (!(paletteObj instanceof List<?> paletteList) || paletteList.isEmpty()) {
                throw new IllegalArgumentException("Litematica region " + regionEntry.getKey() + " has no BlockStatePalette.");
            }
            String[] palette = new String[paletteList.size()];
            for (int i = 0; i < paletteList.size(); i++) {
                try {
                    palette[i] = nbtStateToString(paletteList.get(i));
                } catch (RuntimeException exPalette) {
                    throw new IllegalArgumentException("Litematica palette entry " + i + " in region " + regionEntry.getKey() + " failed: " + exPalette.getMessage(), exPalette);
                }
            }
            Object blockEntities = reg.containsKey("TileEntities") ? reg.get("TileEntities") : reg.get("BlockEntities");
            if (blockEntities instanceof List<?> entityList) blockEntityCount += entityList.size();
            Object blockStatesObj = reg.get("BlockStates");
            if (!(blockStatesObj instanceof long[] longs)) {
                throw new IllegalArgumentException("Litematica region " + regionEntry.getKey() + " has no BlockStates long array.");
            }
            int bits = Math.max(2, Integer.SIZE - Integer.numberOfLeadingZeros(Math.max(1, palette.length - 1)));
            long requiredLongs = ((regionCells * bits) + 63L) >>> 6;
            if (requiredLongs > longs.length) {
                throw new IllegalArgumentException("Litematica region " + regionEntry.getKey() + " BlockStates truncated: need " + requiredLongs + " longs, got " + longs.length + ".");
            }
            regions.add(new LitematicaRawRegion(String.valueOf(regionEntry.getKey()), px, py, pz,
                    sx < 0 ? -1 : 1, sy < 0 ? -1 : 1, sz < 0 ? -1 : 1,
                    absSx, absSy, absSz, bits, regionCells, palette, longs));
        }
        if (regions.isEmpty()) throw new IllegalArgumentException("Litematica file has no usable regions.");
        long boundX = (long) maxX - minX + 1L;
        long boundY = (long) maxY - minY + 1L;
        long boundZ = (long) maxZ - minZ + 1L;
        long unionVolume;
        try {
            unionVolume = Math.multiplyExact(Math.multiplyExact(boundX, boundY), boundZ);
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("Litematica multi-region bounds overflow.", overflow);
        }
        if (unionVolume > maxVolume) {
            throw new IllegalArgumentException("Litematica combined region bounds " + boundX + "x" + boundY + "x" + boundZ
                    + " (" + unionVolume + " cells) exceed construction.max-volume " + maxVolume + ".");
        }
        return new LitematicaRaw(regions, minX, minY, minZ, maxX, maxY, maxZ, blockEntityCount);
    }

    /** Map Bukkit blockstates in small main-thread batches to avoid a large palette freeze. */
    private void mapLitematicaPalettesIncrementally(LitematicaRaw raw, Player player, File file, Location base, int token) {
        BaseBlock[][] mapped = new BaseBlock[raw.regions.size()][];
        for (int r = 0; r < raw.regions.size(); r++) mapped[r] = new BaseBlock[raw.regions.get(r).palette.length];
        new BukkitRunnable() {
            private int regionIndex;
            private int paletteIndex;

            @Override
            public void run() {
                if (token != generation || !plugin.isEnabled()) {
                    cancel();
                    return;
                }
                if (!player.isOnline()) {
                    busy = false;
                    cancel();
                    return;
                }
                int budget = Math.max(16, Math.min(2048, plugin.getConfig().getInt("construction.palette-mappings-per-tick", 256)));
                try {
                    while (budget > 0 && regionIndex < raw.regions.size()) {
                        LitematicaRawRegion region = raw.regions.get(regionIndex);
                        if (paletteIndex >= region.palette.length) {
                            regionIndex++;
                            paletteIndex = 0;
                            continue;
                        }
                        String spec = region.palette[paletteIndex];
                        try {
                            BlockData data = Bukkit.createBlockData(spec);
                            mapped[regionIndex][paletteIndex] = BukkitAdapter.adapt(data).toBaseBlock();
                        } catch (RuntimeException ex) {
                            throw new IllegalArgumentException("Litematica palette entry " + paletteIndex + " in region " + region.name
                                    + " failed: unsupported 1.21.11 blockstate '" + spec + "'; cause="
                                    + ex.getClass().getSimpleName() + ": " + ex.getMessage(), ex);
                        }
                        paletteIndex++;
                        budget--;
                    }
                } catch (RuntimeException mappingError) {
                    cancel();
                    failLoad(player, file, token, mappingError);
                    return;
                }
                if (regionIndex < raw.regions.size()) return;
                cancel();
                if (raw.blockEntityCount > 0) {
                    plugin.getLogger().warning("Litematica file " + file.getName() + " contains "
                            + raw.blockEntityCount + " block-entity payload(s); built-in reader preserves block states only. Container/sign NBT may not transfer.");
                }
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        Clipboard clipboard = createLitematicaClipboard(raw, mapped);
                        queueBegin(player, file, base, clipboard, token);
                    } catch (Exception ex) {
                        failLoad(player, file, token, ex);
                    }
                });
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Clipboard assembly touches only WorldEdit value objects and runs async. */
    private Clipboard createLitematicaClipboard(LitematicaRaw raw, BaseBlock[][] palettes) {
        BlockVector3 min = BlockVector3.at(raw.minX, raw.minY, raw.minZ);
        BlockVector3 max = BlockVector3.at(raw.maxX, raw.maxY, raw.maxZ);
        BlockArrayClipboard clipboard = new BlockArrayClipboard(new CuboidRegion(min, max));
        for (int r = 0; r < raw.regions.size(); r++) {
            LitematicaRawRegion region = raw.regions.get(r);
            long mask = (1L << region.bits) - 1L;
            for (int idx = 0; idx < (int) region.cellCount; idx++) {
                int paletteIndex = region.decodedPaletteIndices != null
                        ? region.decodedPaletteIndices[idx]
                        : extractPaletteIndex(region.blockStates, idx, region.bits, mask);
                if (paletteIndex < 0 || paletteIndex >= palettes[r].length) {
                    throw new IllegalArgumentException("Litematica palette index " + paletteIndex + " out of range at local index " + idx + " in region " + region.name + ".");
                }
                int localX = idx % region.sizeX;
                int localZ = (idx / region.sizeX) % region.sizeZ;
                int localY = idx / (region.sizeX * region.sizeZ);
                int x = region.originX + localX * region.stepX;
                int z = region.originZ + localZ * region.stepZ;
                int y = region.originY + localY * region.stepY;
                clipboard.setBlock(BlockVector3.at(x, y, z), palettes[r][paletteIndex]);
            }
        }
        return clipboard;
    }

    private String nbtStateToString(Object obj) {
        if (!(obj instanceof Map<?, ?> map)) throw new IllegalArgumentException("Palette entry is not a compound.");
        Object nameObj = map.get("Name");
        if (!(nameObj instanceof String name) || name.isBlank()) throw new IllegalArgumentException("Palette entry has no block Name.");
        StringBuilder spec = new StringBuilder(name.toLowerCase(Locale.ROOT));
        Object propsObj = map.get("Properties");
        if (propsObj instanceof Map<?, ?> props && !props.isEmpty()) {
            spec.append('[');
            boolean first = true;
            for (Map.Entry<?, ?> entry : props.entrySet()) {
                if (!(entry.getKey() instanceof String key) || !(entry.getValue() instanceof String value)) {
                    throw new IllegalArgumentException("Blockstate Properties must contain string keys and values.");
                }
                if (!first) spec.append(',');
                first = false;
                spec.append(key).append('=').append(value);
            }
            spec.append(']');
        }
        return spec.toString();
    }

    private int extractPaletteIndex(long[] longs, int index, int bits, long mask) {
        long bitIndex = (long) index * bits;
        int longIndex = (int) (bitIndex >>> 6);
        if (longIndex >= longs.length) return 0;
        int startBit = (int) (bitIndex & 63L);
        long value = longs[longIndex] >>> startBit;
        if (startBit + bits > 64 && longIndex + 1 < longs.length) {
            value |= longs[longIndex + 1] << (64 - startBit);
        }
        return (int) (value & mask);
    }

    private int toIntRequired(Object value, String label) {
        if (!(value instanceof Number number)) throw new IllegalArgumentException("Missing or invalid " + label + ".");
        long n = number.longValue();
        if (n < Integer.MIN_VALUE || n > Integer.MAX_VALUE) throw new IllegalArgumentException(label + " outside integer range.");
        return (int) n;
    }

    private String readNbtString(DataInputStream in) throws Exception {
        int len = in.readUnsignedShort();
        byte[] buf = new byte[len];
        in.readFully(buf);
        return new String(buf, StandardCharsets.UTF_8);
    }

    private static final int MAX_NBT_DEPTH = 64;
    private static final int MAX_NBT_COLLECTION = 2_000_000;

    private Object readNbtPayload(DataInputStream in, int type, int depth) throws Exception {
        if (depth > MAX_NBT_DEPTH) throw new IllegalArgumentException("Litematica NBT nesting exceeds " + MAX_NBT_DEPTH + ".");
        return switch (type) {
            case 1 -> in.readByte();
            case 2 -> in.readShort();
            case 3 -> in.readInt();
            case 4 -> in.readLong();
            case 5 -> in.readFloat();
            case 6 -> in.readDouble();
            case 7 -> {
                int len = checkedNbtLength(in.readInt(), "byte array");
                byte[] arr = new byte[len];
                in.readFully(arr);
                yield arr;
            }
            case 8 -> readNbtString(in);
            case 9 -> {
                int elementType = in.readUnsignedByte();
                int len = checkedNbtLength(in.readInt(), "list");
                if (elementType > 12 || (elementType == 0 && len > 0))
                    throw new IllegalArgumentException("Invalid NBT list element tag type " + elementType + ".");
                List<Object> list = new ArrayList<>(len);
                for (int i = 0; i < len; i++) list.add(readNbtPayload(in, elementType, depth + 1));
                yield list;
            }
            case 10 -> {
                Map<String, Object> map = new LinkedHashMap<>();
                int entries = 0;
                while (true) {
                    int childType = in.readUnsignedByte();
                    if (childType == 0) break;
                    if (++entries > MAX_NBT_COLLECTION) throw new IllegalArgumentException("Litematica NBT compound contains too many entries.");
                    String key = readNbtString(in);
                    if (childType > 12) throw new IllegalArgumentException("Unknown Litematica NBT tag type " + childType + ".");
                    map.put(key, readNbtPayload(in, childType, depth + 1));
                }
                yield map;
            }
            case 11 -> {
                int len = checkedNbtLength(in.readInt(), "int array");
                int[] arr = new int[len];
                for (int i = 0; i < len; i++) arr[i] = in.readInt();
                yield arr;
            }
            case 12 -> {
                int len = checkedNbtLength(in.readInt(), "long array");
                long[] arr = new long[len];
                for (int i = 0; i < len; i++) arr[i] = in.readLong();
                yield arr;
            }
            default -> throw new IllegalArgumentException("Unknown Litematica NBT tag type " + type + ".");
        };
    }

    private int checkedNbtLength(int length, String kind) {
        if (length < 0 || length > MAX_NBT_COLLECTION) {
            throw new IllegalArgumentException("Litematica NBT " + kind + " length rejected: " + length + ".");
        }
        return length;
    }

    private static final class BoundedInputStream extends java.io.FilterInputStream {
        private long remaining;
        BoundedInputStream(InputStream input, long limit) { super(input); this.remaining = limit; }
        @Override public int read() throws java.io.IOException {
            if (remaining <= 0) {
                int extra = super.read();
                if (extra < 0) return -1;
                throw new java.io.IOException("Litematica decompressed NBT exceeds configured safety limit.");
            }
            int value = super.read();
            if (value >= 0) remaining--;
            return value;
        }
        @Override public int read(byte[] bytes, int offset, int length) throws java.io.IOException {
            if (length == 0) return 0;
            if (remaining <= 0) {
                int extra = super.read();
                if (extra < 0) return -1;
                throw new java.io.IOException("Litematica decompressed NBT exceeds configured safety limit.");
            }
            int read = super.read(bytes, offset, (int) Math.min(length, remaining));
            if (read > 0) remaining -= read;
            return read;
        }
    }

    private Clipboard readSchematicWithFallbacks(Path path) throws Exception {
        List<ClipboardFormat> candidates = new ArrayList<>();
        ClipboardFormat primary = ClipboardFormats.findByFile(path.toFile());
        if (primary != null) candidates.add(primary);
        for (ClipboardFormat fmt : ClipboardFormats.getAll()) {
            if (!candidates.contains(fmt)) candidates.add(fmt);
        }
        for (BuiltInClipboardFormat builtin : BuiltInClipboardFormat.values()) {
            if (!candidates.contains(builtin)) candidates.add(builtin);
        }

        Throwable lastError = null;
        for (ClipboardFormat format : candidates) {
            try (InputStream raw = Files.newInputStream(path);
                 BufferedInputStream input = new BufferedInputStream(raw);
                 ClipboardReader reader = format.getReader(input)) {
                Clipboard clip = reader.read();
                if (clip != null) return clip;
            } catch (Exception ex) {
                lastError = ex;
            }
        }
        if (lastError instanceof Exception e) throw e;
        throw new IllegalArgumentException("Unsupported or unreadable schematic format.");
    }
}
