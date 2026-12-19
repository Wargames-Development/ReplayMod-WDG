package com.replaymod.replay.compat;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.replaymod.recording.packet.PacketListener;
import com.replaymod.replaystudio.replay.ReplayFile;
import com.replaymod.replaystudio.replay.ReplayMetaData;
import net.minecraft.client.Minecraft;
import net.minecraft.world.World;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;

/** Optional DH API bridge. Replays read the real world's LOD cache without rebuilding it from replay chunks. */
public final class DistantHorizonsReplay {
    public static final String MANIFEST = "wdg/lod-sources.json";
    private static final Map<Integer, String> sources = new HashMap<>();
    private static Object injector, override;
    private static Class<?> saveInterface;
    private static boolean active;
    private static boolean wasReady;
    private static long stableSince, loadStarted, lastSignature = Long.MIN_VALUE;
    private static int cameraCellX = Integer.MIN_VALUE, cameraCellZ;
    private static int exportDimension, previewDimension;
    private static long lastPreviewTick;
    private static double lastPreviewX, lastPreviewZ;
    private static boolean previewTickWarning;
    private DistantHorizonsReplay() { }
    public static boolean available() {
        try { Class.forName("com.seibel.distanthorizons.api.DhApi", false, DistantHorizonsReplay.class.getClassLoader()); return true; }
        catch (ClassNotFoundException absent) { return false; }
    }
    private static Object worldProxy() throws ReflectiveOperationException { return Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed").getField("worldProxy").get(null); }
    private static Object call(Object object, String name, Class<?>[] types, Object... arguments) throws ReflectiveOperationException {
        return object.getClass().getMethod(name, types).invoke(object, arguments);
    }
    public static void record(PacketListener listener) {
        if (!available() || active) return;
        try {
            Object world = worldProxy(); if (world == null || !(Boolean) call(world, "worldLoaded", new Class<?>[0])) return;
            for (Object level : (Iterable<?>) call(world, "getAllLoadedLevelWrappers", new Class<?>[0])) {
                Object wrapped = call(level, "getWrappedMcObject", new Class<?>[0]);
                File folder = (File) call(level, "getDhSaveFolder", new Class<?>[0]);
                if (wrapped instanceof World && folder != null) {
                    listener.recordLodFolder(((World) wrapped).provider.dimensionId, folder);
                }
            }
        } catch (ReflectiveOperationException error) {
            com.replaymod.compat.ReplayModCompat.LOGGER.debug("DH replay cache discovery is not ready", error);
        }
    }
    public static Map<Integer, String> read(ReplayFile file) throws IOException {
        com.google.common.base.Optional<InputStream> saved = file.get(MANIFEST);
        if (!saved.isPresent()) return discover(file);
        try (Reader reader = new InputStreamReader(saved.get(), StandardCharsets.UTF_8)) {
            Map<Integer, String> result = new Gson().fromJson(reader, new TypeToken<Map<Integer, String>>() { }.getType());
            return result == null ? new HashMap<>() : new HashMap<>(result);
        } catch (RuntimeException invalid) { throw new IOException("Invalid LOD source mapping", invalid); }
    }
    private static Map<Integer, String> discover(ReplayFile file) throws IOException {
        Map<Integer, String> found = new HashMap<>();
        if (!available()) return found;
        File instance = Minecraft.getMinecraft().mcDataDir;
        ReplayMetaData metadata = file.getMetaData();
        if (metadata != null && metadata.isSingleplayer()) {
            // ReplayMod records the integrated server's save folder name in serverName.
            Map<Integer, File> caches = LodCacheFolders.matchSingleplayer(new File(instance, "saves"), metadata.getServerName());
            for (Map.Entry<Integer, File> cache : caches.entrySet()) {
                found.put(cache.getKey(), relativeFolder(cache.getValue()));
            }
            return found;
        }
        com.google.common.base.Optional<InputStream> packets = file.get("recording.tmcpr");
        if (!packets.isPresent()) return found;
        try (InputStream input = packets.get()) {
            Object registry = Class.forName("com.seibel.distanthorizons.core.network.messages.MessageRegistry").getField("INSTANCE").get(null);
            int id = (Integer) call(registry, "getMessageId", new Class<?>[]{Class.class}, Class.forName("com.seibel.distanthorizons.core.network.messages.base.LevelInitMessage"));
            String channel = (String) Class.forName("com.seibel.distanthorizons.common.AbstractPluginPacketSender").getField("WRAPPER_PACKET_RESOURCE").get(null);
            Map<Integer, Set<String>> identities = RecordedLodKeys.read(input, channel, id);
            File root = new File(instance, "Distant_Horizons_server_data");
            for (Map.Entry<Integer, File> match : LodCacheFolders.match(root, identities).entrySet()) {
                found.put(match.getKey(), relativeFolder(match.getValue()));
            }
        } catch (ReflectiveOperationException error) { com.replaymod.compat.ReplayModCompat.LOGGER.warn("Cannot discover recorded DH world keys; select a cache in Replay library", error); }
        return found;
    }
    public static String relativeFolder(File folder) throws IOException {
        return relativeFolder(Minecraft.getMinecraft().mcDataDir, folder);
    }
    public static String relativeFolder(File instance, File folder) throws IOException {
        Path root = instance.getCanonicalFile().toPath(), path = folder.getCanonicalFile().toPath();
        if (!path.startsWith(root.resolve("Distant_Horizons_server_data")) && !path.startsWith(root.resolve("saves"))) throw new IOException("Choose a Distant Horizons cache inside this Minecraft instance.");
        return root.relativize(path).toString();
    }
    public static File resolve(String relative) throws IOException {
        File folder = new File(Minecraft.getMinecraft().mcDataDir, relative).getCanonicalFile();
        relativeFolder(folder);
        if (!new File(folder, "DistantHorizons.sqlite").isFile()) throw new IOException("LOD cache was not found: " + folder);
        return folder;
    }
    public static synchronized void prepare(ReplayFile file) throws IOException {
        close();
        if (!available()) return;
        sources.putAll(read(file));
        for (String relative : sources.values()) resolve(relative);
        try {
            saveInterface = Class.forName("com.seibel.distanthorizons.api.interfaces.override.levelHandling.IDhApiSaveStructure");
            injector = Class.forName("com.seibel.distanthorizons.api.DhApi").getField("overrides").get(null);
            if (call(injector, "get", new Class<?>[]{Class.class}, saveInterface) != null) throw new IOException("Another mod already controls DH's terrain cache. Its override must be resolved before opening this replay with LODs.");
            override = Proxy.newProxyInstance(saveInterface.getClassLoader(), new Class<?>[]{saveInterface}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getPriority": return 10;
                    case "getDelayedSetupComplete": return true;
                    case "finishDelayedSetup": return null;
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy == args[0];
                    case "toString": return "ReplayMod LOD terrain source";
                    case "overrideFilePath":
                        if (!active) return null;
                        Object wrapped = call(args[1], "getWrappedMcObject", new Class<?>[0]);
                        if (!(wrapped instanceof World)) return null;
                        String relative = sources.get(((World) wrapped).provider.dimensionId);
                        return relative == null ? null : resolve(relative);
                    default: throw new UnsupportedOperationException(method.getName());
                }
            });
            active = true;
            Class<?> base = Class.forName("com.seibel.distanthorizons.api.interfaces.override.IDhApiOverrideable");
            call(injector, "bind", new Class<?>[]{Class.class, base}, saveInterface, override);
        } catch (ReflectiveOperationException error) { active = false; throw new IOException("Could not connect ReplayMod to the installed Distant Horizons API.", error); }
    }
    public static void protectTerrain() {
        if (!active) return;
        try { Object world = worldProxy(); if (world != null && (Boolean) call(world, "worldLoaded", new Class<?>[0])) call(world, "setReadOnly", new Class<?>[]{boolean.class}, true); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException("Could not enable read-only LOD terrain for replay playback.", error); }
    }
    public static boolean isActive() { return active; }
    public static boolean hasSource(int dimension) { return active && sources.containsKey(dimension); }
    // NTM generates empty chunks in Orbit. A station can be the only geometry,
    // so requiring a nonempty LOD mesh there can stall an export indefinitely.
    static boolean recordedChunksOnly(int dimension, String provider, boolean mapped) {
        return "com.hbm.dim.orbit.WorldProviderOrbit".equals(provider)
                || (dimension != 0 && !mapped && provider.startsWith("com.hbm.dim."));
    }
    static boolean recordedChunksOnly(World world) {
        int dimension = world.provider.dimensionId;
        return recordedChunksOnly(dimension, world.provider.getClass().getName(), hasSource(dimension));
    }
    public static void requireTerrain() {
        if (!available()) return;
        World world = Minecraft.getMinecraft().theWorld;
        if (!active || world == null || (!sources.containsKey(world.provider.dimensionId) && !recordedChunksOnly(world))) throw new IllegalStateException("Choose this recording's LOD terrain cache in Replay library before exporting. Distant Horizons is installed but the replay has no terrain source for this dimension.");
        protectTerrain();
    }
    public static void beginExport() { wasReady = false; cameraCellX = Integer.MIN_VALUE; lastSignature = Long.MIN_VALUE; stableSince = loadStarted = System.currentTimeMillis(); }
    static void tickPreview(int dimension, double x, double z) {
        long now = System.currentTimeMillis();
        // A seek or Fly to can cross a whole DH section between two frames.
        if (!active || (previewDimension == dimension && now - lastPreviewTick < 200 && Math.abs(lastPreviewX - x) < 64
                && Math.abs(lastPreviewZ - z) < 64)) return;
        previewDimension = dimension;
        lastPreviewTick = now;
        lastPreviewX = x;
        lastPreviewZ = z;
        try {
            Object world = Class.forName("com.seibel.distanthorizons.core.api.internal.SharedApi").getMethod("tryGetDhClientWorld").invoke(null);
            if (world == null) return;
            for (Object level : (Iterable<?>) call(world, "getAllLoadedLevels", new Class<?>[0])) {
                Object wrapper = call(level, "getLevelWrapper", new Class<?>[0]);
                if (call(wrapper, "getWrappedMcObject", new Class<?>[0]) == Minecraft.getMinecraft().theWorld) call(level.getClass().getField("clientside").get(level), "clientTick", new Class<?>[0]);
            }
        } catch (ReflectiveOperationException error) {
            if (!previewTickWarning) com.replaymod.compat.ReplayModCompat.LOGGER.warn("Could not tick the DH viewer independently of replay time", error);
            previewTickWarning = true;
        }
    }
    /** Tick the render tree even when replay time is frozen and Minecraft has no elapsed game ticks. */
    public static boolean renderReady() {
        if (!active) return true;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.theWorld == null || mc.renderViewEntity == null)
                throw new IllegalStateException("The replay world or camera is unavailable during export.");
            if (recordedChunksOnly(mc.theWorld)) {
                cameraCellX = Integer.MIN_VALUE;
                return true;
            }
            int dimension = mc.theWorld.provider.dimensionId;
            int cellX = (int) Math.floor(mc.renderViewEntity.posX / 16), cellZ = (int) Math.floor(mc.renderViewEntity.posZ / 16);
            long now = System.currentTimeMillis();
            boolean first = cameraCellX == Integer.MIN_VALUE;
            if (first || dimension != exportDimension || cellX != cameraCellX || cellZ != cameraCellZ) {
                exportDimension = dimension;
                wasReady = false;
                cameraCellX = cellX; cameraCellZ = cellZ; stableSince = loadStarted = now; lastSignature = Long.MIN_VALUE;
            }
            Object world = Class.forName("com.seibel.distanthorizons.core.api.internal.SharedApi").getMethod("tryGetDhClientWorld").invoke(null);
            if (world == null) throw new IllegalStateException("Distant Horizons has not loaded the replay world.");
            int loading = 0, ready = 0, sections = 0;
            boolean foundLevel = false;
            for (Object level : (Iterable<?>) call(world, "getAllLoadedLevels", new Class<?>[0])) {
                Object wrapper = call(level, "getLevelWrapper", new Class<?>[0]);
                if (call(wrapper, "getWrappedMcObject", new Class<?>[0]) != mc.theWorld) continue;
                foundLevel = true;
                Object module = level.getClass().getField("clientside").get(level);
                call(module, "clientTick", new Class<?>[0]);
                java.util.concurrent.atomic.AtomicReference<?> ref = (java.util.concurrent.atomic.AtomicReference<?>) module.getClass().getField("ClientRenderStateRef").get(module);
                Object state = ref.get();
                if (state == null) { loading++; continue; }
                Object tree = state.getClass().getField("quadtree").get(state);
                ArrayList<Object> nodes = new ArrayList<>(); call(tree, "populateListWithEnabledRenderSections", new Class<?>[]{ArrayList.class}, nodes);
                sections += nodes.size();
                for (Object node : nodes) {
                    if ((Boolean) call(node, "gpuUploadInProgress", new Class<?>[0])) loading++;
                    if ((Boolean) call(node, "gpuUploadComplete", new Class<?>[0])) ready++;
                }
            }
            long signature = ((long) ready << 32) | (sections & 0xFFFFFFFFL);
            if (signature != lastSignature || loading > 0) { stableSince = now; lastSignature = signature; }
            // Allow queued file reads to start before accepting an apparently idle renderer.
            boolean complete = foundLevel && ready > 0 && loading == 0 && now - stableSince >= 350 && now - loadStarted >= 1000;
            if (!complete && wasReady) loadStarted = now;
            wasReady = complete;
            if (!complete && now - loadStarted > 120000) throw new IllegalStateException("Distant Horizons LOD loading did not finish in two minutes. Check the chosen terrain cache and DH settings; export stopped before capturing incomplete terrain.");
            return complete;
        } catch (ReflectiveOperationException error) { throw new IllegalStateException("Cannot verify Distant Horizons LOD readiness for this installed version.", error); }
    }
    public static synchronized void close() {
        if (override != null && injector != null) {
            try { call(injector, "unbind", new Class<?>[]{Class.class, Class.forName("com.seibel.distanthorizons.api.interfaces.override.IDhApiOverrideable")}, saveInterface, override); }
            catch (ReflectiveOperationException error) { com.replaymod.compat.ReplayModCompat.LOGGER.warn("Could not release DH replay override", error); }
        }
        ReplayTerrainHandoff.reset();
        lastPreviewTick = 0;
        active = false; override = null; injector = null; sources.clear();
    }
}
