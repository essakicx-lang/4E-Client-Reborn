package dev.xenon.reborn.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2fStack;

import java.util.HashMap;
import java.util.Map;

/**
 * Resolution-independent drawing helpers. Between begin() and end() all coordinates are in
 * "design pixels": the screen is treated as 1080 units tall whatever the window size or GUI scale,
 * so the menu looks the same everywhere and shapes stay smooth (we draw at real pixel density).
 */
public final class UI {
    private UI() {}

    private static final Map<String, Identifier> ICONS = new HashMap<>();

    /** design units -> gui units */
    private static float unit = 1f;
    public static int width, height;

    public static float computeUnit(float userScale) {
        MinecraftClient mc = MinecraftClient.getInstance();
        float k = Math.max(0.5f, Math.min(3f, mc.getWindow().getFramebufferHeight() / 1080f)) * userScale;
        return k / mc.getWindow().getScaleFactor();
    }

    public static void begin(DrawContext ctx, float userScale) {
        unit = computeUnit(userScale);
        MinecraftClient mc = MinecraftClient.getInstance();
        width = (int) (mc.getWindow().getScaledWidth() / unit);
        height = (int) (mc.getWindow().getScaledHeight() / unit);
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.scale(unit, unit);
    }

    public static void end(DrawContext ctx) { ctx.getMatrices().popMatrix(); }

    // ------------------------------------------------------------------ crash safety

    private static java.lang.reflect.Field stackDepth;
    static {
        try { stackDepth = Matrix3x2fStack.class.getDeclaredField("curr"); stackDepth.setAccessible(true); }
        catch (Throwable t) { stackDepth = null; }
    }

    private static int depth(Matrix3x2fStack m) {
        try { return stackDepth == null ? -1 : stackDepth.getInt(m); } catch (Throwable t) { return -1; }
    }

    /**
     * Draws something that must never crash the game: a failure is logged once, and the matrix stack and fade
     * are put back exactly as they were, so the rest of the frame (and the vanilla HUD) still draws normally.
     */
    public static void safe(DrawContext ctx, String what, Runnable draw) {
        Matrix3x2fStack m = ctx.getMatrices();
        int d = depth(m);
        float a = alpha;
        try {
            draw.run();
        } catch (Throwable t) {
            dev.xenon.reborn.XenonClient.failed(what, t);
            if (d >= 0) while (depth(m) > d) m.popMatrix();
            alpha = a;
        }
    }

    // ------------------------------------------------------------------ animation timing
    //
    // Every animation is driven by real frame time, so it moves at the same speed at 30 fps and at 300 fps and
    // never snaps or stutters when the frame rate changes.

    private static long lastFrameNs = System.nanoTime();
    /** Seconds since the previous frame, clamped so a hitch never makes things jump. */
    public static float dt = 1 / 60f;
    /** Increments once per rendered frame. */
    public static long frameId;
    private static final Map<Object, Float> ANIM = new HashMap<>();

    /** Called once at the start of every frame. */
    public static void frame() {
        long now = System.nanoTime();
        dt = Math.max(0f, Math.min(0.1f, (now - lastFrameNs) / 1e9f));
        lastFrameNs = now;
        frameId++;
        Theme.tick(dt);
    }

    /** Exponential ease of {@code cur} towards {@code target}; {@code rate} is roughly "how many times per second". */
    public static float smooth(float cur, float target, float rate) {
        float v = cur + (target - cur) * (1f - (float) Math.exp(-rate * dt));
        return Math.abs(target - v) < 1e-3f ? target : v;
    }

    /** A smoothed value remembered per key, starting at {@code target} the first time it is asked for. */
    public static float anim(Object key, float target, float rate) {
        Float cur = ANIM.get(key);
        float v = cur == null ? target : smooth(cur, target, rate);
        ANIM.put(key, v);
        return v;
    }

    public static float easeOutCubic(float t) { t = Math.max(0, Math.min(1, t)); return 1f - (1f - t) * (1f - t) * (1f - t); }

    public static float easeOutBack(float t) {
        t = Math.max(0, Math.min(1, t));
        float c1 = 1.4f, c3 = c1 + 1;
        return 1 + c3 * (t - 1) * (t - 1) * (t - 1) + c1 * (t - 1) * (t - 1);
    }

    /** Converts a gui-space mouse coordinate to design space. */
    public static double toDesign(double gui) { return gui / unit; }

    // ------------------------------------------------------------------ shapes
    //
    // Rounded shapes are drawn from small anti-aliased disc textures generated at the exact physical
    // pixel radius needed (9 quads per shape instead of hundreds of 1px fills), so they are both
    // sharp and cheap.

    /** Global opacity multiplier, used by the open/close transition. */
    public static float alpha = 1f;

    public static int lerpColor(int a, int b, float t) { return Theme.lerp(a, b, Math.max(0, Math.min(1, t))); }

    public static int a(int color) {
        if (alpha >= 0.999f) return color;
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, (int) ((color >>> 24) * alpha))) << 24);
    }

    private static final Map<Long, Identifier> DISCS = new HashMap<>();

    /** White disc texture of radius R texels; edge softness of `feather` texels (0 = 1px anti-aliasing). */
    private static Identifier disc(int R, int feather) {
        long key = ((long) R << 20) | feather;
        Identifier cached = DISCS.get(key);
        if (cached != null) return cached;
        int size = R * 2;
        NativeImage img = new NativeImage(size, size, true);
        for (int py = 0; py < size; py++) for (int px = 0; px < size; px++) {
            float cov;
            if (feather <= 0) { // 4x4 supersampled coverage
                int in = 0;
                for (int sy = 0; sy < 4; sy++) for (int sx = 0; sx < 4; sx++) {
                    double dx = px + (sx + 0.5) / 4 - R, dy = py + (sy + 0.5) / 4 - R;
                    if (dx * dx + dy * dy <= (double) R * R) in++;
                }
                cov = in / 16f;
            } else {
                double d = Math.sqrt(Math.pow(px + 0.5 - R, 2) + Math.pow(py + 0.5 - R, 2));
                double t = Math.max(0, Math.min(1, (R - d) / feather));
                cov = (float) (t * t * (3 - 2 * t));
            }
            img.setColorArgb(px, py, ((int) (cov * 255 + 0.5f) << 24) | 0xFFFFFF);
        }
        Identifier id = Identifier.of(dev.xenon.reborn.XenonClient.MOD_ID, "dynamic/disc_" + R + "_" + feather);
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(id::toString, img));
        DISCS.put(key, id);
        return id;
    }

    private static int phys(float design) { return Math.max(1, Math.round(design * pixelScale())); }

    public static void rect(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x, y, x + w, y + h, a(color));
    }

    /** 9-slice of a disc texture: corners + stretched edge strips + flat centre. */
    private static void nine(DrawContext ctx, Identifier tex, int R, int x, int y, int w, int h, int r, int color) {
        int T = R * 2;
        var p = RenderPipelines.GUI_TEXTURED;
        ctx.drawTexture(p, tex, x, y, 0, 0, r, r, R, R, T, T, color);
        ctx.drawTexture(p, tex, x + w - r, y, R, 0, r, r, R, R, T, T, color);
        ctx.drawTexture(p, tex, x, y + h - r, 0, R, r, r, R, R, T, T, color);
        ctx.drawTexture(p, tex, x + w - r, y + h - r, R, R, r, r, R, R, T, T, color);
        if (h > 2 * r) {
            ctx.drawTexture(p, tex, x, y + r, 0, R, r, h - 2 * r, R, 1, T, T, color);
            ctx.drawTexture(p, tex, x + w - r, y + r, R, R, r, h - 2 * r, R, 1, T, T, color);
        }
        if (w > 2 * r) {
            ctx.drawTexture(p, tex, x + r, y, R, 0, w - 2 * r, r, 1, R, T, T, color);
            ctx.drawTexture(p, tex, x + r, y + h - r, R, R, w - 2 * r, r, 1, R, T, T, color);
            if (h > 2 * r) ctx.fill(x + r, y + r, x + w - r, y + h - r, color);
        }
    }

    /** Anti-aliased rounded rectangle. */
    public static void round(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        if (w <= 0 || h <= 0) return;
        color = a(color);
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        if (r == 0) { ctx.fill(x, y, x + w, y + h, color); return; }
        int R = phys(r);
        nine(ctx, disc(R, 0), R, x, y, w, h, r, color);
    }

    /** Soft drop shadow / glow around a rounded rect: `blur` design pixels of falloff. */
    public static void shadow(DrawContext ctx, int x, int y, int w, int h, int r, int blur, int color) {
        color = a(color);
        int ro = r + blur;
        int R = phys(ro);
        nine(ctx, disc(R, Math.max(1, phys(blur * 2))), R, x - blur, y - blur, w + blur * 2, h + blur * 2, ro, color);
    }

    /** Rounded rectangle with a vertical two-colour gradient (used for the yellow icon tiles). */
    public static void roundGradient(DrawContext ctx, int x, int y, int w, int h, int r, int top, int bottom) {
        top = a(top); bottom = a(bottom);
        r = Math.max(1, Math.min(r, Math.min(w, h) / 2));
        int R = phys(r), T = R * 2;
        Identifier tex = disc(R, 0);
        var p = RenderPipelines.GUI_TEXTURED;
        int ct = Theme.lerp(top, bottom, r / 2.0 / h), cb = Theme.lerp(top, bottom, 1 - r / 2.0 / h);
        ctx.drawTexture(p, tex, x, y, 0, 0, r, r, R, R, T, T, ct);
        ctx.drawTexture(p, tex, x + w - r, y, R, 0, r, r, R, R, T, T, ct);
        ctx.drawTexture(p, tex, x, y + h - r, 0, R, r, r, R, R, T, T, cb);
        ctx.drawTexture(p, tex, x + w - r, y + h - r, R, R, r, r, R, R, T, T, cb);
        int ir = Theme.lerp(top, bottom, r / (double) h), ib = Theme.lerp(top, bottom, 1 - r / (double) h);
        ctx.fillGradient(x + r, y, x + w - r, y + h, top, bottom);
        ctx.fillGradient(x, y + r, x + r, y + h - r, ir, ib);
        ctx.fillGradient(x + w - r, y + r, x + w, y + h - r, ir, ib);
    }

    public static void outlineRound(DrawContext ctx, int x, int y, int w, int h, int r, int color, int fill) {
        round(ctx, x, y, w, h, r, color);
        round(ctx, x + 1, y + 1, w - 2, h - 2, Math.max(0, r - 1), fill);
    }

    public static void circle(DrawContext ctx, int cx, int cy, int radius, int color) {
        int R = phys(radius);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, disc(R, 0), cx - radius, cy - radius, 0, 0,
                radius * 2, radius * 2, R * 2, R * 2, R * 2, R * 2, a(color));
    }

    // ------------------------------------------------------------------ text

    public static boolean minecraftFont() {
        try {
            return dev.xenon.reborn.module.ModuleManager.get(dev.xenon.reborn.module.modules.ClickGui.class).font.is("Minecraft");
        } catch (RuntimeException e) { return false; }
    }

    /** Physical pixels per design pixel. */
    public static float pixelScale() { return unit * MinecraftClient.getInstance().getWindow().getScaleFactor(); }

    /** Draw scale for the Minecraft pixel font, snapped so each font pixel is a whole number of screen pixels. */
    private static float mcScale(float size) {
        float ps = pixelScale();
        float physical = Math.max(1, Math.round(size / 8f * ps));
        return physical / ps;
    }

    private static float snap(float v) { float ps = pixelScale(); return Math.round(v * ps) / ps; }

    /** Inter pixel size for a design size (em = size design pixels), rounded to whole screen pixels. */
    private static int hdPx(float size) { return Math.max(6, Math.round(size * pixelScale())); }

    private static boolean useHd() { return !minecraftFont() && HDFont.available(); }

    public static float textWidth(String s, float size, boolean bold) {
        if (useHd()) return HDFont.width(s, bold, hdPx(size)) / pixelScale();
        var tr = MinecraftClient.getInstance().textRenderer;
        return tr.getWidth(s) * mcScale(size);
    }

    /** Draws text with its cap tops near y + 0.12*size. Returns the end x. */
    public static float text(DrawContext ctx, String s, float x, float y, float size, int color, boolean bold) {
        if (useHd()) return textBaseline(ctx, s, x, y + size * 0.85f, size, color, bold);
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        float f = mcScale(size);
        m.translate(snap(x), snap(y + size * 0.06f));
        m.scale(f, f);
        ctx.drawText(MinecraftClient.getInstance().textRenderer, Text.literal(s), 0, 0, a(color), true);
        m.popMatrix();
        return x + textWidth(s, size, bold);
    }

    /** HD text positioned by its baseline (design units). */
    private static float textBaseline(DrawContext ctx, String s, float x, float baseline, float size, int color, boolean bold) {
        float ps = pixelScale();
        int px = hdPx(size);
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.scale(1f / ps, 1f / ps);
        HDFont.draw(ctx, s, Math.round(x * ps), Math.round(baseline * ps), bold, px, a(color));
        m.popMatrix();
        return x + HDFont.width(s, bold, px) / ps;
    }

    /** Text vertically centred (by its capital letters) in a box of height h starting at y. */
    public static float textCentered(DrawContext ctx, String s, float x, float y, float h, float size, int color, boolean bold) {
        if (useHd()) return textBaseline(ctx, s, x, y + h / 2f + size * 0.364f, size, color, bold);
        return text(ctx, s, x, y + (h - size) / 2f + size * 0.06f, size, color, bold);
    }

    // ------------------------------------------------------------------ icons

    public static void icon(DrawContext ctx, String name, int x, int y, int size, int color) {
        Identifier id = ICONS.computeIfAbsent(name, n -> Identifier.of(dev.xenon.reborn.XenonClient.MOD_ID, "textures/icons/" + n + ".png"));
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, id, x, y, 0, 0, size, size, 64, 64, 64, 64, a(color));
    }

    // ------------------------------------------------------------------ widgets

    /** iOS-style switch. anim goes 0 (off) .. 1 (on). */
    public static void toggle(DrawContext ctx, int x, int y, float anim) {
        int w = 30, h = 16;
        // off: a see-through light track, so it reads on the glass menus over any background
        int track = Theme.lerp(0x40FFFFFF, Theme.MID, anim);
        round(ctx, x, y, w, h, h / 2, track);
        int knob = Theme.lerp(0xFFE6E6E6, Theme.ON_ACCENT, anim);
        int kx = (int) (x + h / 2 + (w - h) * anim);
        circle(ctx, kx, y + h / 2, 5, knob);
    }

    public static void checkbox(DrawContext ctx, int x, int y, boolean on) { checkbox(ctx, x, y, on ? 1f : 0f); }

    /** Checkbox that fades and pops its dot in as {@code a} goes 0 .. 1. */
    public static void checkbox(DrawContext ctx, int x, int y, float a) {
        round(ctx, x, y, 16, 16, 4, 0x40FFFFFF);
        if (a <= 0.01f) return;
        float prev = alpha;
        alpha = prev * a;
        roundGradient(ctx, x, y, 16, 16, 4, Theme.LIGHT, Theme.DEEP);
        alpha = prev;
        int d = Math.round(6 * easeOutBack(a));
        if (d > 0) round(ctx, x + 8 - d / 2, y + 8 - d / 2, d, d, Math.min(2, d / 2), withA(Theme.ON_ACCENT, a));
    }

    private static int withA(int c, float a) { return Theme.withAlpha(c, Math.round(((c >>> 24) & 255) * Math.max(0, Math.min(1, a)))); }

    public static boolean hovered(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
