package dev.xenon.reborn.util;

/**
 * The client's colours. A preset sets three accent stops (light, mid, deep) and how strongly its hue tints the dark
 * surfaces (panels, cards, labels), so every theme recolours the whole client, not just the highlights.
 */
public final class Theme {
    private Theme() {}

    // accent colours: mutable so the theme presets can recolour the whole client
    public static int LIGHT = 0xFFFFB3D9;   // highlight stop
    public static int MID = 0xFFFF5FAE;     // main accent
    public static int DEEP = 0xFFB040FF;    // shaded stop
    public static int ROW_ON = 0x24FBD806;
    /** Dark text/icon colour drawn on top of the accent. */
    public static int ON_ACCENT = 0xFF241A00;

    /** Theme presets: name, light, mid and deep accent stops, and how much the accent tints the dark surfaces. */
    public record Preset(String name, int light, int mid, int deep, float tint) {
        Preset(String name, int light, int mid, int deep) { this(name, light, mid, deep, 0.07f); }
    }
    public static final Preset[] PRESETS = {
            new Preset("Love", 0xFFFFB3D9, 0xFFFF5FAE, 0xFFB040FF, 0.08f),
            new Preset("Classic", 0xFF86AEFF, 0xFF3D6CF0, 0xFF2448C4),
            new Preset("Gold", 0xFFFFE94A, 0xFFFBD806, 0xFFF6A800, 0.05f),
            new Preset("Graphite", 0xFFF2F3F5, 0xFFD5D7DD, 0xFFA9ACB5, 0f),
            new Preset("Midnight", 0xFF8FB4FF, 0xFF5B8CFF, 0xFF3A62D9, 0.1f),
            new Preset("Ocean", 0xFF7FF0FF, 0xFF2BD4F0, 0xFF0FA3C8),
            new Preset("Emerald", 0xFF8CF5B0, 0xFF3BE07A, 0xFF16B458),
            new Preset("Amber", 0xFFFFC27A, 0xFFFF9A2E, 0xFFE8700C, 0.06f),
            new Preset("Rose", 0xFFFFA3D1, 0xFFFF5FAE, 0xFFE0338A),
            new Preset("Violet", 0xFFC9A6FF, 0xFFA070FF, 0xFF7A45E6, 0.09f),
            new Preset("Crimson", 0xFFFF8A8A, 0xFFFF4D57, 0xFFD62835),
            // gradients that run across hues
            new Preset("Sunset", 0xFFFFC37A, 0xFFFF7A59, 0xFFE0457B, 0.07f),
            new Preset("Aurora", 0xFF8CFFD2, 0xFF3DD6C4, 0xFF6A5CFF, 0.08f),
            new Preset("Neon", 0xFF7DF9FF, 0xFFB45CFF, 0xFFFF3DCB, 0.09f),
            new Preset("Cotton Candy", 0xFFFFC2E2, 0xFFC7A8FF, 0xFF8EC5FF, 0.07f),
            // soft and pastel
            new Preset("Sakura", 0xFFFFD6E5, 0xFFFF9EC4, 0xFFE76A9A, 0.07f),
            new Preset("Lavender", 0xFFE3D4FF, 0xFFB79CFF, 0xFF8B6BE8, 0.08f),
            new Preset("Mint", 0xFFC4FFE6, 0xFF7CF2C0, 0xFF3CC98F, 0.06f),
            new Preset("Ice", 0xFFF0FBFF, 0xFFB8E8FF, 0xFF7CC4F2, 0.06f),
            // strong
            new Preset("Lime", 0xFFE6FF8A, 0xFFB8F23A, 0xFF84C21A, 0.05f),
            new Preset("Copper", 0xFFFFC9A3, 0xFFE08A5A, 0xFFB35C35, 0.07f),
            new Preset("Blood", 0xFFFF6B6B, 0xFFD11F2F, 0xFF8F0F1C, 0.1f),
            new Preset("Abyss", 0xFF6FA8FF, 0xFF2E5BD9, 0xFF16308A, 0.12f),
    };
    public static String current = "Love";

    /** The preset colours being blended towards; the logo uses these so it is only recoloured once. */
    public static int targetLight = LIGHT, targetMid = MID, targetDeep = DEEP;
    private static int fromLight = LIGHT, fromMid = MID, fromDeep = DEEP;
    private static float blend = 1f, tint = 0.07f, fromTint = 0.07f, targetTint = 0.07f;

    /** The dark base every panel, card and label is drawn on, tinted towards the theme. */
    public static int SURFACE = 0xFF121318;

    public static void apply(String name) {
        for (Preset p : PRESETS) if (p.name.equalsIgnoreCase(name)) {
            // switching theme crossfades every accent in the client over a third of a second
            fromLight = LIGHT; fromMid = MID; fromDeep = DEEP; fromTint = tint;
            targetLight = p.light; targetMid = p.mid; targetDeep = p.deep; targetTint = p.tint;
            current = p.name;
            blend = 0f;
            tick(0f);
            return;
        }
    }

    /** Advances the theme crossfade; called once per frame. */
    public static void tick(float dt) {
        if (blend < 1f) blend = Math.min(1f, blend + dt / 0.35f);
        double e = 1 - Math.pow(1 - blend, 3);
        LIGHT = lerp(fromLight, targetLight, e);
        MID = lerp(fromMid, targetMid, e);
        DEEP = lerp(fromDeep, targetDeep, e);
        tint = (float) (fromTint + (targetTint - fromTint) * e);
        if (blend >= 1f) { LIGHT = targetLight; MID = targetMid; DEEP = targetDeep; tint = targetTint; }
        ROW_ON = withAlpha(MID, 0x24);
        // icons and text drawn on the accent: a dark tint of it, or near-white on dark accents so it stays readable
        ON_ACCENT = luma(MID) < 0.3 ? 0xFFF6F6F8 : lerp(0xFF000000, MID, 0.14) | 0xFF000000;
        // surfaces take a little of the deep stop's hue; grey text a touch of the light one
        SURFACE = lerp(0xFF111216, DEEP, tint);
        PANEL_BG = withAlpha(SURFACE, 0xB4);
        SUB = lerp(0xFF8B8C94, LIGHT, tint * 1.2);
    }

    /** Perceived brightness 0..1. */
    public static double luma(int c) {
        return (0.2126 * ((c >> 16) & 255) + 0.7152 * ((c >> 8) & 255) + 0.0722 * (c & 255)) / 255.0;
    }

    /** A recessed well (input boxes, cards on a panel): the surface pushed darker. */
    public static int well(int alpha) { return withAlpha(lerp(SURFACE, 0xFF000000, 0.35), alpha); }

    /** The theme's dark surface at the given alpha. */
    public static int surface(int alpha) { return withAlpha(SURFACE, alpha); }

    /** The surface lifted towards white by {@code lift} (0..1), for raised cards and wells. */
    public static int surface(int alpha, float lift) { return withAlpha(lerp(SURFACE, 0xFFFFFFFF, lift), alpha); }

    public static int PANEL_BG = 0xB4141519;
    public static final int PANEL_BORDER = 0x1FFFFFFF;
    public static final int ROW_BG = 0x0AFFFFFF;
    public static final int ROW_HOVER = 0x16FFFFFF;
    public static final int LABEL = 0xFFD2D3D8;
    public static int SUB = 0xFF8B8C94;
    public static final int TEXT = 0xFFEDEDED;
    public static final int TEXT_DIM = 0xFF9A9A9A;
    public static final int TEXT_DARK = 0xFF1A1300;

    /** Animated gradient colour across the three logo stops. offset is any number (e.g. pixel position). */
    public static int gradient(double offset) {
        double t = ((offset % 360.0) + 360.0) % 360.0;
        double p = (Math.sin(Math.toRadians(t)) + 1.0) / 2.0; // 0..1 ping-pong
        if (p < 0.5) return lerp(LIGHT, MID, p * 2.0);
        return lerp(MID, DEEP, (p - 0.5) * 2.0);
    }

    /** Current animation phase, scaled by the ClickGUI "Gradient Speed" setting. */
    public static double phase() {
        return System.currentTimeMillis() / 18.0;
    }

    public static int lerp(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
                | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    public static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }
}
