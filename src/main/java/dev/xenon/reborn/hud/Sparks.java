package dev.xenon.reborn.hud;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.Fireflies;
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
 * Our own glowing particles, simulated every frame and drawn as additive light: hit sparks, embers, kill bursts
 * and fireflies. Unlike vanilla particles they take the theme colour, leave light streaks and fade smoothly.
 */
public final class Sparks {
    private Sparks() {}

    private static final class P {
        double x, y, z, vx, vy, vz, gravity, drag;
        float age, life, size;
        int color;
        boolean streak;
    }

    private static final class Fly {
        double x, y, z, vx, vy, vz, phase, rate;
        float fade, alive;
        int color;
    }

    private static final List<P> PS = new ArrayList<>();
    private static final List<Fly> FLIES = new ArrayList<>();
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

    public static void clear() { PS.clear(); FLIES.clear(); }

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
        flies(ms, vc, cam, dt);
    }

    // ------------------------------------------------------------------ fireflies

    private static void flies(MatrixStack ms, VertexConsumer vc, Vec3d cam, float dt) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Fireflies ff = ModuleManager.get(Fireflies.class);
        if (mc.player == null || mc.world == null) { FLIES.clear(); return; }
        boolean on = ff.isEnabled();
        double r = ff.range.get();
        int want = on ? ff.amount.get().intValue() * 6 : 0;
        Vec3d me = mc.player.getEntityPos();
        long alive = FLIES.stream().filter(f -> f.alive > 0).count();
        for (int tries = 0; alive < want && tries < 6; tries++) { // a few new ones a frame, only in open air
            Vec3d p = me.add((rnd() * 2 - 1) * r, rnd() * 4 - 0.5, (rnd() * 2 - 1) * r);
            if (!mc.world.getBlockState(BlockPos.ofFloored(p)).getCollisionShape(mc.world, BlockPos.ofFloored(p)).isEmpty()) continue;
            Fly f = new Fly();
            f.x = p.x; f.y = p.y; f.z = p.z;
            f.phase = rnd() * Math.PI * 2;
            f.rate = 1.2 + rnd() * 1.6;
            f.alive = 1;
            f.color = rnd() < 0.7 ? Theme.lerp(Theme.LIGHT, 0xFFFFFFFF, 0.15f) : 0xFFFFE6A0; // mostly theme, some warm
            FLIES.add(f);
            alive++;
        }
        double t = System.nanoTime() / 1e9;
        long excess = alive - want; // too many (the amount was lowered): the oldest fade away
        for (Iterator<Fly> it = FLIES.iterator(); it.hasNext(); ) {
            Fly f = it.next();
            if (f.alive > 0 && excess > 0) { f.alive = 0; excess--; }
            if (Math.abs(f.x - me.x) > r * 1.3 || Math.abs(f.z - me.z) > r * 1.3 || Math.abs(f.y - me.y) > 8) f.alive = 0; // left behind
            f.fade += (f.alive - f.fade) * (1 - (float) Math.exp(-2.5 * dt));
            if (f.alive == 0 && f.fade < 0.02f) { it.remove(); continue; }
            // wander: velocity drifts randomly, stays slow, and bounces off blocks
            f.vx += (rnd() - 0.5) * 3 * dt; f.vy += (rnd() - 0.5) * 2 * dt; f.vz += (rnd() - 0.5) * 3 * dt;
            double sp = Math.sqrt(f.vx * f.vx + f.vy * f.vy + f.vz * f.vz);
            if (sp > 0.7) { f.vx *= 0.7 / sp; f.vy *= 0.7 / sp; f.vz *= 0.7 / sp; }
            double nx = f.x + f.vx * dt, ny = f.y + f.vy * dt, nz = f.z + f.vz * dt;
            BlockPos np = BlockPos.ofFloored(nx, ny, nz);
            if (!mc.world.getBlockState(np).getCollisionShape(mc.world, np).isEmpty()) { f.vx = -f.vx; f.vy = Math.abs(f.vy) + 0.1; f.vz = -f.vz; }
            else { f.x = nx; f.y = ny; f.z = nz; }
            // a slow glow with a short brighter blink
            double s = 0.5 + 0.5 * Math.sin(t * f.rate + f.phase);
            float b = (float) (0.25 + 0.75 * s * s * s) * f.fade;
            Vec3d p = new Vec3d(f.x, f.y, f.z);
            WorldRender.glowDot(ms, vc, cam, p, 0.32, glow(f.color, b * 0.35f));
            WorldRender.glowDot(ms, vc, cam, p, 0.06, glow(0xFFFFFFFF, b * 0.9f));
        }
    }

    private static int glow(int rgb, float a) { return Theme.withAlpha(rgb, Math.max(0, Math.min(255, (int) (255 * a)))); }
}
