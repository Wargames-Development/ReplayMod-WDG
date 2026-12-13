package com.replaymod.replay.mixin;

import com.replaymod.replay.compat.ReplayAircraftExport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.forge17.actors.ActorTerrainVisibility", remap = false)
public abstract class MixinDhReplayAircraftVisibility {
    @Inject(method = "isKnown(DDDDDDD)Z", at = @At("RETURN"), cancellable = true, require = 0)
    private void replayMod$allowRecordedAircraftDepth(double cx, double cy, double cz, double x, double y,
            double z, double radius, CallbackInfoReturnable<Boolean> callback) {
        // The coverage check includes a conservative envelope around the body. At close
        // range the compositor can still depth-test the recorded model against the scene.
        if (!callback.getReturnValueZ() && ReplayAircraftExport.useNearAircraftDepth(cx, cy, cz, x, y, z)) {
            callback.setReturnValue(true);
        }
    }
}
