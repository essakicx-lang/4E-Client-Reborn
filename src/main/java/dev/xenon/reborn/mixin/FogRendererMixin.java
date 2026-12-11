package dev.xenon.reborn.mixin;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.Fog;
import dev.xenon.reborn.util.Theme;
import net.minecraft.block.enums.CameraSubmersionType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.fog.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FogRenderer.class)
public class FogRendererMixin {
    private static final String WRITE = "applyFog(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V";

    private static Fog xenon$fog() {
        Fog f = ModuleManager.get(Fog.class);
        if (!f.isEnabled()) return null;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.gameRenderer == null || mc.gameRenderer.getCamera().getSubmersionType() != CameraSubmersionType.NONE) return null;
        return f;
    }

    /** Recolours the fog (and with it the sky clear colour, which shares this vector). */
    @Inject(method = WRITE, at = @At("HEAD"))
    private void xenon$color(java.nio.ByteBuffer buf, int pos, Vector4f color, float a, float b, float c, float d, float e, float f2, CallbackInfo ci) {
        Fog f = xenon$fog();
        if (f == null || f.color.is("Vanilla")) return;
        int rgb = f.color.is("Light") ? Theme.LIGHT : f.color.is("Deep") ? Theme.DEEP : Theme.MID;
        int fc = dev.xenon.reborn.hud.FogOverlay.color(f);
        float k = f.strength.get().floatValue();
        float r = ((fc >> 16) & 255) / 255f, g = ((fc >> 8) & 255) / 255f, bl = (fc & 255) / 255f;
        color.set(color.x() + (Math.min(1, r) - color.x()) * k, color.y() + (Math.min(1, g) - color.y()) * k,
                color.z() + (Math.min(1, bl) - color.z()) * k, color.w());
    }

    @ModifyVariable(method = WRITE, at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private float xenon$envStart(float v) { Fog f = xenon$dist(); return f == null ? v : Math.min(v, f.start.get().floatValue()); }

    @ModifyVariable(method = WRITE, at = @At("HEAD"), ordinal = 1, argsOnly = true)
    private float xenon$envEnd(float v) { Fog f = xenon$dist(); return f == null ? v : Math.min(v, xenon$end(f)); }

    @ModifyVariable(method = WRITE, at = @At("HEAD"), ordinal = 2, argsOnly = true)
    private float xenon$rdStart(float v) { Fog f = xenon$dist(); return f == null ? v : Math.min(v, f.start.get().floatValue()); }

    @ModifyVariable(method = WRITE, at = @At("HEAD"), ordinal = 3, argsOnly = true)
    private float xenon$rdEnd(float v) { Fog f = xenon$dist(); return f == null ? v : Math.min(v, xenon$end(f)); }

    @ModifyVariable(method = WRITE, at = @At("HEAD"), ordinal = 4, argsOnly = true)
    private float xenon$skyEnd(float v) { Fog f = xenon$dist(); return f == null || !f.sky.get() ? v : Math.min(v, xenon$end(f)); }

    @ModifyVariable(method = WRITE, at = @At("HEAD"), ordinal = 5, argsOnly = true)
    private float xenon$cloudEnd(float v) { Fog f = xenon$dist(); return f == null ? v : Math.min(v, xenon$end(f) * 2); }

    private static Fog xenon$dist() {
        Fog f = xenon$fog();
        return f == null || f.mode.is("Overlay") ? null : f;
    }

    private static float xenon$end(Fog f) { return Math.max(f.start.get().floatValue() + 4, f.end.get().floatValue()); }
}
