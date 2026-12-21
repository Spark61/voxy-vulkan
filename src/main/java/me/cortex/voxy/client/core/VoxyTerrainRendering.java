//? if MC_26_3
package me.cortex.voxy.client.core;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import me.cortex.voxy.client.core.backend.VoxyGraphicsBackend;
import me.cortex.voxy.client.core.backend.blaze3d.VoxyBlaze3DProbeRenderer;
import me.cortex.voxy.client.core.util.IrisUtil;
import me.cortex.voxy.client.core.vk.MinecraftVkHost;
import me.cortex.voxy.client.core.vk.MinecraftVkHostAdapter;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.viewport.CameraTransform;
import net.caffeinemc.mods.sodium.client.util.GameRendererStorage;
import net.minecraft.client.Minecraft;

/** Render-thread context retained until Minecraft closes its terrain pass in 26.3. */
public final class VoxyTerrainRendering {
    private static ChunkRenderMatrices matrices;
    private static CameraTransform camera;
    private static boolean opaqueRendered;

    public static void capture(ChunkRenderMatrices matrices, double x, double y, double z) {
        VoxyTerrainRendering.matrices = matrices;
        camera = new CameraTransform(x, y, z);
        opaqueRendered = false;
    }

    public static boolean needsSeparateTerrainPass() {
        return matrices != null && !IrisUtil.irisShadowActive()
                && (VoxyGraphicsBackend.usesBlaze3dRenderer()
                || (VoxyGraphicsBackend.usesNativeVulkanRenderer() && !IrisUtil.irisShaderpackActiveSafe()));
    }

    public static void renderOpaque() {
        if (!needsSeparateTerrainPass() || opaqueRendered) return;
        var gameRenderer = Minecraft.getInstance().gameRenderer;
        var target = gameRenderer.mainRenderTarget();
        if (VoxyGraphicsBackend.usesBlaze3dRenderer()) {
            opaqueRendered = true;
            VoxyBlaze3DProbeRenderer.renderOpaque(matrices, target.getColorTextureView(),
                    target.getDepthTextureView(), camera, ((GameRendererStorage) gameRenderer).sodium$getFogParameters());
        } else {
            renderVulkan(target.getColorTextureView(), target.getDepthTextureView(), target.width, target.height, false);
        }
    }

    public static boolean renderIrisOpaque(GpuTextureView color, GpuTextureView depth, int width, int height) {
        return VoxyGraphicsBackend.usesNativeVulkanRenderer() && renderVulkan(color, depth, width, height, true);
    }

    private static boolean renderVulkan(GpuTextureView color, GpuTextureView depth, int width, int height, boolean iris) {
        if (matrices == null || opaqueRendered || IrisUtil.irisShadowActive()
                || !(MinecraftVkHost.get() instanceof MinecraftVkHostAdapter adapter)) return false;
        var renderer = IVoxyRenderSystemHolder.getNullable();
        if (renderer == null || renderer.vkCore == null) return false;

        opaqueRendered = true;
        renderer.vkCore.renderFrame(color, depth, width, height, adapter, matrices, camera.x, camera.y, camera.z, iris);
        return true;
    }

    public static void renderTranslucent() {
        try {
            if (matrices == null || !VoxyGraphicsBackend.usesBlaze3dRenderer() || IrisUtil.irisShadowActive()) return;
            var gameRenderer = Minecraft.getInstance().gameRenderer;
            var target = gameRenderer.mainRenderTarget();
            var fog = ((GameRendererStorage) gameRenderer).sodium$getFogParameters();
            VoxyBlaze3DProbeRenderer.renderWater(matrices, target.getColorTextureView(), target.getDepthTextureView(), camera, fog);
        } finally {
            matrices = null;
            camera = null;
            opaqueRendered = false;
        }
    }

    private VoxyTerrainRendering() {}
}
//? endif
