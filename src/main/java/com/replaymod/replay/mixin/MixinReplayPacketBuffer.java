package com.replaymod.replay.mixin;

import com.replaymod.replay.ReplayModReplay;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PacketBuffer.class)
public class MixinReplayPacketBuffer {
    // Wait until vanilla has consumed the count, damage and NBT to keep the packet aligned.
    @Inject(method = "readItemStackFromBuffer", at = @At("RETURN"), cancellable = true)
    private void replayMod_emptyMissingStack(CallbackInfoReturnable<ItemStack> ci) {
        ItemStack stack = ci.getReturnValue();
        if (stack != null && stack.getItem() == null && ReplayModReplay.instance != null
                && ReplayModReplay.instance.getReplayHandler() != null) {
            ci.setReturnValue(null);
        }
    }
}
