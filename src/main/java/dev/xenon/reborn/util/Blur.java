package dev.xenon.reborn.util;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

/**
 * Frosted-glass blur behind GUI panels only. Once per frame the rendered world is copied into a texture; panels then
 * draw that copy under themselves many times with small offsets (a spiral of taps averaged together), clipped to the
 * panel's rounded shape. Nothing outside the panels is blurred.
 */
public final class Blur {
    private Blur() {}

    private static final Identifier ID = Identifier.of(dev.xenon.reborn.XenonClient.MOD_ID, "dynamic/blur_snapshot");
    private static final Snapshot SNAP = new Snapshot();
    private static boolean registered, ready, warned;
    private static int texW, texH;

    private static final class Snapshot extends AbstractTexture {
        GpuTexture tex;

        void set(GpuTexture t) {
            tex = t;
            glTexture = t;
            glTextureView = RenderSystem.getDevice().createTextureView(t);
            sampler = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
        }

        void release() {
            if (glTextureView != null) glTextureView.close();
            if (glTexture != null) glTexture.close();
            glTexture = null; glTextureView = null; tex = null;
        }

        @Override public void close() { release(); }
    }

    /** Copies the current frame (the world, before any GUI) so panels can blur it. Call at the start of a screen's render. */
    public static void capture() {
        ready = false;
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            GpuTexture src = mc.getFramebuffer().getColorAttachment();
            if (src == null) return;
            int w = src.getWidth(0), h = src.getHeight(0);
            var dev = RenderSystem.getDevice();
            if (SNAP.tex == null || w != texW || h != texH) {
                SNAP.release();
                SNAP.set(dev.createTexture(() -> "love macros panel blur", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                        TextureFormat.RGBA8, w, h, 1, 1));
                texW = w; texH = h;
                if (!registered) { mc.getTextureManager().registerTexture(ID, SNAP); registered = true; }
            }
            dev.createCommandEncoder().copyTextureToTexture(src, SNAP.tex, 0, 0, 0, 0, 0, w, h);
            ready = true;
        } catch (Throwable t) {
            ready = false;
            if (!warned) { warned = true; dev.xenon.reborn.XenonClient.LOGGER.warn("Panel blur unavailable", t); }
        }
    }

    private static final int TAPS = 32;
    private static final float[][] OFFSETS = new float[TAPS][2];
    static {
        double golden = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < TAPS; i++) {
            double r = Math.sqrt((i + 0.5) / TAPS), a = i * golden;
            OFFSETS[i][0] = (float) (Math.cos(a) * r);
            OFFSETS[i][1] = (float) (Math.sin(a) * r);
        }
    }

    /** Blurred backdrop for a rounded rect in the current (design-space) matrix. strength 0..1. */
    public static void rounded(DrawContext ctx, int x, int y, int w, int h, int r, float strength) {
        if (!ready || strength <= 0 || w <= 0 || h <= 0) return;
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        // straight middle section in one go
        strip(ctx, x, y + r, w, h - 2 * r, strength);
        // the rounded top and bottom are cut row by row so the blur follows the corner curve exactly
        // (no square notches where the panel's rounded edge and the blur disagree)
        for (int i = 0; i < r; i++) {
            double dy = r - (i + 0.5);
            int inset = (int) Math.ceil(r - Math.sqrt(Math.max(0, (double) r * r - dy * dy)) - 0.35);
            inset = Math.max(0, Math.min(r, inset));
            strip(ctx, x + inset, y + i, w - 2 * inset, 1, strength);
            strip(ctx, x + inset, y + h - 1 - i, w - 2 * inset, 1, strength);
        }
    }

    private static void strip(DrawContext ctx, int x, int y, int w, int h, float strength) {
        if (w <= 0 || h <= 0) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        double sf = mc.getWindow().getScaleFactor();
        Matrix3x2f m = new Matrix3x2f(ctx.getMatrices());
        Vector2f a = m.transformPosition(new Vector2f(x, y)), b = m.transformPosition(new Vector2f(x + w, y + h));
        float u0 = (float) (a.x * sf), v0 = (float) (a.y * sf);
        int rw = Math.max(1, Math.round((float) ((b.x - a.x) * sf))), rh = Math.max(1, Math.round((float) ((b.y - a.y) * sf)));
        float radius = (float) (26 * strength * texH / 1080.0);
        int baseAlpha = Math.round(255 * UI.alpha);
        for (int i = 0; i < TAPS; i++) {
            float du = OFFSETS[i][0] * radius, dv = OFFSETS[i][1] * radius;
            int alpha = Math.round(baseAlpha / (float) (i + 1)); // running average of all taps
            // the framebuffer is stored bottom-up, so sample with a flipped v range
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, ID, x, y, u0 + du, texH - v0 + dv, w, h, rw, -rh, texW, texH,
                    (Math.max(1, alpha) << 24) | 0xFFFFFF);
        }
    }
}
