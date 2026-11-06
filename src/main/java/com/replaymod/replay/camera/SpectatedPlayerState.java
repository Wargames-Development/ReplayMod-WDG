package com.replaymod.replay.camera;

import com.replaymod.replay.mixin.EntityPlayerAccessor;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

/** Refresh on render as well as tick: paused seeks and offline export do not tick the controller. */
public final class SpectatedPlayerState {
    private SpectatedPlayerState() { }
    public static void copy(CameraEntity camera,EntityPlayer player) {
        camera.inventory.copyInventory(player.inventory);
        camera.prevSwingProgress=player.prevSwingProgress; camera.swingProgress=player.swingProgress;
        camera.swingProgressInt=player.swingProgressInt; camera.isSwingInProgress=player.isSwingInProgress;
        // No observer mouse smoothing may lag behind the recorded aim.
        camera.prevRenderArmYaw=player.prevRotationYaw; camera.renderArmYaw=player.rotationYaw;
        camera.prevRenderArmPitch=player.prevRotationPitch; camera.renderArmPitch=player.rotationPitch;
        EntityPlayerAccessor from=(EntityPlayerAccessor)player,to=(EntityPlayerAccessor)camera;
        ItemStack use=from.getItemInUse();
        to.setItemInUse(use==null?null:use.copy()); to.setItemInUseCount(from.getItemInUseCount());
    }
}
