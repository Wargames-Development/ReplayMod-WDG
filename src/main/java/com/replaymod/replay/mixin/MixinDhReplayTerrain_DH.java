package com.replaymod.replay.mixin;

import com.replaymod.replay.compat.ReplayTerrainHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

/** Limit the final stock DH fade uniform, after the extra 16 blocks added by DH. */
@Pseudo
@Mixin(targets="com.seibel.distanthorizons.common.render.openGl.terrain.GlDhTerrainShaderProgram", remap=false)
public abstract class MixinDhReplayTerrain_DH {
    @ModifyArg(method="fillUniformData", index=1, require=0,
            slice=@Slice(from=@At(value="FIELD", target="Lcom/seibel/distanthorizons/common/render/openGl/terrain/GlDhTerrainShaderProgram;uClipDistance:I")),
            at=@At(value="INVOKE", target="Lcom/seibel/distanthorizons/common/render/openGl/terrain/GlDhTerrainShaderProgram;setUniform(IF)V"))
    private float replayMod$terrainClip(float distance) {
        return ReplayTerrainHandoff.terrainClip(distance);
    }
}
