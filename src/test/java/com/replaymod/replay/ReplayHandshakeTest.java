package com.replaymod.replay;

import cpw.mods.fml.client.FMLClientHandler;
import cpw.mods.fml.common.network.handshake.NetworkDispatcher;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.S01PacketJoinGame;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S3FPacketCustomPayload;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.WorldSettings.GameType;
import net.minecraft.world.WorldType;
import io.netty.buffer.Unpooled;
import org.junit.Test;
import sun.misc.Unsafe;
import java.io.EOFException;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import static org.junit.Assert.*;

public class ReplayHandshakeTest {
    @Test public void legacySnapshotCorrectsBothForgeWorldAndCameraAfterLeavingMun() throws Exception {
        FullReplaySender sender = allocate(FullReplaySender.class);
        EmbeddedChannel channel = new EmbeddedChannel(sender);
        TestDispatcher dispatcher = allocate(TestDispatcher.class);
        channel.attr(NetworkDispatcher.FML_DISPATCHER).set(dispatcher);
        try {
            assertJoin(sender, dispatcher, 413015, 0, GameType.ADVENTURE, 0, 0);
            assertJoin(sender, dispatcher, 413015, -1, GameType.ADVENTURE, 0, -1);
            assertJoin(sender, dispatcher, 413015, 1, GameType.ADVENTURE, 0, 1);
            assertJoin(sender, dispatcher, 413015, (byte)413015, GameType.ADVENTURE, 0, 413015);
            assertJoin(sender, dispatcher, 256, 0, GameType.ADVENTURE, 0, 256);
            assertJoin(sender, dispatcher, 413015, 0, GameType.SURVIVAL, 0, 413015);
            assertJoin(sender, dispatcher, 413015, 0, GameType.ADVENTURE, 20, 413015);
        } finally {
            channel.finish();
        }
    }

    // The real setter initializes Forge's launch-time logger, unavailable in headless tests.
    private static class TestDispatcher extends NetworkDispatcher {
        int override;
        TestDispatcher() { super(null); }
        @Override public void setOverrideDimension(int dimension) { override = dimension; }
    }

    private void assertJoin(FullReplaySender sender, TestDispatcher dispatcher, int login, int dimension,
                            GameType mode, int slots, int expected) throws Exception {
        byte[] hello = java.nio.ByteBuffer.allocate(10).put((byte)0).put((byte)2).putInt(login).putInt(0x45465250).array();
        sender.processPacket(new S3FPacketCustomPayload("FML|HS", hello));
        dispatcher.setOverrideDimension(login);
        S01PacketJoinGame join = new S01PacketJoinGame(50, mode, false, dimension, EnumDifficulty.PEACEFUL, slots, WorldType.DEFAULT);
        S01PacketJoinGame camera = (S01PacketJoinGame) sender.processPacket(join);
        assertEquals(expected, camera.func_149194_f());
        assertEquals(expected, dispatcher.override);
    }

    @Test public void cameraGetsTheFullForgeDimensionAndWaitsOnlyForRealTransfers() throws Exception {
        FullReplaySender sender = allocate(FullReplaySender.class);
        for (int id : new int[]{413015, 413016, 413023, -70000, 0, -1}) {
            byte[] hello = java.nio.ByteBuffer.allocate(6).put((byte)0).put((byte)2).putInt(id).array();
            sender.processPacket(new S3FPacketCustomPayload("FML|HS", hello));
            PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
            try {
                new S01PacketJoinGame(17, GameType.SURVIVAL, false, id, EnumDifficulty.NORMAL, 3, WorldType.DEFAULT)
                        .writePacketData(buffer);
                S01PacketJoinGame wire = new S01PacketJoinGame();
                wire.readPacketData(buffer);
                assertEquals((byte)id, wire.func_149194_f());
                S01PacketJoinGame camera = (S01PacketJoinGame) sender.processPacket(wire);
                assertEquals(id, camera.func_149194_f());
                assertEquals(GameType.ADVENTURE, camera.func_149198_e());
                assertTrue(camera.func_149197_c() < 0);
            } finally { buffer.release(); }
            sender.hasWorldLoaded = true;
            sender.processPacket(new S07PacketRespawn(id, EnumDifficulty.NORMAL, WorldType.DEFAULT, GameType.SURVIVAL));
            assertTrue(sender.hasWorldLoaded);
            S07PacketRespawn next = (S07PacketRespawn) sender.processPacket(
                    new S07PacketRespawn(413025, EnumDifficulty.NORMAL, WorldType.DEFAULT, GameType.SURVIVAL));
            assertFalse(sender.hasWorldLoaded);
            assertEquals(413025, next.func_149082_c());
            assertTrue(sender.allowMovement);
            S01PacketJoinGame fresh = new S01PacketJoinGame(17, GameType.SURVIVAL, false, -1, EnumDifficulty.NORMAL, 3, WorldType.DEFAULT);
            assertEquals(-1, ((S01PacketJoinGame) sender.processPacket(fresh)).func_149194_f());
        }
    }

    @Test(timeout=2000) public void synchronousRestartAppliesQueuedJoinGameBeforeForgeRegistrationWaits() throws Exception {
        CountDownLatch playClient=new CountDownLatch(1);
        FMLClientHandler forge=allocate(FMLClientHandler.class); set(forge,FMLClientHandler.class,"playClientBlock",playClient);
        ReplayHandler replay=allocate(ReplayHandler.class); Network network=allocate(Network.class);
        network.login=playClient::countDown; set(replay,ReplayHandler.class,"editorNetwork",network);
        Sender sender=allocate(Sender.class); sender.network=network; sender.forge=forge; sender.latch=playClient;
        set(sender,FullReplaySender.class,"replayHandler",replay); set(sender,FullReplaySender.class,"replaySpeed",1d);
        sender.ctx=(ChannelHandlerContext)Proxy.newProxyInstance(ChannelHandlerContext.class.getClassLoader(),new Class<?>[]{ChannelHandlerContext.class},(proxy,method,args)->null);
        sender.sendPacketsTill(100);
        assertEquals(2,sender.applied); assertEquals(2,network.drains); assertTrue(sender.registered);
        assertEquals(100,sender.currentTimeStamp());
    }
    private static class Network extends NetworkManager {
        Runnable login; boolean queued; int drains;
        Network() { super(true); }
        @Override public void processReceivedPackets() { drains++; if(queued) { queued=false; login.run(); } }
    }
    private static class Sender extends FullReplaySender {
        int read,applied; boolean registered; Network network; FMLClientHandler forge; CountDownLatch latch;
        Sender() throws IOException { super(null,null,false); }
        @Override protected PacketData readEditorSeekPacket() throws IOException {
            if(read==2) throw new EOFException(); return new PacketData(++read*10,new byte[]{(byte)read});
        }
        @Override public void channelRead(ChannelHandlerContext ctx,Object packet) {
            applied++;
            if(applied==1) network.queued=true;
            else {
                assertEquals("Queued JoinGame must run before REGISTER waits on the same thread",0,latch.getCount());
                forge.waitForPlayClient(); registered=true;
            }
        }
    }
    private static <T> T allocate(Class<T> type) throws Exception { Field f=Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true); return type.cast(((Unsafe)f.get(null)).allocateInstance(type)); }
    private static void set(Object object,Class<?> owner,String name,Object value) throws Exception { Field f=owner.getDeclaredField(name); f.setAccessible(true); f.set(object,value); }
}
