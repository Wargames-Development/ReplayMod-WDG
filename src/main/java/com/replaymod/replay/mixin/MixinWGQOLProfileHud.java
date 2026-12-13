package com.replaymod.replay.mixin;

import com.replaymod.replay.ReplayModReplay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.wdg.wgqol.client.ProfileHud", remap = false)
public abstract class MixinWGQOLProfileHud {
    @Inject(method = "draw(Lnet/minecraft/client/Minecraft;II)V", at = @At("HEAD"),
            cancellable = true, remap = false, require = 0)
    private static void replayMod$hideProfileIndicator(CallbackInfo ci) {
        ReplayModReplay replay = ReplayModReplay.instance;
        if (replay != null && replay.getReplayHandler() != null) ci.cancel();
    }
}
