package com.replaymod.replay.compat;

import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.Entity;
import org.junit.Test;
import sun.misc.Unsafe;
import java.lang.reflect.Field;
import static org.junit.Assert.*;

public class ReplayFirstPersonSeatTest {
    @Test public void cameraUsesTheSeatEyeWithoutChangingAimMountOrRecordedPositionsAfterThePass() throws Exception {
        EntityOtherPlayerMP player=allocate(EntityOtherPlayerMP.class),mount=allocate(EntityOtherPlayerMP.class);
        player.ridingEntity=mount; player.yOffset=.25f;
        player.posX=10; player.posY=80; player.posZ=20;
        player.prevPosX=9; player.prevPosY=79; player.prevPosZ=19;
        player.lastTickPosX=8; player.lastTickPosY=78; player.lastTickPosZ=18;
        player.rotationYaw=135; player.rotationPitch=-12;
        double[] original=positions(player);
        double[] eye=ReplayRiders.seatPosition(new double[]{100,200,300,45,35,70},1,2,3);
        ReplayRiders.View view=ReplayRiders.atEye(player,eye,70);
        assertEquals(eye[0],player.posX,0); assertEquals(eye[1],player.posY-player.yOffset+1.62f,1e-7);
        assertEquals(eye[2],player.posZ,0); assertEquals(player.posX,player.prevPosX,0); assertEquals(player.posY,player.lastTickPosY,0);
        assertEquals(70,view.roll,0); assertEquals(135,player.rotationYaw,0); assertEquals(-12,player.rotationPitch,0);
        assertSame(mount,player.ridingEntity);
        view.restore(); assertArrayEquals(original,positions(player),0); assertSame(mount,player.ridingEntity);
    }
    @Test public void onFootAndOrdinaryMountViewsRetainTheirNativePositions() throws Exception {
        EntityOtherPlayerMP player=allocate(EntityOtherPlayerMP.class); player.posY=80;
        assertNull(ReplayRiders.firstPerson(player,.5f));
        player.ridingEntity=allocate(EntityOtherPlayerMP.class);
        assertNull(ReplayRiders.firstPerson(player,.5f)); assertEquals(80,player.posY,0);
    }
    private static double[] positions(Entity e) { return new double[]{e.posX,e.posY,e.posZ,e.prevPosX,e.prevPosY,e.prevPosZ,e.lastTickPosX,e.lastTickPosY,e.lastTickPosZ}; }
    private static <T> T allocate(Class<T> type) throws Exception {
        Field f=Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true);
        return type.cast(((Unsafe)f.get(null)).allocateInstance(type));
    }
}
