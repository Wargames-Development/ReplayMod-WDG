package com.replaymod.replay.mixin;

import com.replaymod.replay.compat.ReplayLodShader;
import com.replaymod.replay.compat.ReplayTerrainHandoff;
import org.lwjgl.opengl.GL20;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="net.coderbot.iris.compat.dh.IrisLodRenderProgram", remap=false)
public abstract class MixinAngelicaLodFade {
    @Shadow public abstract int tryGetUniformLocation2(CharSequence name);
    @Unique private Integer replayMod$radiusLocation;

    // Modify the expanded source before Iris transforms it. The shader pack on disk stays untouched.
    @ModifyArg(method="createProgram", index=5, require=0, at=@At(value="INVOKE",
            target="Lnet/coderbot/iris/pipeline/transform/TransformPatcher;patchDHTerrain(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lit/unimi/dsi/fastutil/objects/Object2ObjectMap;Z)Ljava/util/Map;"))
    private static String replayMod$adaptFade(String fragment) {
        return ReplayLodShader.adapt(fragment);
    }

    @Inject(method="fillUniformData", at=@At("RETURN"), require=0)
    private void replayMod$uploadRadius(CallbackInfo ci) {
        if (replayMod$radiusLocation == null)
            replayMod$radiusLocation = tryGetUniformLocation2(ReplayLodShader.RADIUS);
        if (replayMod$radiusLocation >= 0)
            GL20.glUniform1f(replayMod$radiusLocation, ReplayTerrainHandoff.radius());
    }
}
