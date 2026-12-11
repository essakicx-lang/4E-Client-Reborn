package dev.xenon.reborn.hud;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.CaveAnalyzer;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.UI;
import dev.xenon.reborn.util.WorldRender;
import dev.xenon.reborn.util.cave.CaveMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/** Cave Analyzer in the world: the cave walls, the beams over caves and tunnels, and a line along each tunnel. */
public final class CaveRender {
    private CaveRender() {}

    public static final int TUNNEL = 0xFFFFB13B;
    /** How each face direction is shaded (down, up, north, south, west, east), so the shapes read as 3D. */
    private static final float[] SHADE = {0.55f, 1f, 0.8f, 0.8f, 0.68f, 0.68f};

    private static BufferAllocator alloc;

    public static void render(MatrixStack ms, VertexConsumerProvider vcp, Vec3d cam) {
        CaveAnalyzer ca = ModuleManager.get(CaveAnalyzer.class);
        if (!ca.isEnabled()) return;
        ca.animate(UI.dt);
        CaveMap.Result res = ca.result();
        if (res == null) return;
        if (ca.walls.get() && res.walls().count > 0) walls(ms, cam, ca, res);
        if (ca.beams.get()) beams(ms, vcp, cam, ca);
        if (ca.tunnels.get()) paths(ms, vcp, cam, ca);
    }

    private static void walls(MatrixStack ms, Vec3d cam, CaveAnalyzer ca, CaveMap.Result res) {
        CaveMap.Walls w = res.walls();
        // colour by height: brighter at the top of the scanned range, deep at the bottom; faces shaded by direction.
        // The top stops short of the palest theme colour so walls still read on sand and snow.
        int alpha = (int) (255 * ca.wallOpacity.get());
        int[] palette = new int[32 * 6];
        int high = Theme.lerp(Theme.MID, Theme.LIGHT, 0.35f);
        for (int l = 0; l < 32; l++) {
            int base = Theme.lerp(Theme.DEEP, high, l / 31f);
            for (int f = 0; f < 6; f++) palette[l * 6 + f] = shade(base, SHADE[f]);
        }
        float ox = (float) (res.originX() - cam.x), oy = (float) (res.originY() - cam.y), oz = (float) (res.originZ() - cam.z);
        double reach = ca.range.get() * 16;
        if (alloc == null) alloc = new BufferAllocator(1 << 20);
        BufferBuilder bb = new BufferBuilder(alloc, com.mojang.blaze3d.vertex.VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        MatrixStack.Entry e = ms.peek();
        float[] p = w.pos;
        for (int q = 0; q < w.count; q++) {
            int o = q * 12;
            // fade in from a few blocks away (so the cave you stand in stays clear) and out at the edge of the
            // scanned area, which is measured flat so caves straight below stay visible when you are high up
            float mx = (p[o] + p[o + 6]) / 2 + ox, my = (p[o + 1] + p[o + 7]) / 2 + oy, mz = (p[o + 2] + p[o + 8]) / 2 + oz;
            double flat = mx * mx + mz * mz, dist = Math.sqrt(flat + my * my);
            double f = smooth(4, 14, dist) * (1 - smooth(reach * 0.8, reach * 1.05, Math.sqrt(flat)));
            if (f <= 0.02) continue;
            int c = Theme.withAlpha(palette[w.level[q] * 6 + w.face[q]], (int) (alpha * f));
            bb.vertex(e, p[o] + ox, p[o + 1] + oy, p[o + 2] + oz).color(c);
            bb.vertex(e, p[o + 3] + ox, p[o + 4] + oy, p[o + 5] + oz).color(c);
            bb.vertex(e, p[o + 6] + ox, p[o + 7] + oy, p[o + 8] + oz).color(c);
            bb.vertex(e, p[o + 9] + ox, p[o + 10] + oy, p[o + 11] + oz).color(c);
        }
        BuiltBuffer built = bb.endNullable();
        if (built != null) (ca.behindRock.get() ? WorldRender.FILL_BEHIND : WorldRender.FILL_XRAY).draw(built);
    }

    private static void beams(MatrixStack ms, VertexConsumerProvider vcp, Vec3d cam, CaveAnalyzer ca) {
        List<CaveAnalyzer.Marker> ms2 = ca.markers();
        if (ms2.isEmpty()) return;
        VertexConsumer glow = vcp.getBuffer(WorldRender.GLOW_XRAY);
        double reach = ca.range.get() * 16 * 1.25;
        for (CaveAnalyzer.Marker m : ms2) {
            Vec3d base = new Vec3d(m.x, m.y, m.z);
            double dist = base.distanceTo(cam), flat = Math.hypot(m.x - cam.x, m.z - cam.z);
            // fades out when you are right next to it (or standing in the tunnel) and towards the edge of the range
            float a = m.fade * (float) (smooth(3, 14, dist) * (1 - smooth(reach * 0.75, reach, flat)));
            if (a < 0.01f) continue;
            int col = color(m);
            double height = m.tunnel ? 24 : 40;
            Vec3d top = base.add(0, height, 0);
            // a soft wide glow and a bright thin core, both fading out towards the top
            WorldRender.ribbon(ms, glow, cam, List.of(base, top), new double[]{1.1, 0.5},
                    new int[]{Theme.withAlpha(col, (int) (90 * a)), Theme.withAlpha(col, 0)});
            WorldRender.ribbon(ms, glow, cam, List.of(base, top), new double[]{0.22, 0.12},
                    new int[]{Theme.withAlpha(Theme.lerp(col, 0xFFFFFFFF, 0.35), (int) (230 * a)), Theme.withAlpha(col, 0)});
        }
    }

    private static void paths(MatrixStack ms, VertexConsumerProvider vcp, Vec3d cam, CaveAnalyzer ca) {
        VertexConsumer lines = null;
        for (CaveAnalyzer.Marker m : ca.markers()) {
            if (!m.tunnel || m.fade < 0.01f) continue;
            if (lines == null) lines = vcp.getBuffer(WorldRender.ESP_LINES);
            CaveMap.Tunnel t = m.path;
            double y = t.floorY() + 0.05;
            WorldRender.line(ms, lines, cam, new Vec3d(t.x0(), y, t.z0()), new Vec3d(t.x1(), y, t.z1()),
                    Theme.withAlpha(TUNNEL, (int) (220 * m.fade)), 2.5f);
        }
    }

    public static int color(CaveAnalyzer.Marker m) {
        if (m.tunnel) return TUNNEL;
        return m.closest ? Theme.LIGHT : Theme.MID;
    }

    private static int shade(int c, float k) {
        int r = (int) (((c >> 16) & 255) * k), g = (int) (((c >> 8) & 255) * k), b = (int) ((c & 255) * k);
        return (c & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    /** 0 below a, 1 above b, eased in between. */
    private static double smooth(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }
}
