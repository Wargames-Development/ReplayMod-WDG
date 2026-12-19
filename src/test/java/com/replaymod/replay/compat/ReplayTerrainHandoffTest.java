package com.replaymod.replay.compat;

import com.replaymod.core.ReplayModLateMixins;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import static com.replaymod.replay.compat.ReplayTerrainHandoff.coverage;
import static org.junit.Assert.*;

public class ReplayTerrainHandoffTest {
    @Test public void orbitalVoidNeedsNoLodMeshAndPlanetsUseTheirOwnCacheWhenAvailable() {
        assertTrue(DistantHorizonsReplay.recordedChunksOnly(413023, "com.hbm.dim.orbit.WorldProviderOrbit", true));
        assertTrue(DistantHorizonsReplay.recordedChunksOnly(-400, "com.hbm.dim.duna.WorldProviderDuna", false));
        assertFalse(DistantHorizonsReplay.recordedChunksOnly(413015, "com.hbm.dim.moon.WorldProviderMoon", true));
        assertFalse(DistantHorizonsReplay.recordedChunksOnly(0, "com.hbm.dim.WorldProviderEarth", false));
        assertFalse(DistantHorizonsReplay.recordedChunksOnly(-1, "net.minecraft.world.WorldProviderHell", false));
    }

    @Test public void recordedSquareFadesToLodsBeforeCameraLeavesIt() {
        ReplayTerrainHandoff.Columns recorded = (x,z) -> x >= 208 && x <= 228 && z >= 118 && z <= 138;
        assertEquals(112, coverage(218 * 16, 128 * 16, 8, recorded), 0);
        // Approach the north edge, cross the edge chunk, then fly beyond all packets.
        for (double z = 124 * 16; z >= 102 * 16; z -= 0.25) {
            assertEquals(Math.max(0.5, z - 119 * 16), coverage(214 * 16, z, 8, recorded), 1e-5);
        }
    }

    @Test public void missingInteriorColumnAndDiagonalAreDetectedAcrossNegativeSeams() {
        ReplayTerrainHandoff.Columns hole = (x,z) -> x != -4 || z != -4;
        assertEquals(0.5, coverage(-48.1, -48.1, 8, hole), 0);
        assertEquals(24, coverage(-8, -8, 8, hole), 0);
        assertEquals(32.1, coverage(0.1, -8, 8, hole), 1e-4);
        assertEquals(31.9, coverage(-0.1, -8, 8, hole), 1e-4);
        assertEquals(112, coverage(-8, -8, 8, (x,z) -> true), 0);
    }

    @Test public void unloadedPlaceholderAndPendingSurfaceCannotClaimNativeCoverage() {
        assertFalse(ReplayTerrainHandoff.ready(new EmptyChunk(null, 0, 0), null));
        Chunk chunk = new Chunk(null, 3, -4);
        assertTrue(ReplayTerrainHandoff.ready(chunk, (x,y,z) -> false));
        chunk.getBlockStorageArray()[7] = new ExtendedBlockStorage(112, true) {
            @Override public boolean isEmpty() { return false; }
        };
        assertFalse(ReplayTerrainHandoff.ready(chunk, (x,y,z) -> false));
        assertTrue(ReplayTerrainHandoff.ready(chunk, (x,y,z) -> x == 3 && y == 7 && z == -4));
    }

    @Test public void nearAndFadeUseOneBoundAndResetForNormalGameplay() throws Exception {
        java.lang.reflect.Field radius = ReplayTerrainHandoff.class.getDeclaredField("radius");
        radius.setAccessible(true);
        try {
            for (float limit : new float[]{0.5f, 4, 17, 64, 112}) {
                radius.setFloat(null, limit);
                assertTrue(ReplayTerrainHandoff.nearPlane(15) <= limit * 0.5f);
                assertTrue(ReplayTerrainHandoff.terrainClip(77) * 1.5f <= limit + 1e-5);
                assertEquals(0.1, ReplayTerrainHandoff.nearPlane(0.1f), 1e-5);
            }
        } finally {
            ReplayTerrainHandoff.reset();
        }
        assertEquals(0, ReplayTerrainHandoff.radius(), 0);
        assertEquals(15, ReplayTerrainHandoff.nearPlane(15), 0);
        assertEquals(77, ReplayTerrainHandoff.terrainClip(77), 0);
    }

    @Test public void shaderHookNeedsBothMods() {
        List<String> both = ReplayModLateMixins.clientMixins(new HashSet<>(Arrays.asList("angelica","distanthorizons")));
        assertTrue(both.contains("MixinAngelicaLodFade"));
        assertTrue(both.contains("MixinAngelicaReplayChunks"));
        for (String mod : new String[]{"angelica", "distanthorizons"})
            assertFalse(ReplayModLateMixins.clientMixins(Collections.singleton(mod)).contains("MixinAngelicaLodFade"));
    }
}
