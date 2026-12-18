package dev.xenon.reborn.hud;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.WorldRender;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Our own glowing particles, simulated every frame and drawn as additive light: hit sparks, embers and kill
 * bursts. Unlike vanilla particles they take the theme colour, leave light streaks and fade smoothly.
 */
public final class Sparks {
    private Sparks() {}

    private static final class P {
        double x, y, z, vx, vy, vz, gravity, drag;
        float age, life, size;
        int color;
        boolean streak;
    }

    private static final List<P> PS = new ArrayList<>();
    private static final int MAX = 700;
    private static long lastNs;

    private static double rnd() { return ThreadLocalRandom.current().nextDouble(); }

    /** One spark. Speeds are in blocks per second. */
    public static void spark(Vec3d at, Vec3d vel, float life, float size, int color, double gravity, double drag, boolean streak) {
        if (PS.size() >= MAX) PS.remove(0);
        P p = new P();
        p.x = at.x; p.y = at.y; p.z = at.z;
        p.vx = vel.x; p.vy = vel.y; p.vz = vel.z;
        p.life = life; p.size = size; p.color = color;
        p.gravity = gravity; p.drag = drag; p.streak = streak;
        PS.add(p);
    }

    /** A burst of streaking sparks from {@code at}, thrown mostly along {@code away} (or every way if null). */
    public static void burst(Vec3d at, Vec3d away, int n, double speed, int c0, int c1, float size) {
        for (int i = 0; i < n; i++) {
            double u = rnd() * 2 - 1, th = rnd() * Math.PI * 2, k = Math.sqrt(1 - u * u);
            Vec3d d = new Vec3d(k * Math.cos(th), u, k * Math.sin(th));
            if (away != null) d = d.add(away.multiply(0.9)).normalize();
            d = new Vec3d(d.x, Math.abs(d.y) * 0.7 + 0.35, d.z);
            double v = speed * (0.45 + rnd() * 0.8);
            spark(at, d.multiply(v), (float) (0.4 + rnd() * 0.45), size * (float) (0.7 + rnd() * 0.6),
                    Theme.lerp(c0, c1, (float) rnd()), 11, 2.2, true);
        }
    }

    /** A slow ember drifting upwards. */
    public static void ember(Vec3d at, int color) {
        spark(at, new Vec3d((rnd() - 0.5) * 0.6, 0.8 + rnd() * 1.2, (rnd() - 0.5) * 0.6), (float) (0.6 + rnd() * 0.6),
                0.05f, color, -0.4, 1.4, false);
    }

    public static void clear() { PS.clear(); }

    /** Steps and draws everything. Call once per frame in an additive, depth-tested layer. */
    public static void render(MatrixStack ms, VertexConsumer vc, Vec3d cam) {
        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0f : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;
        for (Iterator<P> it = PS.iterator(); it.hasNext(); ) {
            P p = it.next();
            p.age += dt;
            if (p.age >= p.life) { it.remove(); continue; }
            double drag = Math.exp(-p.drag * dt);
            p.vy -= p.gravity * dt;
            p.vx *= drag; p.vy *= drag; p.vz *= drag;
            p.x += p.vx * dt; p.y += p.vy * dt; p.z += p.vz * dt;
            float f = 1 - p.age / p.life, a = f * (float) Math.sqrt(f);
            Vec3d head = new Vec3d(p.x, p.y, p.z);
            if (p.streak) {
                double sp = Math.sqrt(p.vx * p.vx + p.vy * p.vy + p.vz * p.vz);
                double len = Math.min(0.55, sp * 0.05);
                if (len > 0.01) {
                    Vec3d tail = head.subtract(new Vec3d(p.vx, p.vy, p.vz).multiply(len / sp));
                    WorldRender.ribbon(ms, vc, cam, List.of(tail, head), new double[]{0, p.size},
                            new int[]{Theme.withAlpha(p.color, 0), glow(Theme.lerp(p.color, 0xFFFFFFFF, 0.4f), a)});
                }
                WorldRender.glowDot(ms, vc, cam, head, p.size * 2.6, glow(p.color, a * 0.45f));
            } else {
                WorldRender.glowDot(ms, vc, cam, head, p.size * 3.2, glow(p.color, a * 0.4f));
                WorldRender.glowDot(ms, vc, cam, head, p.size, glow(Theme.lerp(p.color, 0xFFFFFFFF, 0.6f), a));
            }
        }
    }

    private static int glow(int rgb, float a) { return Theme.withAlpha(rgb, Math.max(0, Math.min(255, (int) (255 * a)))); }
}
