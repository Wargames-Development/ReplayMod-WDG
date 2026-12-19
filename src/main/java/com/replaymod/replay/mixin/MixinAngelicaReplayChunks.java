package com.replaymod.replay.mixin;

import com.replaymod.replay.compat.ReplayVehicleClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Render recorded edge chunks without waiting for eight neighbors that may never arrive. */
@Pseudo
@Mixin(targets="org.embeddedt.embeddium.impl.render.chunk.map.ChunkTrackerImpl", remap=false)
public abstract class MixinAngelicaReplayChunks {
    @Shadow private int requiredNeighborRadius;

    @Inject(method="<init>(I)V", at=@At("RETURN"), require=0)
    private void replayMod$allowEdgeChunks(int radius, CallbackInfo ci) {
        if (ReplayVehicleClock.active()) requiredNeighborRadius = 0;
    }

    @ModifyVariable(method="setRequiredNeighborRadius", at=@At("HEAD"), argsOnly=true, index=1, require=0)
    private int replayMod$keepEdgeChunks(int radius) {
        return ReplayVehicleClock.active() ? 0 : radius;
    }
}
