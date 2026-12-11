package dev.xenon.reborn.util;

/** 4E blue gradient theme, sampled from the original "4E" logo. */
public final class Theme {
    private Theme() {}

    // accent colours: mutable so the theme presets can recolour the whole client
    public static int LIGHT = 0xFF86AEFF;   // top highlight of the logo
    public static int MID = 0xFF3D6CF0;     // main logo yellow
    public static int DEEP = 0xFF2448C4;    // shaded orange-yellow edge
    public static int ROW_ON = 0x24FBD806;
    /** Dark text/icon colour drawn on top of the accent. */
    public static int ON_ACCENT = 0xFF241A00;

    /** Theme presets: name, light, mid, deep. Inspired by the preset grid in the reference clips. */
    public record Preset(String name, int light, int mid, int deep) {}
    public static final Preset[] PRESETS = {
            new Preset("4E", 0xFF86AEFF, 0xFF3D6CF0, 0xFF2448C4),
            new Preset("Gold", 0xFFFFE94A, 0xFFFBD806, 0xFFF6A800),
            new Preset("Graphite", 0xFFF2F3F5, 0xFFD5D7DD, 0xFFA9ACB5),
            new Preset("Midnight", 0xFF8FB4FF, 0xFF5B8CFF, 0xFF3A62D9),
            new Preset("Ocean", 0xFF7FF0FF, 0xFF2BD4F0, 0xFF0FA3C8),
            new Preset("Emerald", 0xFF8CF5B0, 0xFF3BE07A, 0xFF16B458),
            new Preset("Amber", 0xFFFFC27A, 0xFFFF9A2E, 0xFFE8700C),
            new Preset("Rose", 0xFFFFA3D1, 0xFFFF5FAE, 0xFFE0338A),
            new Preset("Violet", 0xFFC9A6FF, 0xFFA070FF, 0xFF7A45E6),
            new Preset("Crimson", 0xFFFF8A8A, 0xFFFF4D57, 0xFFD62835),
    };
    public static String current = "4E";

    /** The preset colours being blended towards; the logo uses these so it is only recoloured once. */
    public static int targetLight = LIGHT, targetMid = MID, targetDeep = DEEP;
    private static int fromLight = LIGHT, fromMid = MID, fromDeep = DEEP;
    private static float blend = 1f;

    public static void apply(String name) {
        for (Preset p : PRESETS) if (p.name.equalsIgnoreCase(name)) {
            // switching theme crossfades every accent in the client over a third of a second
            fromLight = LIGHT; fromMid = MID; fromDeep = DEEP;
            targetLight = p.light; targetMid = p.mid; targetDeep = p.deep;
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
        if (blend >= 1f) { LIGHT = targetLight; MID = targetMid; DEEP = targetDeep; }
        ROW_ON = withAlpha(MID, 0x24);
        // dark tint of the accent for icons drawn on top of it
        ON_ACCENT = lerp(0xFF000000, MID, 0.14) | 0xFF000000;
    }

    public static final int PANEL_BG = 0xB4141519;
    public static final int PANEL_BORDER = 0x1FFFFFFF;
    public static final int ROW_BG = 0x0AFFFFFF;
    public static final int ROW_HOVER = 0x16FFFFFF;
    public static final int LABEL = 0xFFD2D3D8;
    public static final int SUB = 0xFF8B8C94;
    public static final int MODULE_BG = 0xD01A1A1A;
    public static final int MODULE_HOVER = 0xD0262626;
    public static final int SETTING_BG = 0xD0101010;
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
