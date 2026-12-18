package dev.xenon.reborn.util;

import dev.xenon.reborn.XenonClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Crisp text renderer. Inter is rasterised (anti-aliased) at exactly the number of screen pixels the text
 * will cover and drawn 1:1 onto whole screen pixels, so it is sharp at every window size and GUI scale.
 * Glyphs are packed into atlas textures per (weight, pixel size) and created on demand.
 */
public final class HDFont {
    private HDFont() {}

    private static Font regularBase, boldBase;
    private static boolean failed;
    private static final Map<Integer, Atlas> ATLASES = new HashMap<>();
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);

    private static Font base(boolean bold) {
        if (regularBase == null && !failed) {
            try {
                System.setProperty("java.awt.headless", "true");
                regularBase = load("/assets/lovemacros/font/inter-regular.ttf");
                boldBase = load("/assets/lovemacros/font/inter-semibold.ttf");
            } catch (Throwable t) {
                failed = true;
                XenonClient.LOGGER.error("HD font unavailable, falling back to the Minecraft font", t);
            }
        }
        return bold ? boldBase : regularBase;
    }

    private static Font load(String path) throws Exception {
        try (InputStream in = HDFont.class.getResourceAsStream(path)) {
            return Font.createFont(Font.TRUETYPE_FONT, in);
        }
    }

    public static boolean available() { return base(false) != null; }

    private record Glyph(int u, int v, int w, int h, int ox, int oy, float advance) {}

    /** One glyph atlas for one weight at one pixel size. */
    private static final class Atlas {
        static final int SIZE = 1024;
        static int counter;
        final Font font;
        final Identifier id;
        final NativeImage image;
        final NativeImageBackedTexture texture;
        final Map<Character, Glyph> glyphs = new HashMap<>();
        final float ascent;
        int penX = 1, penY = 1, rowH = 0;
        boolean dirty;

        Atlas(Font font, int px) {
            this.font = font.deriveFont((float) px);
            this.id = Identifier.of(dev.xenon.reborn.XenonClient.MOD_ID, "dynamic/font_" + (counter++));
            this.image = new NativeImage(SIZE, SIZE, true);
            this.texture = new NativeImageBackedTexture(id::toString, image);
            MinecraftClient.getInstance().getTextureManager().registerTexture(id, texture);
            this.ascent = this.font.getLineMetrics("Hg", FRC).getAscent();
            for (char c = 32; c < 127; c++) glyph(c);
            upload();
        }

        Glyph glyph(char c) {
            Glyph g = glyphs.get(c);
            if (g != null) return g;
            if (!font.canDisplay(c)) c = '?';
            GlyphVector gv = font.createGlyphVector(FRC, String.valueOf(c));
            float adv = (float) gv.getGlyphMetrics(0).getAdvanceX();
            Rectangle b = gv.getPixelBounds(FRC, 0, 0);
            int w = Math.max(1, b.width + 2), h = Math.max(1, b.height + 2);
            if (penX + w >= SIZE) { penX = 1; penY += rowH + 1; rowH = 0; }
            if (penY + h >= SIZE) { // atlas full: draw nothing for this glyph rather than crash
                g = new Glyph(0, 0, 0, 0, 0, 0, adv);
                glyphs.put(c, g);
                return g;
            }
            if (b.width > 0 && b.height > 0) {
                BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = img.createGraphics();
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g2.setColor(Color.WHITE);
                g2.drawGlyphVector(gv, 1 - b.x, 1 - b.y);
                g2.dispose();
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                    int a = img.getRGB(x, y) >>> 24;
                    // slight gamma lift so thin stems stay solid on dark backgrounds
                    int boosted = (int) Math.round(255 * Math.pow(a / 255.0, 0.8));
                    image.setColorArgb(penX + x, penY + y, (boosted << 24) | 0xFFFFFF);
                }
                dirty = true;
            }
            g = new Glyph(penX, penY, w, h, b.x - 1, b.y - 1, adv);
            penX += w + 1;
            rowH = Math.max(rowH, h);
            glyphs.put(c, g);
            return g;
        }

        void upload() { if (dirty) { texture.upload(); dirty = false; } }
    }

    private static Atlas atlas(boolean bold, int px) {
        px = Math.max(6, Math.min(160, px));
        int key = (bold ? 1 << 16 : 0) | px;
        Atlas a = ATLASES.get(key);
        if (a == null) { a = new Atlas(base(bold), px); ATLASES.put(key, a); }
        return a;
    }

    /** Width in physical pixels. */
    public static float width(String s, boolean bold, int px) {
        Atlas a = atlas(bold, px);
        float w = 0;
        for (int i = 0; i < s.length(); i++) w += a.glyph(s.charAt(i)).advance;
        return w;
    }

    /** Ascent (baseline offset from the top of the line) in physical pixels. */
    public static float ascent(boolean bold, int px) { return atlas(bold, px).ascent; }

    /**
     * Draws with the current matrix scaled so 1 unit = 1 physical pixel; (x, baseline) are physical pixels.
     */
    public static void draw(DrawContext ctx, String s, float x, int baseline, boolean bold, int px, int color) {
        Atlas a = atlas(bold, px);
        List<Glyph> gl = new ArrayList<>(s.length());
        for (int i = 0; i < s.length(); i++) gl.add(a.glyph(s.charAt(i)));
        a.upload();
        float pen = x;
        for (Glyph g : gl) {
            if (g.w > 0) {
                int gx = Math.round(pen) + g.ox, gy = baseline + g.oy;
                ctx.drawTexture(RenderPipelines.GUI_TEXTURED, a.id, gx, gy, g.u, g.v, g.w, g.h, g.w, g.h,
                        Atlas.SIZE, Atlas.SIZE, color);
            }
            pen += g.advance;
        }
    }
}
