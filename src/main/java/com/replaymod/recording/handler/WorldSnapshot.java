package com.replaymod.recording.handler;

import com.replaymod.replay.compat.ForgeJoinDimension;
import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import cpw.mods.fml.relauncher.ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityTrackerEntry;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.chunk.Chunk;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Consumer;

/** Rebuild the opening state on the client thread without retaining pre-Start gameplay. */
final class WorldSnapshot {
    static void write(Minecraft mc, ServerHandshake handshake, Consumer<Packet> out, Logger logger) {
        WorldClient world = mc.theWorld;
        EntityPlayer player = mc.thePlayer;
        writeJoin(handshake, out, player.getEntityId(), world.provider.dimensionId,
                world.difficultySetting, world.getWorldInfo().getTerrainType());
        if (world.isRaining()) out.accept(new S2BPacketChangeGameState(1, 0));
        out.accept(new S03PacketTimeUpdate(world.getTotalWorldTime(), world.getWorldTime(), true));
        out.accept(new S08PacketPlayerPosLook(player.posX, player.posY, player.posZ,
                player.rotationYaw, player.rotationPitch, player.onGround));

        List<Chunk> chunks = ReflectionHelper.getPrivateValue(ChunkProviderClient.class,
                (ChunkProviderClient) world.getChunkProvider(), "chunkListing", "field_73237_c");
        for (Chunk chunk : chunks) {
            out.accept(new S21PacketChunkData(chunk, true, -1));
        }
        for (Object value : world.loadedTileEntityList) {
            try {
                Packet packet = ((TileEntity) value).getDescriptionPacket();
                if (packet != null) save(out, packet);
            } catch (RuntimeException e) {
                logger.debug("Skipping unavailable tile description", e);
            }
        }

        out.accept(new S0CPacketSpawnPlayer(player));
        Method spawn = ReflectionHelper.findMethod(EntityTrackerEntry.class, null, new String[]{"func_151260_c"});
        for (Object value : world.loadedEntityList) {
            Entity entity = (Entity) value;
            if (entity == player || entity.isDead) continue;
            try {
                // Vanilla's tracker only recognizes server-side player instances.
                Packet packet = entity instanceof EntityPlayer ? new S0CPacketSpawnPlayer((EntityPlayer) entity)
                        : (Packet) spawn.invoke(new EntityTrackerEntry(entity, 0, 1, false));
                save(out, packet);
                out.accept(new S1CPacketEntityMetadata(entity.getEntityId(), entity.getDataWatcher(), true));
            } catch (ReflectiveOperationException | RuntimeException e) {
                logger.debug("Could not recreate spawn for " + entity.getClass().getName(), e);
            }
        }
        for (Object value : world.loadedEntityList) {
            Entity entity = (Entity) value;
            if (entity.ridingEntity != null) out.accept(new S1BPacketEntityAttach(0, entity, entity.ridingEntity));
        }
    }

    static void writeJoin(ServerHandshake handshake, Consumer<Packet> out, int playerId, int dimension,
                          net.minecraft.world.EnumDifficulty difficulty, net.minecraft.world.WorldType terrain) {
        boolean extended = false;
        for (S3FPacketCustomPayload packet : handshake.packets()) {
            if (ForgeJoinDimension.read(packet) != null) {
                // Manual recording can start on a different planet than the original login.
                packet = ForgeJoinDimension.forSnapshot(packet, dimension);
                extended = true;
            }
            out.accept(packet);
        }
        // Without Forge's override, use a vanilla full-width respawn before any chunks arrive.
        boolean needsRespawn = !extended && dimension != (byte) dimension;
        out.accept(new S01PacketJoinGame(playerId, WorldSettings.GameType.ADVENTURE,
                false, needsRespawn ? 0 : dimension, difficulty, 0, terrain));
        if (needsRespawn) out.accept(new S07PacketRespawn(dimension, difficulty, terrain, WorldSettings.GameType.ADVENTURE));
    }

    private static void save(Consumer<Packet> out, Packet packet) {
        out.accept(packet instanceof FMLProxyPacket ? ((FMLProxyPacket) packet).toS3FPacket() : packet);
    }
}
