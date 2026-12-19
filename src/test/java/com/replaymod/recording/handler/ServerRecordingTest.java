package com.replaymod.recording.handler;

import com.replaymod.core.utils.Restrictions;
import com.replaymod.recording.Setting;
import com.replaymod.replay.compat.ForgeJoinDimension;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S01PacketJoinGame;
import net.minecraft.network.play.server.S3FPacketCustomPayload;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.WorldType;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class ServerRecordingTest {
    @Test public void startingAgainOnAnotherPlanetRewritesOnlyTheSnapshotHello() {
        ServerHandshake handshake = new ServerHandshake();
        EmbeddedChannel channel = new EmbeddedChannel(handshake);
        // ServerHello with an extension after the dimension, as used by WDG.
        byte[] hello = ByteBuffer.allocate(10).put((byte) 0).put((byte) 2).putInt(413015).putInt(0x45465250).array();
        channel.writeInbound(new S3FPacketCustomPayload("FML|HS", hello));
        channel.readInbound();
        for (int id : new int[]{413023, 413016, 0, -1, -70000}) {
            List<Packet> packets = new ArrayList<>();
            WorldSnapshot.writeJoin(handshake, packets::add, 12, id, EnumDifficulty.NORMAL, WorldType.DEFAULT);
            assertEquals(2, packets.size());
            S3FPacketCustomPayload copy = (S3FPacketCustomPayload) packets.get(0);
            assertEquals(Integer.valueOf(id), ForgeJoinDimension.read(copy));
            assertEquals(0x45465250, ByteBuffer.wrap(copy.func_149168_d()).getInt(6));
            assertEquals(id, ((S01PacketJoinGame) packets.get(1)).func_149194_f());
            assertEquals(Integer.valueOf(413015), ForgeJoinDimension.read(handshake.packets().get(0)));
        }
        channel.finish();
    }

    @Test public void missingHelloUsesFullWidthRespawnBeforeTerrain() {
        List<Packet> packets = new ArrayList<>();
        WorldSnapshot.writeJoin(new ServerHandshake(), packets::add, 8, 413023, EnumDifficulty.NORMAL, WorldType.DEFAULT);
        assertEquals(0, ((S01PacketJoinGame) packets.get(0)).func_149194_f());
        assertEquals(413023, ((S07PacketRespawn) packets.get(1)).func_149082_c());
    }

    @Test
    public void joiningRequiresAnExplicitOptInEvenWithLegacyDefaults() {
        assertNotEquals("recordServer", Setting.RECORD_SERVER.getKey());
        assertFalse(Setting.RECORD_SERVER.getDefault());
        assertFalse(Setting.shouldAutoStart(Setting.RECORD_SERVER.getDefault(), true, null));
        assertFalse(Setting.shouldAutoStart(false, true, true));
        assertFalse(Setting.shouldAutoStart(true, false, null));
        assertFalse(Setting.shouldAutoStart(true, true, false));
        assertTrue(Setting.shouldAutoStart(true, true, null));
        assertTrue(Setting.shouldAutoStart(true, false, true));
    }

    @Test
    public void idleConnectionOnlyRetainsNegotiationAndReplayRules() {
        ServerHandshake handshake = new ServerHandshake();
        EmbeddedChannel channel = new EmbeddedChannel(handshake);
        byte[] data = { 1 };
        for (Packet packet : new Packet[] {
                new S3FPacketCustomPayload("REGISTER", data),
                new S3FPacketCustomPayload("FML|HS", data),
                new S01PacketJoinGame(),
                new S3FPacketCustomPayload("gameplay", data),
                new S3FPacketCustomPayload("FML|HS", data),
                new S3FPacketCustomPayload(Restrictions.PLUGIN_CHANNEL, data)
        }) {
            channel.writeInbound(packet);
            assertSame(packet, channel.readInbound());
        }
        data[0] = 2;
        assertEquals(3, handshake.packets().size());
        assertEquals("REGISTER", handshake.packets().get(0).func_149169_c());
        assertEquals("FML|HS", handshake.packets().get(1).func_149169_c());
        assertEquals(1, handshake.packets().get(1).func_149168_d()[0]);
        assertEquals(Restrictions.PLUGIN_CHANNEL, handshake.packets().get(2).func_149169_c());
        channel.finish();
    }
}
