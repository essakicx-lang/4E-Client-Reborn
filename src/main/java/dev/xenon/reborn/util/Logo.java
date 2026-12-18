package dev.xenon.reborn.util;

import dev.xenon.reborn.XenonClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2fStack;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * The Love Macros heart recoloured to the current theme. The source art is a white mask filled with the theme's
 * LIGHT -> MID -> DEEP gradient, then the image is box-filtered down to the
 * exact physical pixel size it is drawn at, so it stays sharp at any GUI scale.
 */
public final class Logo {
    private Logo() {}

    /** Size of the source art (a 200x180 heart); draw it at this aspect so it is never squashed. */
    public static final int SRC_W = 200, SRC_H = 180;
    public static final float ASPECT = SRC_W / (float) SRC_H;

    private static int[] src; // ARGB
    private static int srcW, srcH;
    private static int themeKey;
    private static final Map<Long, Identifier> CACHE = new HashMap<>();

    private static boolean loadSource() {
        if (src != null) return true;
        try (InputStream in = MinecraftClient.getInstance().getResourceManager().getResource(XenonClient.LOGO).orElseThrow().getInputStream();
             NativeImage img = NativeImage.read(in)) {
            srcW = img.getWidth(); srcH = img.getHeight();
            src = new int[srcW * srcH];
            for (int y = 0; y < srcH; y++) for (int x = 0; x < srcW; x++) src[y * srcW + x] = img.getColorArgb(x, y);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Draws the logo at design-space rect (x, y, w, h). */
    public static void draw(DrawContext ctx, float x, float y, float w, float h) {
        float ps = UI.pixelScale();
        int pw = Math.max(1, Math.round(w * ps)), ph = Math.max(1, Math.round(h * ps));
        Identifier id = texture(pw, ph);
        if (id == null) {
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, XenonClient.LOGO, Math.round(x), Math.round(y), 0, 0, Math.round(w), Math.round(h), SRC_W, SRC_H, SRC_W, SRC_H, UI.a(0xFFFFFFFF));
            return;
        }
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.scale(1f / ps, 1f / ps);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, id, Math.round(x * ps), Math.round(y * ps), 0, 0, pw, ph, pw, ph, pw, ph, UI.a(0xFFFFFFFF));
        m.popMatrix();
    }

    private static Identifier texture(int pw, int ph) {
        if (!loadSource()) return null;
        int key = Theme.targetLight * 31 + Theme.targetMid * 17 + Theme.targetDeep;
        var tm = MinecraftClient.getInstance().getTextureManager();
        if (key != themeKey) {
            for (Identifier id : CACHE.values()) tm.destroyTexture(id);
            CACHE.clear();
            themeKey = key;
        }
        long ck = ((long) pw << 20) | ph;
        Identifier cached = CACHE.get(ck);
        if (cached != null) return cached;

        // recolour at source resolution: the art is a white mask; fill it with the theme gradient running
        // diagonally from the top-left (light) to the bottom-right (deep), premultiplied for clean filtering
        float[] r = new float[src.length], g = new float[src.length], b = new float[src.length], a = new float[src.length];
        for (int i = 0; i < src.length; i++) {
            int c = src[i];
            float al = ((c >>> 24) & 255) / 255f;
            if (al <= 0) continue;
            int px = i % srcW, py = i / srcW;
            float t = Math.max(0, Math.min(1, py / (float) srcH * 0.75f + px / (float) srcW * 0.25f));
            int col = t < 0.45f ? Theme.lerp(Theme.targetLight, Theme.targetMid, t / 0.45f) : Theme.lerp(Theme.targetMid, Theme.targetDeep, (t - 0.45f) / 0.55f);
            r[i] = ((col >> 16) & 255) * al; g[i] = ((col >> 8) & 255) * al; b[i] = (col & 255) * al; a[i] = al;
        }
        // area-average down (or up) to the physical size
        NativeImage out = new NativeImage(pw, ph, true);
        float sx = srcW / (float) pw, sy = srcH / (float) ph;
        for (int oy = 0; oy < ph; oy++) for (int ox = 0; ox < pw; ox++) {
            float x0 = ox * sx, x1 = x0 + sx, y0 = oy * sy, y1 = y0 + sy;
            float ar = 0, ag = 0, ab = 0, aa = 0, wsum = 0;
            for (int yy = (int) y0; yy < Math.min(srcH, (int) Math.ceil(y1)); yy++) {
                float wy = Math.min(yy + 1, y1) - Math.max(yy, y0);
                for (int xx = (int) x0; xx < Math.min(srcW, (int) Math.ceil(x1)); xx++) {
                    float wgt = wy * (Math.min(xx + 1, x1) - Math.max(xx, x0));
                    int i = yy * srcW + xx;
                    ar += r[i] * wgt; ag += g[i] * wgt; ab += b[i] * wgt; aa += a[i] * wgt; wsum += wgt;
                }
            }
            if (wsum <= 0 || aa <= 0) { out.setColorArgb(ox, oy, 0); continue; }
            float al = aa / wsum;
            int R = Math.min(255, Math.round(ar / aa)), G = Math.min(255, Math.round(ag / aa)), B = Math.min(255, Math.round(ab / aa));
            out.setColorArgb(ox, oy, (Math.round(al * 255) << 24) | (R << 16) | (G << 8) | B);
        }
        Identifier id = Identifier.of(dev.xenon.reborn.XenonClient.MOD_ID, "dynamic/logo_" + Integer.toHexString(key) + "_" + pw + "x" + ph);
        tm.registerTexture(id, new NativeImageBackedTexture(id::toString, out));
        CACHE.put(ck, id);
        return id;
    }
}
