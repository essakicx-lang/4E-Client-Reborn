package dev.xenon.reborn.setting;

/**
 * A colour (RGB, always opaque). The menus show it as a swatch; opened, it has quick picks and hue, saturation and
 * brightness sliders. The sliders are ordinary {@link NumberSetting}s, so they drag like any other slider.
 */
public class ColorSetting extends Setting<Integer> {
    /** Quick picks offered under the swatch, after the setting's own default. */
    public static final int[] PRESETS = {
            0xFFFFFFFF, 0xFFFF4D57, 0xFFFF9A3C, 0xFFFFD84D, 0xFF5EE07A, 0xFF4DE0E0, 0xFF4D8CFF, 0xFF9C6BFF, 0xFFFF6BD0};

    public final int defaultValue;
    public final Channel hue = new Channel("Hue", 360), saturation = new Channel("Saturation", 100), brightness = new Channel("Brightness", 100);

    public ColorSetting(String name, int rgb) {
        super(name, 0xFF000000 | rgb);
        defaultValue = value;
        syncChannels();
    }

    @Override
    public void set(Integer v) {
        if (v == null) return;
        value = 0xFF000000 | v;
        syncChannels();
    }

    public void reset() { set(defaultValue); }

    public String hex() { return String.format(java.util.Locale.ROOT, "#%06X", value & 0xFFFFFF); }

    /** "#RRGGBB" or "RRGGBB"; null if it isn't one. */
    public static Integer parse(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) return null;
        try { return 0xFF000000 | Integer.parseInt(s, 16); } catch (NumberFormatException e) { return null; }
    }

    /** Pure, fully saturated colour for a hue in degrees. */
    public static int hueColor(double deg) { return hsb(deg, 1, 1); }

    public static int hsb(double hueDeg, double s, double b) {
        double h = ((hueDeg % 360) + 360) % 360 / 60.0;
        int i = (int) Math.floor(h);
        double f = h - i, p = b * (1 - s), q = b * (1 - s * f), t = b * (1 - s * (1 - f));
        double r, g, bl;
        switch (i) {
            case 0 -> { r = b; g = t; bl = p; }
            case 1 -> { r = q; g = b; bl = p; }
            case 2 -> { r = p; g = b; bl = t; }
            case 3 -> { r = p; g = q; bl = b; }
            case 4 -> { r = t; g = p; bl = b; }
            default -> { r = b; g = p; bl = q; }
        }
        return 0xFF000000 | (int) Math.round(r * 255) << 16 | (int) Math.round(g * 255) << 8 | (int) Math.round(bl * 255);
    }

    /** The sliders follow the colour; hue is kept when the colour is grey, where it has none. */
    private void syncChannels() {
        double r = (value >> 16 & 0xFF) / 255.0, g = (value >> 8 & 0xFF) / 255.0, b = (value & 0xFF) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        if (d > 1e-6) {
            double h = max == r ? ((g - b) / d) % 6 : max == g ? (b - r) / d + 2 : (r - g) / d + 4;
            hue.raw((h * 60 + 360) % 360);
        }
        if (max > 1e-6) saturation.raw(d / max * 100);
        brightness.raw(max * 100);
    }

    private void fromChannels() {
        value = hsb(hue.get(), saturation.get() / 100, brightness.get() / 100);
    }

    /** One of the three sliders. Moving it changes the colour. */
    public final class Channel extends NumberSetting {
        Channel(String name, double max) { super(name, 0, 0, max, 1); }

        @Override public void set(Double v) { super.set(v); fromChannels(); }

        private void raw(double v) { super.set(v); }

        public ColorSetting owner() { return ColorSetting.this; }
    }
}
