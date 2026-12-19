package com.replaymod.replay.mixin;

import com.replaymod.replay.compat.ReplayShaderClock;
import com.replaymod.replay.compat.DistantHorizonsReplay;
import com.replaymod.replay.compat.ReplayTerrainHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Angelica replaces vanilla updateRenderers and its force-loading flag entirely. */
@Pseudo
@Mixin(targets="org.embeddedt.embeddium.impl.render.terrain.SimpleWorldRenderer",remap=false)
public abstract class MixinAngelicaTerrain implements ReplayTerrainHandoff.Meshes {
    @Inject(method="setWorld(Ljava/lang/Object;)V",at=@At("RETURN"),require=0)
    private void replayMod$bindTerrain(Object world, CallbackInfo ci) {
        ReplayTerrainHandoff.reset();
        if (world != null && DistantHorizonsReplay.isActive()) ReplayTerrainHandoff.setRenderer(this);
    }

    @ModifyVariable(method="prepareFrame",at=@At("HEAD"),argsOnly=true,index=3,require=1)
    private boolean replayMod$finishTerrain(boolean immediate) {
        return immediate || ReplayShaderClock.export()!=null;
    }
}
