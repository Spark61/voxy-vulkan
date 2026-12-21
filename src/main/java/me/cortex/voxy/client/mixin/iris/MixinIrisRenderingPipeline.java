package me.cortex.voxy.client.mixin.iris;

import me.cortex.voxy.client.core.IVoxyRenderSystemHolder;
import me.cortex.voxy.client.core.util.IrisUtil;
import me.cortex.voxy.client.iris.IGetIrisVoxyPipelineData;
import me.cortex.voxy.client.iris.IGetVoxyPatchData;
import me.cortex.voxy.client.iris.IrisShaderPatch;
import me.cortex.voxy.client.iris.IrisVoxyRenderPipelineData;
//? if MC_26_3
import me.cortex.voxy.client.core.VoxyTerrainRendering;
import me.cortex.voxy.client.core.backend.VoxyGraphicsBackend;
import me.cortex.voxy.common.Logger;
import net.irisshaders.iris.gl.texture.PixelFormat;
import net.irisshaders.iris.gl.texture.ShaderDataType;
import net.minecraft.client.Minecraft;
//? endif
import net.irisshaders.iris.gl.buffer.ShaderStorageBufferHolder;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = IrisRenderingPipeline.class, remap = false)
public class MixinIrisRenderingPipeline implements IGetVoxyPatchData, IGetIrisVoxyPipelineData {
    @Shadow @Final private CustomUniforms customUniforms;
    @Shadow private ShaderStorageBufferHolder shaderStorageBufferHolder;
    @Unique IrisShaderPatch patchData;
    @Unique
    IrisVoxyRenderPipelineData pipeline;

    //? if MC_26_3
    @Unique
    private boolean voxy$loggedVulkanColorTarget;

    @Inject(method = "beginTranslucents", at = @At("HEAD"))
    private void voxy$renderNativeVulkanBeforeDeferred(CallbackInfo ci) {
        if (!VoxyGraphicsBackend.usesNativeVulkanRenderer()) return;

        var iris = (IrisRenderingPipeline) (Object) this;
        var targets = ((IrisRenderingPipelineAccessor) iris).getRenderTargets();
        var sceneColor = targets.get(0);
        var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (sceneColor == null || sceneColor.getWidth() != main.width || sceneColor.getHeight() != main.height) return;

        var format = sceneColor.getInternalFormat();
        if (format.getShaderDataType() != ShaderDataType.FLOAT
                || (format.getPixelFormat() != PixelFormat.RGB && format.getPixelFormat() != PixelFormat.RGBA)) return;

        // Iris has closed the opaque terrain pass. Its deferred passes will read colortex0
        // and depthtex0 together, so both need the LODs before the depth snapshot.
        var color = sceneColor.getTextureView(iris.getFlippedAfterPrepare().contains(0), false);
        if (VoxyTerrainRendering.renderIrisOpaque(color, targets.getDepthTextureView(0), main.width, main.height)
                && !this.voxy$loggedVulkanColorTarget) {
            this.voxy$loggedVulkanColorTarget = true;
            Logger.info("Voxy Vulkan LODs composited into Iris colortex0 before deferred rendering");
        }
    }
    //? endif

    @Inject(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/pipeline/transform/ShaderPrinter;resetPrintState()V", shift = At.Shift.AFTER))
    private void voxy$injectPatchDataStore(ProgramSet programSet, CallbackInfo ci) {
        if (IrisUtil.SHADER_SUPPORT) {
            this.patchData = ((IGetVoxyPatchData) programSet).voxy$getPatchData();
        }
    }

    //? if MC_26_3
    @Inject(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/pipeline/IrisRenderingPipeline;createSetupComputes([Lnet/irisshaders/iris/shaderpack/programs/ComputeSource;Lnet/irisshaders/iris/shaderpack/programs/ProgramSet;Lnet/irisshaders/iris/shaderpack/texture/TextureStage;)[Lnet/irisshaders/iris/pipeline/programs/ComputeProgram;"))
    //? else
    @Inject(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/pipeline/IrisRenderingPipeline;createSetupComputes([Lnet/irisshaders/iris/shaderpack/programs/ComputeSource;Lnet/irisshaders/iris/shaderpack/programs/ProgramSet;Lnet/irisshaders/iris/shaderpack/texture/TextureStage;)[Lnet/irisshaders/iris/gl/program/ComputeProgram;"))
    //? endif
    private void voxy$injectPipeline(ProgramSet programSet, CallbackInfo ci) {
        if (this.patchData != null) {
            this.pipeline = IrisVoxyRenderPipelineData.buildPipeline((IrisRenderingPipeline)(Object)this, this.patchData, this.customUniforms, this.shaderStorageBufferHolder);
        }
    }

    //? if MC_26_3
    @Inject(method = "beginLevelRendering", at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/uniforms/custom/CustomUniforms;update()V", shift = At.Shift.BEFORE), remap = false)
    //? else
    @Inject(method = "beginLevelRendering", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/opengl/GlStateManager;_activeTexture(I)V"))
    //? endif
    private void voxy$injectViewportSetup(CallbackInfo ci) {
        if (IrisUtil.CAPTURED_VIEWPORT_PARAMETERS != null) {
            var renderer = IVoxyRenderSystemHolder.getNullable();
            if (renderer != null) {
                IrisUtil.CAPTURED_VIEWPORT_PARAMETERS.apply(renderer);
                IrisUtil.CAPTURED_VIEWPORT_PARAMETERS = null;
                IrisUtil.USED_IRIS_VIEWPORT = true;
            }
        }
    }

    @Override
    public IrisShaderPatch voxy$getPatchData() {
        return this.patchData;
    }

    @Override
    public IrisVoxyRenderPipelineData voxy$getPipelineData() {
        return this.pipeline;
    }
}
