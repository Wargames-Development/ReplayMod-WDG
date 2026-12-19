package com.replaymod.replay;

import io.netty.channel.ChannelHandlerContext;
import org.junit.Test;
import sun.misc.Unsafe;
import java.io.EOFException;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class EditorSeekPacketSliceTest {
    @Test public void denseBurstsUseTheFullBudgetInBothDirectionsAndDrainInOrder() throws Exception {
        Sender sender=sender(15000);
        assertTrue(sender.sendPacketsTillSlice(149990,Long.MAX_VALUE,sender::drain));
        assertEquals(15000,sender.applied.size()); assertEquals(15000,sender.drained);
        assertTrue(sender.sendPacketsTillSlice(50000,Long.MAX_VALUE,sender::drain));
        assertEquals(1,sender.rewinds); assertEquals(20001,sender.drained);
        assertEquals(50000,sender.lastTimeStamp);
    }
    @Test public void exhaustedTimeBudgetYieldsAfterOnePacketAndResumesWithoutDuplication() throws Exception {
        Sender sender=sender(3);
        assertFalse(sender.sendPacketsTillSlice(20,0,sender::drain)); assertEquals(Arrays.asList(0),sender.applied);
        assertFalse(sender.sendPacketsTillSlice(20,0,sender::drain)); assertEquals(Arrays.asList(0,1),sender.applied);
        assertTrue(sender.sendPacketsTillSlice(20,Long.MAX_VALUE,sender::drain)); assertEquals(Arrays.asList(0,1,2),sender.applied);
    }
    @Test public void inclusiveTargetKeepsTheNextPacketForTheNextSeek() throws Exception {
        Sender sender=sender(4);
        assertTrue(sender.sendPacketsTillSlice(10,Long.MAX_VALUE,sender::drain)); assertEquals(Arrays.asList(0,1),sender.applied);
        assertTrue(sender.sendPacketsTillSlice(20,Long.MAX_VALUE,sender::drain)); assertEquals(Arrays.asList(0,1,2),sender.applied);
    }
    @Test public void backwardsTargetRestartsOnceThenResumesTheSameBoundedRead() throws Exception {
        Sender sender=sender(5);
        assertTrue(sender.sendPacketsTillSlice(30,Long.MAX_VALUE,sender::drain));
        assertTrue(sender.sendPacketsTillSlice(10,Long.MAX_VALUE,sender::drain));
        assertEquals(1,sender.rewinds); assertEquals(Arrays.asList(0,1,2,3,0,1),sender.applied);
        assertTrue(sender.sendPacketsTillSlice(20,Long.MAX_VALUE,sender::drain)); assertEquals(1,sender.rewinds);
    }
    @Test public void scrubbingToZeroFinishesInitialLoginWithoutRepeatedlyRewinding() throws Exception {
        Sender sender=sender(5); sender.hasWorldLoaded=false; sender.loadAfter=3;
        assertFalse(sender.sendPacketsTillSlice(0,0,sender::drain));
        assertFalse(sender.sendPacketsTillSlice(0,0,sender::drain));
        assertTrue(sender.sendPacketsTillSlice(0,Long.MAX_VALUE,sender::drain));
        assertEquals(Arrays.asList(0,1,2),sender.applied); assertEquals(0,sender.rewinds); assertEquals(0,sender.lastTimeStamp);
    }
    @Test public void draggingBackAcrossAPartiallyLoadedPlanetRestoresTheEarlierWorld() throws Exception {
        Sender sender = sender(6);
        sender.transferAt = 2;
        sender.loadAfter = 5;
        assertTrue(sender.sendPacketsTillSlice(10, Long.MAX_VALUE, sender::drain));
        assertFalse(sender.sendPacketsTillSlice(20, 0, sender::drain));
        assertFalse(sender.hasWorldLoaded);
        assertFalse(sender.sendPacketsTillSlice(20, 0, sender::drain));
        assertEquals(20, sender.lastTimeStamp);
        assertTrue(sender.sendPacketsTillSlice(10, Long.MAX_VALUE, sender::drain));
        assertEquals(1, sender.rewinds);
        assertTrue(sender.sendPacketsTillSlice(20, Long.MAX_VALUE, sender::drain));
        assertEquals(Arrays.asList(0,1,2,3,0,1,2,3,4), sender.applied);
        assertTrue(sender.hasWorldLoaded);
        assertEquals(20, sender.lastTimeStamp);
    }
    private static Sender sender(int count) throws Exception {
        Field field=Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
        Sender sender=(Sender)((Unsafe)field.get(null)).allocateInstance(Sender.class);
        sender.count=count; sender.applied=new ArrayList<>(); sender.hasWorldLoaded=true;
        sender.ctx=(ChannelHandlerContext)Proxy.newProxyInstance(ChannelHandlerContext.class.getClassLoader(),new Class<?>[]{ChannelHandlerContext.class},(proxy,method,args) -> null);
        return sender;
    }
    private static class Sender extends FullReplaySender {
        int count,index,rewinds,drained,loadAfter,transferAt; List<Integer> applied;
        private Sender() throws IOException { super(null,null,false); }
        @Override protected PacketData readEditorSeekPacket() throws IOException {
            if(index==count) throw new EOFException();
            int next=index++; return new PacketData(next*10,new byte[]{(byte)next});
        }
        @Override protected void rewindEditorSeek() { index=0; rewinds++; lastTimeStamp=0; nextPacket=null; }
        @Override public void channelRead(ChannelHandlerContext ctx,Object packet) {
            int number = ((byte[])packet)[0] & 255;
            applied.add(number);
            if (transferAt > 0 && number == 0) hasWorldLoaded = true;
            if (transferAt > 0 && number == transferAt) hasWorldLoaded = false;
            if (loadAfter > 0 && number + 1 >= loadAfter) hasWorldLoaded = true;
        }
        void drain() { drained++; assertEquals(applied.size(),drained); }
    }
}
