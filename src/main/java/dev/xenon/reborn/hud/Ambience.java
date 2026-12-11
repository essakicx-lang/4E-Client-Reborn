package dev.xenon.reborn.hud;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.WorldRender;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The Ambience module's visuals: aurora curtains on the horizon, circuit-like lines flashing in the sky, screen tint. */
public final class Ambience {
    private Ambience() {}

    private record SkyLine(List<Vec3d> pts, long start, long life) {}
    private static final List<SkyLine> LINES = new ArrayList<>();
    private static final Random RNG = new Random();
    private static long nextLine;

    private static dev.xenon.reborn.module.modules.Ambience mod() {
        return ModuleManager.get(dev.xenon.reborn.module.modules.Ambience.class);
    }

    private static int glow(int rgb, double a) { return Theme.withAlpha(rgb, (int) Math.max(0, Math.min(255, 255 * a))); }

    /** Colour for a point on the sky, following the Colors setting. */
    private static int skyColor(dev.xenon.reborn.module.modules.Ambience m, double angle, double time, int layer) {
        if (m.colors.is("Theme")) return Theme.MID;
        if (m.colors.is("Rainbow")) {
            float hue = (float) ((angle / (Math.PI * 2) + time * 0.03 + layer * 0.08) % 1.0);
            return 0xFF000000 | java.awt.Color.HSBtoRGB(hue < 0 ? hue + 1 : hue, 0.75f, 1f);
        }
        return Theme.gradient(Math.toDegrees(angle) * 3 + time * 40 + layer * 50);
    }

    /** Additive aurora: rings of vertical curtains around the camera whose height and brightness ripple over time. */
    public static void renderAurora(MatrixStack ms, VertexConsumer vc, Vec3d cam) {
        var m = mod();
        if (!m.isEnabled()) return;
        double time = System.currentTimeMillis() / 1000.0;
        if (m.stars.get()) renderStars(ms, vc, cam, m, time);
        if (!m.aurora.get()) return;
        double at = time * m.auroraSpeed.get();
        double b = m.auroraBrightness.get(), hk = m.auroraHeight.get(), dist = m.auroraDistance.get();
        int layers = m.auroraLayers.get().intValue();
        int seg = 220;
        for (int layer = 0; layer < layers; layer++) {
            double r = dist * (1 + layer * 0.12), ph = layer * 1.7;
            // curtains hang from high in the sky down to just above the horizon, fading out at both ends
            double base = cam.y + dist * 0.06 - 4;
            for (int i = 0; i < seg; i++) {
                double a0 = Math.PI * 2 * i / seg, a1 = Math.PI * 2 * (i + 1) / seg;
                double h0 = height(a0, at, ph) * hk * dist / 90, h1 = height(a1, at, ph) * hk * dist / 90;
                double k0 = curtain(a0, at, ph) * b, k1 = curtain(a1, at, ph) * b;
                if (k0 < 0.02 && k1 < 0.02) continue;
                int c0 = skyColor(m, a0, at, layer), c1 = skyColor(m, a1, at, layer);
                // the curtain sways sideways a little with height, like the streaks in the clip
                double sway = Math.sin(a0 * 3 + at * 0.4 + ph) * 0.04;
                Vec3d p0 = new Vec3d(cam.x + Math.cos(a0) * r, base, cam.z + Math.sin(a0) * r);
                Vec3d p1 = new Vec3d(cam.x + Math.cos(a1) * r, base, cam.z + Math.sin(a1) * r);
                Vec3d q0 = new Vec3d(cam.x + Math.cos(a0 + sway) * r, base, cam.z + Math.sin(a0 + sway) * r);
                Vec3d q1 = new Vec3d(cam.x + Math.cos(a1 + sway) * r, base, cam.z + Math.sin(a1 + sway) * r);
                Vec3d m0 = p0.add(0, h0 * 0.22, 0), m1 = p1.add(0, h1 * 0.22, 0);
                Vec3d t0 = q0.add(0, h0, 0), t1 = q1.add(0, h1, 0);
                WorldRender.quad(ms, vc, cam, p0, 0, p1, 0, m1, glow(c1, 0.62 * k1), m0, glow(c0, 0.62 * k0));
                WorldRender.quad(ms, vc, cam, m0, glow(c0, 0.62 * k0), m1, glow(c1, 0.62 * k1), t1, 0, t0, 0);
            }
        }
    }

    /** Brightness across the curtain: broad bright folds made of many thin streaks with dark gaps between them. */
    private static double curtain(double a, double t, double ph) {
        double fold = 0.5 + 0.5 * Math.sin(a * 4 + t * 0.25 + ph) * Math.sin(a * 7 - t * 0.18 + ph * 1.3);
        double streak = 0.5 + 0.5 * Math.sin(a * 151 + Math.sin(a * 9 + t * 0.7) * 3 + ph * 5);
        double fine = 0.5 + 0.5 * Math.sin(a * 397 - t * 0.9 + ph * 3);
        double v = Math.pow(fold, 1.4) * (0.35 + 0.45 * streak + 0.2 * fine);
        return Math.max(0, v);
    }

    private static double height(double a, double t, double ph) {
        return 60 + 22 * Math.sin(a * 5 + t * 0.35 + ph) + 12 * Math.sin(a * 13 - t * 0.6 + ph * 2) + 6 * Math.sin(a * 29 + t * 1.1);
    }

    private static double shimmer(double a, double t, double ph) {
        double v = 0.5 + 0.3 * Math.sin(a * 7 - t * 0.8 + ph) + 0.2 * Math.sin(a * 41 + t * 1.7 + ph) + 0.15 * Math.sin(a * 97 - t * 2.3);
        return Math.max(0.1, v);
    }

    /** Twinkling glow points spread over the upper sky, fixed relative to the camera so they read as distant. */
    private static void renderStars(MatrixStack ms, VertexConsumer vc, Vec3d cam, dev.xenon.reborn.module.modules.Ambience m, double time) {
        int n = m.starCount.get().intValue();
        Random r = new Random(1337);
        double R = 110;
        for (int i = 0; i < n; i++) {
            double az = r.nextDouble() * Math.PI * 2, el = Math.asin(0.15 + r.nextDouble() * 0.85);
            double size = 0.35 + r.nextDouble() * 0.6, phase = r.nextDouble() * 10, speed = 0.6 + r.nextDouble() * 1.8;
            double tw = 0.35 + 0.65 * Math.pow(0.5 + 0.5 * Math.sin(time * speed + phase), 2);
            Vec3d dir = new Vec3d(Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el));
            Vec3d c = cam.add(dir.multiply(R));
            Vec3d right = dir.crossProduct(new Vec3d(0, 1, 0)).normalize(), up = right.crossProduct(dir).normalize();
            int col = r.nextInt(4) == 0 ? 0xFFFFFFFF : skyColor(m, az, time, 0);
            int core = glow(col, 0.85 * tw);
            double h = size * 0.55;
            // soft round dot: bright centre fading to the rim (8-sided fan)
            for (int q = 0; q < 8; q++) {
                double u0 = Math.PI * 2 * q / 8, u1 = Math.PI * 2 * (q + 1) / 8;
                Vec3d e0 = c.add(right.multiply(Math.cos(u0) * h)).add(up.multiply(Math.sin(u0) * h));
                Vec3d e1 = c.add(right.multiply(Math.cos(u1) * h)).add(up.multiply(Math.sin(u1) * h));
                WorldRender.quad(ms, vc, cam, c, core, e0, 0, e1, 0, c, core);
            }
        }
    }

    /** Jagged glowing lines that flash in the sky and fade, with a bright pulse running along them. */
    public static void renderSkyLines(MatrixStack ms, VertexConsumer lines, Vec3d cam) {
        var m = mod();
        long now = System.currentTimeMillis();
        if (!m.isEnabled() || !m.skyLines.get()) { LINES.clear(); return; }
        if (now > nextLine && LINES.size() < m.lineCount.get().intValue()) {
            LINES.add(make(cam, now));
            nextLine = now + (long) ((500 + RNG.nextInt(900)) * 6 / Math.max(1.0, m.lineCount.get()));
        }
        LINES.removeIf(l -> now - l.start > l.life);
        for (SkyLine l : LINES) {
            double t = (now - l.start) / (double) l.life;
            double fade = Math.min(1, t * 6) * Math.min(1, (1 - t) * 3);
            int col = Theme.withAlpha(Theme.LIGHT, (int) (245 * fade));
            float lw = m.lineWidth.get().floatValue();
            // total length so the pulse can travel at constant speed
            double total = 0;
            for (int i = 1; i < l.pts.size(); i++) total += l.pts.get(i).distanceTo(l.pts.get(i - 1));
            double pulseAt = total * Math.min(1, t * 1.4), walked = 0;
            for (int i = 1; i < l.pts.size(); i++) {
                Vec3d a = l.pts.get(i - 1), b = l.pts.get(i);
                double len = a.distanceTo(b);
                if (m.lineGlow.get()) WorldRender.line(ms, lines, cam, a, b, Theme.withAlpha(Theme.MID, (int) (70 * fade)), lw * 3.2f);
                WorldRender.line(ms, lines, cam, a, b, col, lw);
                if (pulseAt >= walked && pulseAt <= walked + len && len > 0) {
                    Vec3d p = a.lerp(b, (pulseAt - walked) / len), dir = b.subtract(a).normalize();
                    WorldRender.line(ms, lines, cam, p.subtract(dir.multiply(3)), p, Theme.withAlpha(0xFFFFFFFF, (int) (255 * fade)), lw * 1.8f);
                }
                walked += len;
            }
        }
    }

    private static SkyLine make(Vec3d cam, long now) {
        double ang = RNG.nextDouble() * Math.PI * 2, dist = 42 + RNG.nextDouble() * 35;
        Vec3d p = new Vec3d(cam.x + Math.cos(ang) * dist, cam.y + 14 + RNG.nextDouble() * 26, cam.z + Math.sin(ang) * dist);
        // travel sideways (tangent to the circle around the player), with right-angle and 45° kinks
        Vec3d tan = new Vec3d(-Math.sin(ang), 0, Math.cos(ang)).multiply(RNG.nextBoolean() ? 1 : -1);
        List<Vec3d> pts = new ArrayList<>();
        pts.add(p);
        int n = 4 + RNG.nextInt(4);
        for (int i = 0; i < n; i++) {
            double len = 4 + RNG.nextDouble() * 9;
            int kind = RNG.nextInt(3);
            Vec3d step = switch (kind) {
                case 0 -> tan.multiply(len);
                case 1 -> tan.multiply(len * 0.7).add(0, (RNG.nextBoolean() ? 1 : -1) * len * 0.7, 0);
                default -> new Vec3d(0, (RNG.nextBoolean() ? 1 : -1) * len * 0.6, 0);
            };
            p = p.add(step);
            pts.add(p);
        }
        return new SkyLine(pts, now, 1600 + RNG.nextInt(1200));
    }

    /** Warm gradient over the top of the screen, like the golden haze in the clips. */
    public static void renderTint(DrawContext ctx) {
        var m = mod();
        if (!m.isEnabled() || m.tint.get() <= 0) return;
        int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        int a = (int) (110 * m.tint.get());
        ctx.fillGradient(0, 0, w, h / 2, Theme.withAlpha(Theme.DEEP, a), Theme.withAlpha(Theme.MID, 0));
        ctx.fillGradient(0, h * 3 / 4, w, h, Theme.withAlpha(Theme.DEEP, 0), Theme.withAlpha(Theme.DEEP, a / 3));
    }
}
