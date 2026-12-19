package com.replaymod.replay.compat;

import com.replaymod.replay.camera.CameraEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/** Shared, render-thread-only limit for the DH projection and terrain fade. */
public final class ReplayTerrainHandoff {
    public interface Meshes {
        boolean isSectionReady(int x, int y, int z);
    }

    interface Columns {
        boolean ready(int x, int z);
    }

    private static Meshes renderer;
    private static float radius;
    private static final float MIN_RADIUS = 0.5f;

    private ReplayTerrainHandoff() { }

    public static void setRenderer(Meshes meshes) {
        renderer = meshes;
    }

    public static void reset() {
        renderer = null;
        radius = 0;
    }

    /** One value per view, including the shadow pass and deferred water pass. */
    public static void beginFrame(Minecraft mc, float partial) {
        radius = 0;
        if (!DistantHorizonsReplay.isActive() || !(mc.thePlayer instanceof CameraEntity)
                || mc.theWorld == null || mc.renderViewEntity == null) return;
        if (DistantHorizonsReplay.recordedChunksOnly(mc.theWorld)) return;
        Entity view = mc.renderViewEntity;
        double x = view.lastTickPosX + (view.posX - view.lastTickPosX) * partial;
        double z = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * partial;
        if (ReplayShaderClock.export() == null) DistantHorizonsReplay.tickPreview(mc.theWorld.provider.dimensionId, x, z);
        IChunkProvider provider = mc.theWorld.getChunkProvider();
        Meshes meshes = renderer;
        radius = coverage(x, z, mc.gameSettings.renderDistanceChunks,
                (cx, cz) -> ready(provider.provideChunk(cx, cz), meshes));
    }

    static boolean ready(Chunk chunk, Meshes meshes) {
        // ChunkProviderClient.chunkExists always returns true in 1.7.10.
        if (chunk == null || chunk instanceof EmptyChunk) return false;
        if (meshes == null) return true;
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        for (int y = sections.length - 1; y >= 0; y--) {
            if (sections[y] != null && !sections[y].isEmpty())
                return meshes.isSectionReady(chunk.xPosition, y, chunk.zPosition);
        }
        // A genuine all-air column is recorded terrain, not a missing packet.
        return true;
    }

    /**
     * Find a conservative square of drawable terrain centered on the interpolated eye.
     * A missing corner counts too. Stop at the first incomplete ring, leaving an
     * overlap for mesh boundaries and for renderers that require adjacent columns.
     */
    static float coverage(double x, double z, int distance, Columns columns) {
        int cx = (int) Math.floor(x / 16), cz = (int) Math.floor(z / 16);
        int range = Math.min(32, Math.max(1, distance));
        if (!columns.ready(cx, cz)) return MIN_RADIUS;
        for (int r = 1; r <= range; r++) {
            // Measure to the actual missing face. Using distance to the nearest
            // arbitrary chunk edge makes the fade jump as the camera crosses a seam.
            double nearest = Double.POSITIVE_INFINITY;
            for (int i = -r; i <= r; i++) {
                if (!columns.ready(cx + i, cz - r)) nearest = Math.min(nearest, gap(x, z, cx + i, cz - r));
                if (!columns.ready(cx + i, cz + r)) nearest = Math.min(nearest, gap(x, z, cx + i, cz + r));
                if (Math.abs(i) < r) {
                    if (!columns.ready(cx - r, cz + i)) nearest = Math.min(nearest, gap(x, z, cx - r, cz + i));
                    if (!columns.ready(cx + r, cz + i)) nearest = Math.min(nearest, gap(x, z, cx + r, cz + i));
                }
            }
            if (Double.isFinite(nearest)) return Math.max(MIN_RADIUS, (float) (nearest - 16));
        }
        return Math.max(MIN_RADIUS, (range - 1) * 16);
    }

    private static double gap(double x, double z, int cx, int cz) {
        return Math.max(Math.abs(x - (cx * 16 + 8)), Math.abs(z - (cz * 16 + 8))) - 8;
    }

    /** Zero tells a shared shader program to use its original fade outside playback. */
    public static float radius() { return radius; }

    public static float nearPlane(float original) {
        return radius > 0 ? Math.min(original, radius * 0.5f) : original;
    }

    public static float terrainClip(float original) {
        // DH's stock shader reaches full opacity at 1.5 times uClipDistance.
        return radius > 0 ? Math.min(original, radius / 1.5f) : original;
    }
}
