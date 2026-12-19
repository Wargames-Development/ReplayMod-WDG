package com.replaymod.replay.mixin;

import com.replaymod.replay.compat.ReplayTerrainHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** DH and Iris both derive their LOD projection matrices from this distance. */
@Pseudo
@Mixin(targets="com.seibel.distanthorizons.core.util.RenderUtil", remap=false)
public abstract class MixinDhReplayProjection_DH {
    @Inject(method="getNearClipPlaneInBlocks()F", at=@At("RETURN"), cancellable=true, require=0)
    private static void replayMod$nearPlane(CallbackInfoReturnable<Float> ci) {
        if (ReplayTerrainHandoff.radius() > 0)
            ci.setReturnValue(ReplayTerrainHandoff.nearPlane(ci.getReturnValueF()));
    }
}
