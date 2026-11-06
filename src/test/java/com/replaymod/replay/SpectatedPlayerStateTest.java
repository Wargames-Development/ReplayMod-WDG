package com.replaymod.replay;

import com.replaymod.replay.camera.CameraEntity;
import com.replaymod.replay.camera.SpectatedPlayerState;
import com.replaymod.replay.mixin.EntityPlayerAccessor;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.junit.Test;
import sun.misc.Unsafe;
import java.lang.reflect.Field;
import static org.junit.Assert.*;

public class SpectatedPlayerStateTest {
    @Test public void observerUsesTheSameEyePositionForCurrentPreviousAndLastTickCoordinates() throws Exception {
        Camera camera=allocate(Camera.class); Player player=allocate(Player.class);
        Field box=net.minecraft.entity.Entity.class.getDeclaredField("boundingBox"); box.setAccessible(true);
        box.set(camera,net.minecraft.util.AxisAlignedBB.getBoundingBox(0,0,0,1,1,1));
        player.posY=80; player.prevPosY=79; player.lastTickPosY=78; player.yOffset=.25f;
        camera.setCameraPosRot(player);
        assertEquals(80+1.62f-.25f,camera.posY,1e-5);
        assertEquals(1,camera.posY-camera.prevPosY,0); assertEquals(2,camera.posY-camera.lastTickPosY,0);
    }
    @Test public void pausedRenderCopiesCombatStateWithoutAliasingInventoryOrUseStack() throws Exception {
        Camera camera=allocate(Camera.class); Player player=allocate(Player.class);
        camera.inventory=new InventoryPlayer(camera); player.inventory=new InventoryPlayer(player);
        player.inventory.currentItem=2; ItemStack held=new ItemStack(new Item(),5,0); player.inventory.mainInventory[2]=held;
        player.using=held; player.useCount=19;
        player.prevSwingProgress=.2f; player.swingProgress=.7f; player.swingProgressInt=4; player.isSwingInProgress=true;
        player.prevRotationYaw=170; player.rotationYaw=185; player.prevRotationPitch=-10; player.rotationPitch=25;
        SpectatedPlayerState.copy(camera,player); // No world tick or controller update.
        assertEquals(2,camera.inventory.currentItem); assertNotSame(held,camera.inventory.getCurrentItem());
        assertNotSame(held,camera.using); assertEquals(19,camera.useCount);
        assertEquals(.2f,camera.prevSwingProgress,0); assertEquals(.7f,camera.swingProgress,0);
        assertEquals(4,camera.swingProgressInt); assertTrue(camera.isSwingInProgress);
        assertEquals(170,camera.prevRenderArmYaw,0); assertEquals(185,camera.renderArmYaw,0);
        assertEquals(-10,camera.prevRenderArmPitch,0); assertEquals(25,camera.renderArmPitch,0);
        camera.using.stackSize=1; camera.inventory.getCurrentItem().stackSize=2; assertEquals(5,held.stackSize);
        player.using=null; player.useCount=0; player.inventory.mainInventory[2]=null;
        player.isSwingInProgress=false; player.swingProgress=0;
        SpectatedPlayerState.copy(camera,player);
        assertNull(camera.using); assertEquals(0,camera.useCount); assertNull(camera.inventory.getCurrentItem());
        assertFalse(camera.isSwingInProgress); assertEquals(0,camera.swingProgress,0);
    }
    private static class Camera extends CameraEntity implements EntityPlayerAccessor {
        ItemStack using; int useCount;
        Camera() { super(null,null,null,null,null); }
        @Override public ItemStack getItemInUse() { return using; }
        @Override public int getItemInUseCount() { return useCount; }
        @Override public void setItemInUse(ItemStack item) { using=item; }
        @Override public void setItemInUseCount(int count) { useCount=count; }
    }
    private static class Player extends EntityOtherPlayerMP implements EntityPlayerAccessor {
        ItemStack using; int useCount;
        Player() { super(null,null); }
        @Override public ItemStack getItemInUse() { return using; }
        @Override public int getItemInUseCount() { return useCount; }
        @Override public void setItemInUse(ItemStack item) { using=item; }
        @Override public void setItemInUseCount(int count) { useCount=count; }
    }
    private static <T> T allocate(Class<T> type) throws Exception {
        Field f=Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true);
        return type.cast(((Unsafe)f.get(null)).allocateInstance(type));
    }
}
