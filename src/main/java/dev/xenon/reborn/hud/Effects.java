package dev.xenon.reborn.hud;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.*;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.WorldRender;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/**
 * World-space visual effects. Each effect is drawn in passes: additive glow quads first (soft light),
 * then crisp lines on top for a clean edge.
 */
public final class Effects {
    private Effects() {}

    private record Wave(Vec3d pos, long start, long life, float radius, boolean jump) {}
    /** One ground block touched by a shockwave: its top face and horizontal distance from the centre. */
    private record Surface(int x, int y, int z, double top, double dist, int faces) {}
    // exposed-face bits
    private static final int F_UP = 1, F_N = 2, F_S = 4, F_W = 8, F_E = 16;
    private record BlockWave(List<Surface> blocks, long start, long life, double radius, double trail) {}
    private static final List<BlockWave> BLOCK_WAVES = new ArrayList<>();

    // combat feedback
    public static long lastHitTime;
    public record DamageNum(Vec3d pos, float amount, long time) {}
    public static final List<DamageNum> DAMAGE = new ArrayList<>();
    private static final java.util.Map<LivingEntity, float[]> TRACKED = new java.util.HashMap<>(); // {health, untilMillis}
    private record Pop(Entity entity, long time) {}
    private static final List<Pop> POPS = new ArrayList<>();

    public static void popBurst(Entity e) { POPS.add(new Pop(e, System.currentTimeMillis())); }

    // kills of things you hit: where, how tall, when
    private record Kill(Vec3d pos, double height, long time) {}
    private static final List<Kill> KILLS = new ArrayList<>();
    public static long lastKillTime;

    private static final List<Wave> WAVES = new ArrayList<>();
    private static Entity lastTarget;
    private static long lastTargetTime;
    private static boolean wasOnGround = true;

    // ------------------------------------------------------------------ triggers

    public static void onAttack(Entity target) {
        MinecraftClient mc = MinecraftClient.getInstance();
        lastTarget = target;
        lastTargetTime = System.currentTimeMillis();
        lastHitTime = lastTargetTime;
        if (target instanceof LivingEntity le) TRACKED.put(le, new float[]{le.getHealth(), lastTargetTime + 1500});
        Shockwave sw = ModuleManager.get(Shockwave.class);
        if (sw.isEnabled() && sw.onHit.get()) {
            boolean crystal = target instanceof EndCrystalEntity;
            spawnBlockWave(mc, target.getEntityPos(), sw, crystal ? 1f : 0.55f);
        }
        HitParticles hp = ModuleManager.get(HitParticles.class);
        if (hp.isEnabled() && mc.world != null && mc.player != null && target instanceof LivingEntity && hp.type.is("Sparks")) {
            // our own sparks, thrown back towards you from the side you hit; a falling (critical) hit throws more and hotter ones
            Vec3d center = target.getEntityPos().add(0, target.getHeight() * 0.6, 0);
            Vec3d toMe = mc.player.getEyePos().subtract(center).normalize();
            boolean crit = mc.player.fallDistance > 0 && !mc.player.isOnGround();
            int n = (int) Math.round(hp.amount.get() * (crit ? 2.2 : 1.5));
            Sparks.burst(center.add(toMe.multiply(target.getWidth() * 0.5)), toMe, n, crit ? 7.5 : 5.5,
                    crit ? 0xFFFFE08A : Theme.LIGHT, crit ? 0xFFFFFFFF : Theme.MID, crit ? 0.06f : 0.05f);
        } else if (hp.isEnabled() && mc.world != null && mc.player != null && target instanceof LivingEntity) {
            ParticleEffect type = switch (hp.type.get()) {
                case "Totem" -> ParticleTypes.TOTEM_OF_UNDYING;
                case "Hearts" -> ParticleTypes.HEART;
                case "Flame" -> ParticleTypes.FLAME;
                case "Glow" -> ParticleTypes.GLOW;
                default -> ParticleTypes.CRIT;
            };
            // burst from the side of the target facing you, spraying outward in a sphere
            Vec3d center = target.getEntityPos().add(0, target.getHeight() * 0.6, 0);
            Vec3d toMe = mc.player.getEyePos().subtract(center).normalize().multiply(target.getWidth() * 0.5);
            Vec3d origin = center.add(toMe);
            double speed = type == ParticleTypes.HEART ? 0.08 : 0.35;
            for (int i = 0; i < hp.amount.get(); i++) {
                double u = Math.random() * 2 - 1, th = Math.random() * Math.PI * 2, k = Math.sqrt(1 - u * u);
                Vec3d dir = new Vec3d(k * Math.cos(th), Math.abs(u) * 0.8 + 0.2, k * Math.sin(th));
                double v = speed * (0.5 + Math.random() * 0.7);
                mc.world.addParticleClient(type, origin.x, origin.y, origin.z, dir.x * v, dir.y * v, dir.z * v);
            }
        }
    }

    /** Feet position snapped onto the block surface so rings sit on the ground. */
    private static Vec3d groundUnder(Entity e) {
        return e.getEntityPos().add(0, 0.03, 0);
    }

    public static void tick(MinecraftClient mc) {
        if (mc.player == null) { WAVES.clear(); BLOCK_WAVES.clear(); TRACKED.clear(); DAMAGE.clear(); POPS.clear(); KILLS.clear(); Sparks.clear(); return; }
        trackDamage(mc);
        boolean onGround = mc.player.isOnGround();
        JumpCircles jc = ModuleManager.get(JumpCircles.class);
        boolean jumped = wasOnGround && !onGround && mc.player.getVelocity().y > 0.1;
        if (jumped && jc.isEnabled())
            WAVES.add(new Wave(groundUnder(mc.player), System.currentTimeMillis(), 1100, jc.radius.get().floatValue(), true));
        Shockwave sw = ModuleManager.get(Shockwave.class);
        if (jumped && sw.isEnabled() && sw.onJump.get()) spawnBlockWave(mc, mc.player.getEntityPos(), sw, 1f);
        wasOnGround = onGround;
    }

    /** Finds the walkable top surface of every block column within the radius. */
    private static void spawnBlockWave(MinecraftClient mc, Vec3d origin, Shockwave sw, float sizeMul) {
        if (mc.world == null) return;
        double radius = sw.radius.get() * sizeMul;
        int r = (int) Math.ceil(radius), oy = (int) Math.floor(origin.y + 0.01);
        List<Surface> out = new ArrayList<>();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int bx = (int) Math.floor(origin.x) + dx, bz = (int) Math.floor(origin.z) + dz;
            double dist = Math.hypot(bx + 0.5 - origin.x, bz + 0.5 - origin.z);
            if (dist > radius) continue;
            for (int y = oy + 2; y >= oy - 4; y--) {
                pos.set(bx, y, bz);
                BlockState st = mc.world.getBlockState(pos);
                if (st.isAir()) continue;
                VoxelShape shape = st.getCollisionShape(mc.world, pos);
                if (shape.isEmpty()) continue;
                pos.set(bx, y + 1, bz);
                if (!mc.world.getBlockState(pos).getCollisionShape(mc.world, pos).isEmpty()) break; // covered: no surface here
                int faces = F_UP;
                BlockPos self = new BlockPos(bx, y, bz);
                if (open(mc, self, Direction.NORTH)) faces |= F_N;
                if (open(mc, self, Direction.SOUTH)) faces |= F_S;
                if (open(mc, self, Direction.WEST)) faces |= F_W;
                if (open(mc, self, Direction.EAST)) faces |= F_E;
                out.add(new Surface(bx, y, bz, shape.getMax(Direction.Axis.Y), dist + Math.random() * 1.2, faces));
                break;
            }
        }
        if (!out.isEmpty()) BLOCK_WAVES.add(new BlockWave(out, System.currentTimeMillis(),
                (long) (sw.duration.get() * Math.max(0.6, sizeMul)), radius, sw.trail.get()));
    }

    /** A side of a block is visible only if the neighbour on that side doesn't cover it. */
    private static boolean open(MinecraftClient mc, BlockPos pos, Direction d) {
        BlockPos n = pos.offset(d);
        return !mc.world.getBlockState(n).isSideSolidFullSquare(mc.world, n, d.getOpposite());
    }

    /**
     * Corners of the faces to light on a block, pushed out a hair so they don't z-fight. Normally that is just the
     * top, lying flat on the surface; with Lift Blocks ({@code rise} above 0) the tile floats up and bares its sides.
     */
    private static List<Vec3d[]> faces(Surface b, double rise) {
        double e = 0.004;
        boolean lifted = rise > 0.003;
        int fl = lifted ? F_UP | F_N | F_S | F_W | F_E : F_UP;
        double x0 = b.x - e, x1 = b.x + 1 + e, z0 = b.z - e, z1 = b.z + 1 + e, y0 = b.y + rise, y1 = b.y + b.top + e + rise;
        List<Vec3d[]> f = new ArrayList<>(5);
        if ((fl & F_UP) != 0) f.add(new Vec3d[]{new Vec3d(x0, y1, z0), new Vec3d(x1, y1, z0), new Vec3d(x1, y1, z1), new Vec3d(x0, y1, z1)});
        if ((fl & F_N) != 0) f.add(new Vec3d[]{new Vec3d(x0, y0, z0), new Vec3d(x1, y0, z0), new Vec3d(x1, y1, z0), new Vec3d(x0, y1, z0)});
        if ((fl & F_S) != 0) f.add(new Vec3d[]{new Vec3d(x1, y0, z1), new Vec3d(x0, y0, z1), new Vec3d(x0, y1, z1), new Vec3d(x1, y1, z1)});
        if ((fl & F_W) != 0) f.add(new Vec3d[]{new Vec3d(x0, y0, z1), new Vec3d(x0, y0, z0), new Vec3d(x0, y1, z0), new Vec3d(x0, y1, z1)});
        if ((fl & F_E) != 0) f.add(new Vec3d[]{new Vec3d(x1, y0, z0), new Vec3d(x1, y0, z1), new Vec3d(x1, y1, z1), new Vec3d(x1, y1, z0)});
        return f;
    }

    /** Turns health drops of recently-hit entities into damage numbers, and deaths into kill effects. */
    private static void trackDamage(MinecraftClient mc) {
        long now = System.currentTimeMillis();
        boolean nums = ModuleManager.get(DamageNumbers.class).isEnabled();
        var it = TRACKED.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            LivingEntity le = e.getKey();
            float[] st = e.getValue();
            float hp = le.isAlive() ? le.getHealth() : 0;
            if (hp < st[0] - 0.05f) {
                if (nums) DAMAGE.add(new DamageNum(le.getEntityPos().add((Math.random() - 0.5) * 0.6, le.getHeight() * 0.8, (Math.random() - 0.5) * 0.6), st[0] - hp, now));
                st[0] = hp;
            }
            if (!le.isAlive() || le.isDead()) {
                onKill(mc, le, now);
                it.remove();
            } else if (now > st[1]) it.remove();
        }
        DAMAGE.removeIf(d -> now - d.time > 1000);
        POPS.removeIf(p -> now - p.time > 900);
        KILLS.removeIf(k -> now - k.time > 1500);
    }

    private static void onKill(MinecraftClient mc, LivingEntity le, long now) {
        lastKillTime = now;
        KillEffects ke = ModuleManager.get(KillEffects.class);
        if (!ke.isEnabled()) return;
        Vec3d at = le.getEntityPos();
        KILLS.add(new Kill(at, le.getHeight(), now));
        if (ke.sparks.get()) {
            Sparks.burst(at.add(0, le.getHeight() * 0.5, 0), new Vec3d(0, 1, 0), 34, 7, Theme.LIGHT, 0xFFFFFFFF, 0.06f);
            for (int i = 0; i < 14; i++)
                Sparks.ember(at.add((Math.random() - 0.5) * le.getWidth(), Math.random() * le.getHeight(), (Math.random() - 0.5) * le.getWidth()), Theme.lerp(Theme.LIGHT, Theme.MID, (float) Math.random()));
        }
    }

    // ------------------------------------------------------------------ easing

    private static double easeOutCubic(double t) { return 1 - Math.pow(1 - t, 3); }
    private static double easeOutQuint(double t) { return 1 - Math.pow(1 - t, 5); }

    // ------------------------------------------------------------------ rendering

    /** Pass 0: alpha-blended tint on the top face of every block the shockwave is passing over. */
    public static void renderFill(MatrixStack ms, VertexConsumer vc, Vec3d cam) {
        long now = System.currentTimeMillis();
        MinecraftClient mc = MinecraftClient.getInstance();
        Box ov = animateOverlay(mc);
        BlockOverlay bo = ModuleManager.get(BlockOverlay.class);
        if (ov != null && bo.fill.get()) {
            // a soft tint, stronger at the base; while mining, a square grows from the middle of every face
            WorldRender.boxFill(ms, vc, cam, ov, Theme.withAlpha(Theme.MID, Math.round(0x34 * ovFade)), Theme.withAlpha(Theme.LIGHT, Math.round(0x0E * ovFade)));
            if (ovProg > 0.005f && bo.progress.get())
                growFaces(ms, vc, cam, ov, easeOutCubic(ovProg), Theme.withAlpha(Theme.lerp(Theme.MID, Theme.LIGHT, ovProg), Math.round((0x48 + 0x50 * ovProg) * ovFade)));
        }
        HoleESP he = ModuleManager.get(HoleESP.class);
        if (he.isEnabled()) for (HoleESP.Hole h : he.holes) {
            int c = Theme.withAlpha(h.bedrock() ? 0xFF3BE07A : Theme.MID, 0x48);
            WorldRender.boxFill(ms, vc, cam, new Box(h.pos()).withMaxY(h.pos().getY() + 0.02), c);
        }
        Shockwave sw = ModuleManager.get(Shockwave.class);
        for (BlockWave w : BLOCK_WAVES) {
            double t = (now - w.start) / (double) w.life, fr = front(w, t);
            for (Surface b : w.blocks) {
                float k = intensity(w, b, t);
                double rise = rise(sw, w, b, t);
                if (k <= 0.01f && rise <= 0.003) continue;
                float h = heat(fr, b); // white-hot right at the wave front
                if (rise > 0.01 && (b.faces & F_UP) != 0) { // the lifted tile casts a soft shadow on the block it left
                    double y = b.y + b.top + 0.003;
                    int sh = Theme.withAlpha(0xFF000000, (int) (110 * Math.min(1, rise / 0.35) * (1 - t)));
                    WorldRender.quad(ms, vc, cam, new Vec3d(b.x, y, b.z), sh, new Vec3d(b.x + 1, y, b.z), sh,
                            new Vec3d(b.x + 1, y, b.z + 1), sh, new Vec3d(b.x, y, b.z + 1), sh);
                }
                int base = Theme.lerp(Theme.LIGHT, Theme.MID, (float) Math.min(1, b.dist / w.radius));
                float kk = Math.max(k, rise > 0.003 ? 0.6f * (float) (1 - t) : 0);
                // risen tiles keep more of the theme colour so a whole ring of them doesn't wash out to white
                int c = glow(Theme.lerp(base, 0xFFFFFFFF, h * (rise > 0.003 ? 0.2f : 0.5f)), kk * (0.2f + 0.1f * h + (rise > 0.003 ? 0.14f : 0)));
                for (Vec3d[] f : faces(b, rise)) WorldRender.quad(ms, vc, cam, f[0], c, f[1], c, f[2], c, f[3], c);
            }
        }
    }

    /** Pass 1: additive glow quads, depth tested. */
    public static void renderGlow(MatrixStack ms, VertexConsumer vc, Vec3d cam, float td) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();
        WAVES.removeIf(w -> now - w.start > w.life);

        for (Wave w : WAVES) {
            double t = (now - w.start) / (double) w.life;
            if (w.jump) jumpGlow(ms, vc, cam, w, t, now);
            else shockGlow(ms, vc, cam, w, t);
        }
        BLOCK_WAVES.removeIf(w -> now - w.start > w.life);
        Shockwave sw = ModuleManager.get(Shockwave.class);
        boolean pillars = sw.pillars.get();
        for (BlockWave w : BLOCK_WAVES) {
            double t = (now - w.start) / (double) w.life, fr = front(w, t);
            for (Surface b : w.blocks) {
                double rise = rise(sw, w, b, t);
                float k = Math.max(intensity(w, b, t), rise > 0.003 ? 0.6f * (float) (1 - t) : 0);
                if (k <= 0.01f) continue;
                float h = heat(fr, b);
                double lift = rise > 0.003 ? rise : 0;
                int c = Theme.lerp(Theme.lerp(Theme.LIGHT, Theme.DEEP, (float) Math.min(1, b.dist / w.radius)), 0xFFFFFFFF, h * (rise > 0.003 ? 0.25f : 0.55f));
                int rim = glow(c, k * 0.55f + h * 0.2f);
                if (h > 0.85f && Math.random() < 0.03) // embers kicked up by the front
                    Sparks.ember(new Vec3d(b.x + Math.random(), b.y + b.top + lift + 0.05, b.z + Math.random()), Theme.lerp(Theme.LIGHT, 0xFFFFFFFF, 0.3f));
                for (Vec3d[] f : faces(b, rise)) { // glowing rim: bright at the edges, fading toward the face centre
                    Vec3d mid = f[0].add(f[1]).add(f[2]).add(f[3]).multiply(0.25);
                    Vec3d[] in = new Vec3d[4];
                    for (int q = 0; q < 4; q++) in[q] = f[q].lerp(mid, 0.3);
                    for (int q = 0; q < 4; q++) {
                        int n = (q + 1) % 4;
                        WorldRender.quad(ms, vc, cam, f[q], rim, f[n], rim, in[n], 0, in[q], 0);
                    }
                }
                double y = b.y + b.top + 0.005 + lift;
                Vec3d p00 = new Vec3d(b.x, y, b.z), p10 = new Vec3d(b.x + 1, y, b.z),
                        p11 = new Vec3d(b.x + 1, y, b.z + 1), p01 = new Vec3d(b.x, y, b.z + 1);
                if (pillars) {
                    double hgt = 0.45 * k;
                    int base = glow(c, k * 0.3f);
                    Vec3d up = new Vec3d(0, hgt, 0);
                    WorldRender.quad(ms, vc, cam, p00, base, p10, base, p10.add(up), 0, p00.add(up), 0);
                    WorldRender.quad(ms, vc, cam, p10, base, p11, base, p11.add(up), 0, p10.add(up), 0);
                    WorldRender.quad(ms, vc, cam, p11, base, p01, base, p01.add(up), 0, p11.add(up), 0);
                    WorldRender.quad(ms, vc, cam, p01, base, p00, base, p00.add(up), 0, p01.add(up), 0);
                }
            }
        }

        renderExtrasGlow(ms, vc, cam, td, now);

    }

    private static void shockGlow(MatrixStack ms, VertexConsumer vc, Vec3d cam, Wave w, double t) {
        // primary wave + two softer echoes
        for (int k = 0; k < 3; k++) {
            double tt = t - k * 0.14;
            if (tt <= 0 || tt >= 1) continue;
            double r = w.radius * easeOutQuint(tt) * (1 - k * 0.12);
            float fade = (float) Math.pow(1 - tt, 1.6) * (k == 0 ? 0.55f : 0.25f);
            double thick = 0.12 + 0.35 * (1 - tt);
            int peak = glow(Theme.lerp(Theme.LIGHT, Theme.DEEP, tt), fade);
            WorldRender.band(ms, vc, cam, w.pos, Math.max(0, r - thick), r, 0, peak);                 // soft inside
            WorldRender.band(ms, vc, cam, w.pos, r, r + thick * 0.35, peak, 0);                        // short falloff outside
        }
        // brief flash disc at the centre
        if (t < 0.25) {
            float f = (float) (1 - t / 0.25);
            WorldRender.band(ms, vc, cam, w.pos, 0, w.radius * 0.35 * (0.6 + t), glow(Theme.LIGHT, f * 0.35f), 0);
        }
    }

    private static void jumpGlow(MatrixStack ms, VertexConsumer vc, Vec3d cam, Wave w, double t, long now) {
        double r = w.radius * (0.35 + 0.65 * easeOutCubic(t));
        float fade = (float) Math.pow(1 - t, 1.5);
        // a faint fill that brightens towards the ring, the ring itself, and a softer echo following it out
        WorldRender.band(ms, vc, cam, w.pos, 0, r, 0, glow(Theme.MID, fade * 0.14f));
        glowRing(ms, vc, cam, w.pos, r, fade, Theme.MID);
        double t2 = t - 0.12;
        if (t2 > 0) glowRing(ms, vc, cam, w.pos.add(0, 0.002, 0), w.radius * (0.35 + 0.65 * easeOutCubic(t2)) * 0.8, fade * 0.4f, Theme.LIGHT);
        // two bright arcs sweeping round the ring
        double spin = (w.start % 997) / 997.0 * Math.PI * 2 + t * 3.4;
        for (int k = 0; k < 2; k++) arcGlow(ms, vc, cam, w.pos.add(0, 0.004, 0), r, 0.07, spin + k * Math.PI, 1.1, 0xFFFFFFFF, fade);
    }

    /** A glowing arc on the ground: bright at its head ({@code start}), fading out along {@code len} radians behind it. */
    private static void arcGlow(MatrixStack ms, VertexConsumer vc, Vec3d cam, Vec3d c, double r, double w, double start, double len, int tint, float a) {
        int seg = 24;
        for (int i = 0; i < seg; i++) {
            double f0 = i / (double) seg, f1 = (i + 1) / (double) seg;
            double a0 = start - len * f0, a1 = start - len * f1;
            int c0 = glow(tint, a * (float) Math.pow(1 - f0, 2)), c1 = glow(tint, a * (float) Math.pow(1 - f1, 2));
            Vec3d d0 = new Vec3d(Math.cos(a0), 0, Math.sin(a0)), d1 = new Vec3d(Math.cos(a1), 0, Math.sin(a1));
            WorldRender.quad(ms, vc, cam, c.add(d0.multiply(r - w)), c0, c.add(d0.multiply(r + w)), c0, c.add(d1.multiply(r + w)), c1, c.add(d1.multiply(r - w)), c1);
        }
    }

    /** A ring in any plane (u and v are unit axes of the plane): bloom halo and a white-hot core, like glowRing. */
    private static void tiltedRing(MatrixStack ms, VertexConsumer vc, Vec3d cam, Vec3d c, Vec3d u, Vec3d v, double r, float a, int tint) {
        double[] rs = {r - 0.2, r - 0.035, r, r + 0.035, r + 0.2};
        int[] cs = {0, glow(tint, a * 0.55f), glow(0xFFFFFFFF, a * 0.95f), glow(tint, a * 0.55f), 0};
        int seg = 64;
        for (int i = 0; i < seg; i++) {
            double a0 = Math.PI * 2 * i / seg, a1 = Math.PI * 2 * (i + 1) / seg;
            Vec3d d0 = u.multiply(Math.cos(a0)).add(v.multiply(Math.sin(a0))), d1 = u.multiply(Math.cos(a1)).add(v.multiply(Math.sin(a1)));
            for (int k = 0; k < 4; k++)
                WorldRender.quad(ms, vc, cam, c.add(d0.multiply(rs[k])), cs[k], c.add(d0.multiply(rs[k + 1])), cs[k + 1],
                        c.add(d1.multiply(rs[k + 1])), cs[k + 1], c.add(d1.multiply(rs[k])), cs[k]);
        }
    }

    /** Bloom-style ring: wide soft halo, then a thin white-hot core. Additive. */
    private static void glowRing(MatrixStack ms, VertexConsumer vc, Vec3d cam, Vec3d c, double r, float a, int tint) {
        double halo = 0.32, core = 0.05;
        WorldRender.band(ms, vc, cam, c, Math.max(0, r - halo), r - core, 0, glow(tint, a * 0.55f));
        WorldRender.band(ms, vc, cam, c, r - core, r, glow(tint, a * 0.55f), glow(0xFFFFFFFF, a * 0.95f));
        WorldRender.band(ms, vc, cam, c, r, r + core, glow(0xFFFFFFFF, a * 0.95f), glow(tint, a * 0.55f));
        WorldRender.band(ms, vc, cam, c, r + core, r + halo, glow(tint, a * 0.55f), 0);
    }

    /** A comet streak travelling along a circle: bright head, tail fading out behind it. */
    private static void comet(MatrixStack ms, VertexConsumer vc, Vec3d c, Vec3d cam, double r, double head, double len, double y0, double y1, float a, int tint) {
        int seg = 40;
        double w = 0.07;
        for (int i = 0; i < seg; i++) {
            double f0 = i / (double) seg, f1 = (i + 1) / (double) seg;
            double a0 = head - len * f0, a1 = head - len * f1;
            double h0 = y0 + (y1 - y0) * f0, h1 = y0 + (y1 - y0) * f1;
            float k0 = (float) Math.pow(1 - f0, 2), k1 = (float) Math.pow(1 - f1, 2);
            double wd0 = w * (1 - f0 * 0.7), wd1 = w * (1 - f1 * 0.7);
            Vec3d d0 = new Vec3d(Math.cos(a0), 0, Math.sin(a0)), d1 = new Vec3d(Math.cos(a1), 0, Math.sin(a1));
            Vec3d o0 = c.add(d0.multiply(r + wd0)).add(0, h0, 0), i0 = c.add(d0.multiply(r - wd0)).add(0, h0, 0);
            Vec3d o1 = c.add(d1.multiply(r + wd1)).add(0, h1, 0), i1 = c.add(d1.multiply(r - wd1)).add(0, h1, 0);
            int col0 = glow(Theme.lerp(0xFFFFFFFF, tint, f0), a * k0), col1 = glow(Theme.lerp(0xFFFFFFFF, tint, f1), a * k1);
            WorldRender.quad(ms, vc, cam, i0, col0, o0, col0, o1, col1, i1, col1);
        }
    }

    /** Trails: a soft wide ribbon under a brighter narrow one, tapering and fading towards the tail. */
    private static void renderTrails(MatrixStack ms, VertexConsumer vc, Vec3d cam, float td, Trails tr, long now) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return;
        double life = tr.length.get() * 1000, w = tr.width.get();
        for (var e : tr.trails().entrySet()) {
            Entity ent = mc.world.getEntityById(e.getKey());
            if (ent == null || e.getValue().isEmpty()) continue;
            List<Vec3d> pts = new ArrayList<>();
            List<Long> times = new ArrayList<>();
            for (Trails.Point p : e.getValue()) { pts.add(p.pos()); times.add(p.time()); }
            pts.add(Trails.anchor(ent, ent.getLerpedPos(td))); // the head follows the body smoothly between ticks
            times.add(now);
            if (pts.size() < 2) continue;
            int n = pts.size();
            double[] wide = new double[n], thin = new double[n];
            int[] soft = new int[n], core = new int[n];
            for (int i = 0; i < n; i++) {
                float f = (float) Math.min(1, (now - times.get(i)) / life); // 0 at the head, 1 at the tail
                float k = (float) Math.pow(1 - f, 1.4);
                int c = Theme.lerp(Theme.LIGHT, Theme.DEEP, f);
                wide[i] = w * 2.4 * (0.35 + 0.65 * (1 - f));
                thin[i] = w * (0.25 + 0.75 * (1 - f));
                soft[i] = glow(c, k * 0.22f);
                core[i] = glow(Theme.lerp(c, 0xFFFFFFFF, 0.25f * (1 - f)), k * 0.7f);
            }
            WorldRender.ribbon(ms, vc, cam, pts, wide, soft);
            WorldRender.ribbon(ms, vc, cam, pts, thin, core);
        }
    }

    /** Breadcrumbs: your path as a line, faint where it is old and bright where you just were. */
    public static void renderBreadcrumbs(MatrixStack ms, VertexConsumer vc, Vec3d cam) {
        Breadcrumbs bc = ModuleManager.get(Breadcrumbs.class);
        if (!bc.isEnabled() || bc.points().size() < 2) return;
        int n = bc.points().size(), i = 0;
        Vec3d prev = null;
        for (Vec3d p : bc.points()) {
            i++;
            if (p == Breadcrumbs.GAP) { prev = null; continue; }
            if (prev != null) {
                float f = i / (float) n; // 0 oldest .. 1 newest
                int c = Theme.withAlpha(Theme.lerp(Theme.DEEP, Theme.LIGHT, f), Math.round(70 + 185 * f));
                WorldRender.line(ms, vc, cam, prev, p, c, 2f);
            }
            prev = p;
        }
    }

    private static void renderExtrasGlow(MatrixStack ms, VertexConsumer vc, Vec3d cam, float td, long now) {
        MinecraftClient mc = MinecraftClient.getInstance();
        for (Pop p : POPS) {
            double t = (now - p.time) / 900.0;
            float fade = (float) Math.pow(1 - t, 1.4);
            Vec3d c = p.entity.getLerpedPos(td);
            for (int i = 0; i < 3; i++) {
                double tt = Math.max(0, t - i * 0.12);
                glowRing(ms, vc, cam, c.add(0, p.entity.getHeight() * (0.2 + 0.3 * i), 0), 0.4 + 1.6 * easeOutCubic(tt), fade, 0xFF3BE07A);
            }
        }
        if (ModuleManager.get(Halo.class).isEnabled() && mc.player != null
                && (!mc.options.getPerspective().isFirstPerson() || ModuleManager.get(Freecam.class).active())) {
            // leans with your head, bobs gently, and has three sparks circling it
            double bob = Math.sin(now / 500.0) * 0.03;
            double yaw = Math.toRadians(mc.player.getYaw(td)), tilt = Math.toRadians(Math.max(-25, Math.min(25, mc.player.getPitch(td) * 0.35)));
            Vec3d fwd = new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw)), right = new Vec3d(Math.cos(yaw), 0, Math.sin(yaw));
            Vec3d v = fwd.multiply(Math.cos(tilt)).add(0, -Math.sin(tilt), 0);
            Vec3d head = mc.player.getLerpedPos(td).add(0, mc.player.getHeight() + 0.28 + bob, 0).add(fwd.multiply(Math.sin(tilt) * 0.22));
            tiltedRing(ms, vc, cam, head, right, v, 0.32, 1f, Theme.MID);
            for (int i = 0; i < 3; i++) {
                double a = now / 700.0 + i * Math.PI * 2 / 3;
                Vec3d p = head.add(right.multiply(Math.cos(a) * 0.32)).add(v.multiply(Math.sin(a) * 0.32));
                WorldRender.glowDot(ms, vc, cam, p, 0.09, glow(Theme.LIGHT, 0.5f));
                WorldRender.glowDot(ms, vc, cam, p, 0.03, glow(0xFFFFFFFF, 0.9f));
            }
        }
        KillEffects ke = ModuleManager.get(KillEffects.class);
        for (Kill k : KILLS) {
            double t = (now - k.time) / 1500.0;
            float fade = (float) Math.pow(1 - t, 1.6);
            if (ke.beam.get()) { // a column of light shooting up and thinning out
                double top = 2 + 14 * easeOutCubic(Math.min(1, t * 2.2));
                Vec3d a = k.pos.add(0, 0.05, 0), b = k.pos.add(0, top, 0);
                WorldRender.ribbon(ms, vc, cam, List.of(a, b), new double[]{1.1 * (1 - t * 0.6), 0.3}, new int[]{glow(Theme.DEEP, fade * 0.45f), 0});
                WorldRender.ribbon(ms, vc, cam, List.of(a, b), new double[]{0.2, 0.04}, new int[]{glow(Theme.lerp(Theme.LIGHT, 0xFFFFFFFF, 0.5f), fade * 0.85f), 0});
                WorldRender.glowDot(ms, vc, cam, k.pos.add(0, k.height * 0.5, 0), 1.4 * (1 - t * 0.5), glow(Theme.MID, fade * 0.25f));
            }
            if (ke.ring.get()) {
                glowRing(ms, vc, cam, k.pos.add(0, 0.03, 0), 0.3 + 2.6 * easeOutCubic(t), fade, Theme.MID);
                double t2 = Math.max(0, t - 0.1);
                glowRing(ms, vc, cam, k.pos.add(0, 0.035, 0), 0.2 + 1.7 * easeOutCubic(t2), fade * 0.5f, Theme.LIGHT);
            }
        }
        Sparks.render(ms, vc, cam);
        Trails tr = ModuleManager.get(Trails.class);
        if (tr.isEnabled()) renderTrails(ms, vc, cam, td, tr, now);
        HoleESP he = ModuleManager.get(HoleESP.class);
        if (he.isEnabled()) for (HoleESP.Hole h : he.holes) {
            int c = glow(h.bedrock() ? 0xFF3BE07A : Theme.MID, 0.35f);
            int x = h.pos().getX(), y = h.pos().getY(), z = h.pos().getZ();
            Vec3d a = new Vec3d(x, y, z), b = new Vec3d(x + 1, y, z), cc = new Vec3d(x + 1, y, z + 1), d = new Vec3d(x, y, z + 1), up = new Vec3d(0, 0.6, 0);
            Vec3d[] ring = {a, b, cc, d};
            for (int i = 0; i < 4; i++) { // inner walls, both windings so they show from any side
                Vec3d p0 = ring[i], p1 = ring[(i + 1) % 4];
                WorldRender.quad(ms, vc, cam, p0, c, p1, c, p1.add(up), 0, p0.add(up), 0);
                WorldRender.quad(ms, vc, cam, p0.add(up), 0, p1.add(up), 0, p1, c, p0, c);
            }
        }
    }

    // BlockOverlay animation: the box glides to the next block and fades in and out; break progress is smoothed
    private static Box ovShown;
    private static float ovFade, ovProg;
    private static long ovNanos;

    /** Advances the BlockOverlay animation once per frame and returns the box to draw, or null. */
    private static Box animateOverlay(MinecraftClient mc) {
        long n = System.nanoTime();
        float dt = ovNanos == 0 ? 0f : Math.min(0.1f, (n - ovNanos) / 1e9f);
        ovNanos = n;
        Box target = overlayBox(mc);
        if (target != null) {
            // a short hop glides; a jump across the world (or the first frame) snaps
            if (ovShown == null || ovFade < 0.05f || ovShown.getCenter().squaredDistanceTo(target.getCenter()) > 9) ovShown = target;
            else {
                double k = 1 - Math.exp(-24 * dt);
                ovShown = new Box(ovShown.minX + (target.minX - ovShown.minX) * k, ovShown.minY + (target.minY - ovShown.minY) * k,
                        ovShown.minZ + (target.minZ - ovShown.minZ) * k, ovShown.maxX + (target.maxX - ovShown.maxX) * k,
                        ovShown.maxY + (target.maxY - ovShown.maxY) * k, ovShown.maxZ + (target.maxZ - ovShown.maxZ) * k);
            }
        }
        ovFade += ((target != null ? 1f : 0f) - ovFade) * (1 - (float) Math.exp(-(target != null ? 16 : 10) * dt));
        float prog = target != null ? breakProgress(mc) : 0f;
        ovProg = prog < ovProg - 0.2f ? prog : ovProg + (prog - ovProg) * (1 - (float) Math.exp(-18 * dt)); // a reset snaps back
        if (ovFade < 0.01f) { ovShown = null; ovFade = 0; }
        return ovShown;
    }

    /** A square centred on each face of {@code b}, {@code p} of the face's size, sitting just outside it. */
    private static void growFaces(MatrixStack ms, VertexConsumer vc, Vec3d cam, Box b, double p, int c) {
        double cx = (b.minX + b.maxX) / 2, cy = (b.minY + b.maxY) / 2, cz = (b.minZ + b.maxZ) / 2;
        double hx = b.getLengthX() / 2 * p, hy = b.getLengthY() / 2 * p, hz = b.getLengthZ() / 2 * p, e = 0.004;
        for (double y : new double[]{b.minY - e, b.maxY + e})
            WorldRender.quad(ms, vc, cam, new Vec3d(cx - hx, y, cz - hz), c, new Vec3d(cx + hx, y, cz - hz), c, new Vec3d(cx + hx, y, cz + hz), c, new Vec3d(cx - hx, y, cz + hz), c);
        for (double x : new double[]{b.minX - e, b.maxX + e})
            WorldRender.quad(ms, vc, cam, new Vec3d(x, cy - hy, cz - hz), c, new Vec3d(x, cy - hy, cz + hz), c, new Vec3d(x, cy + hy, cz + hz), c, new Vec3d(x, cy + hy, cz - hz), c);
        for (double z : new double[]{b.minZ - e, b.maxZ + e})
            WorldRender.quad(ms, vc, cam, new Vec3d(cx - hx, cy - hy, z), c, new Vec3d(cx + hx, cy - hy, z), c, new Vec3d(cx + hx, cy + hy, z), c, new Vec3d(cx - hx, cy + hy, z), c);
    }

    /** Outline box of the block under the crosshair, if BlockOverlay is on. */
    private static Box overlayBox(MinecraftClient mc) {
        if (!ModuleManager.get(BlockOverlay.class).isEnabled() || mc.world == null) return null;
        if (!(mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult hit) || hit.getType() != net.minecraft.util.hit.HitResult.Type.BLOCK) return null;
        BlockPos pos = hit.getBlockPos();
        BlockState st = mc.world.getBlockState(pos);
        if (st.isAir()) return null;
        VoxelShape shape = st.getOutlineShape(mc.world, pos);
        if (shape.isEmpty()) return null;
        return shape.getBoundingBox().offset(pos).expand(0.003);
    }

    private static float breakProgress(MinecraftClient mc) {
        var im = mc.interactionManager;
        if (im == null || !im.breakingBlock || !(mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult hit)) return 0;
        return hit.getBlockPos().equals(im.currentBreakingPos) ? Math.min(1, im.currentBreakingProgress) : 0;
    }

    /** How far the shockwave's front has travelled. */
    private static double front(BlockWave w, double t) {
        double tt = Math.min(1, t * 1.6);
        return (w.radius + w.trail) * (1 - (1 - tt) * (1 - tt));
    }

    /** 1 right at the wave front, falling to 0 a block and a half either side. */
    private static float heat(double front, Surface b) { return (float) Math.max(0, 1 - Math.abs(front - b.dist) / 1.4); }

    /**
     * Lift Blocks: how far a block's highlight has risen. Each block starts when the front reaches it, so the near
     * ones go first and the wave rolls outwards; it pops up fast, settles back down, then gives one small bounce.
     */
    private static double rise(Shockwave sw, BlockWave w, Surface b, double t) {
        if (!sw.lift.get()) return 0;
        double span = w.radius + w.trail, reach = Math.min(1, b.dist / span);
        double tb = (1 - Math.sqrt(1 - reach)) / 1.6;          // when the front gets here (inverse of front())
        double x = ((t - tb) * w.life + 40) / 520.0;            // 0..1 over about half a second
        if (x <= 0) return 0;
        double h;
        if (x < 0.3) { double u = x / 0.3; h = 1 - (1 - u) * (1 - u) * (1 - u); }
        else if (x < 1) { double u = (x - 0.3) / 0.7; h = 1 - u * u * (3 - 2 * u); }
        else if (x < 1.45) h = 0.16 * Math.sin((x - 1) / 0.45 * Math.PI);
        else return 0;
        return sw.liftHeight.get() * h * (1 - t * t * t);
    }

    /** How lit a block is: bright as the wave front reaches it, fading over the trail behind the front. */
    private static float intensity(BlockWave w, Surface b, double t) {
        double tt = Math.min(1, t * 1.6);
        double front = (w.radius + w.trail) * (1 - (1 - tt) * (1 - tt)); // ease-out quad: fast start, gentle stop
        double behind = front - b.dist;
        if (behind < -0.6) return 0;
        double k = behind < 0 ? 1 + behind / 0.6 : 1 - behind / w.trail;   // quick fade-in, slow fade-out
        k = Math.max(0, Math.min(1, k));
        double edge = Math.min(1, (w.radius + 1.2 - b.dist) / 1.5 + 0.25);       // soften the outer rim
        double life = 1 - Math.pow(t, 3);
        return (float) (Math.pow(k, 1.4) * Math.max(0, edge) * life);
    }

    /** Pass 2: crisp edge lines, depth tested. */
    public static void renderLines(MatrixStack ms, VertexConsumer vc, Vec3d cam) {
        long now = System.currentTimeMillis();
        MinecraftClient mcl = MinecraftClient.getInstance();
        Box ov = ovShown;
        if (ov != null) {
            WorldRender.glowBox(ms, vc, cam, ov, Theme.withAlpha(Theme.LIGHT, Math.round(240 * ovFade)), 2.2f);
        }
        HoleESP he = ModuleManager.get(HoleESP.class);
        if (he.isEnabled()) for (HoleESP.Hole h : he.holes) {
            int c = Theme.withAlpha(h.bedrock() ? 0xFF3BE07A : Theme.LIGHT, 230);
            WorldRender.glowBox(ms, vc, cam, new Box(h.pos()).withMaxY(h.pos().getY() + 0.02).expand(0.002, 0, 0.002), c, 2f);
        }
        Shockwave sw = ModuleManager.get(Shockwave.class);
        if (sw.outline.get()) for (BlockWave w : BLOCK_WAVES) {
            double t = (now - w.start) / (double) w.life;
            for (Surface b : w.blocks) {
                double rise = rise(sw, w, b, t);
                float k = Math.max(intensity(w, b, t), rise > 0.003 ? 0.7f * (float) (1 - t) : 0);
                if (k <= 0.03f) continue;
                int c = Theme.withAlpha(Theme.lerp(0xFFFFF6B0, Theme.LIGHT, Math.min(1, b.dist / w.radius)), (int) (255 * k));
                for (Vec3d[] f : faces(b, rise))
                    for (int q = 0; q < 4; q++) WorldRender.line(ms, vc, cam, f[q], f[(q + 1) % 4], c, 1.5f);
            }
        }
        if (!ModuleManager.get(Breadcrumbs.class).throughWalls.get()) renderBreadcrumbs(ms, vc, cam);
        for (Wave w : WAVES) {
            double t = (now - w.start) / (double) w.life;
            double r = w.jump ? w.radius * easeOutCubic(t) : w.radius * easeOutQuint(t);
            float fade = (float) Math.pow(1 - t, w.jump ? 1.3 : 1.6);
            if (w.jump) continue;
            ring(ms, vc, cam, w.pos.add(0, 0.01, 0), r, Theme.withAlpha(Theme.LIGHT, (int) (255 * fade)), 3f);
        }
    }

    /** Pass 3: TargetESP, drawn through walls. glow = additive quads, lines = edge. */
    public static void renderTarget(MatrixStack ms, VertexConsumer glow, VertexConsumer lines, Vec3d cam, float td) {
        TargetESP te = ModuleManager.get(TargetESP.class);
        if (!te.isEnabled() || glow == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();
        Entity target = mc.targetedEntity instanceof LivingEntity ? mc.targetedEntity : null;
        if (target == null && lastTarget != null && lastTarget.isAlive() && now - lastTargetTime < 4000) target = lastTarget;
        // fade in and out over real time; keep drawing the previous target while it fades away
        targetFade = dev.xenon.reborn.util.UI.smooth(targetFade, target != null ? 1f : 0f, target != null ? 9f : 7f);
        if (target != null) fadeTarget = target;
        else target = fadeTarget != null && fadeTarget.isAlive() ? fadeTarget : null;
        if (target == null || targetFade < 0.01f) { if (targetFade < 0.01f) fadeTarget = null; return; }
        float fa = dev.xenon.reborn.util.UI.easeOutCubic(targetFade);

        Vec3d base = target.getLerpedPos(td);
        // the orbit speeds up for a moment each time you land a hit, then settles back
        long ns = System.nanoTime();
        double dt = targetNs == 0 ? 0 : Math.min(0.1, (ns - targetNs) / 1e9);
        targetNs = ns;
        float boost = (float) Math.exp(-(now - lastHitTime) / 260.0);
        targetPhase += dt * te.speed.get() * (1 + 2.6 * boost);
        double t = targetPhase;
        double hgt = target.getHeight(), rad = target.getWidth() * 0.8 + 0.15;

        {
            // comets on tilted orbits around the body's centre
            Vec3d c = base.add(0, hgt * 0.55, 0);
            int n = te.comets.get().intValue();
            double or = rad + 0.25;
            for (int k = 0; k < n; k++) {
                double phi = k * Math.PI * 2 / n + t * 0.4, tilt = Math.toRadians(28 + 14 * Math.sin(k * 1.7));
                Vec3d u = new Vec3d(Math.cos(phi), 0, Math.sin(phi));
                Vec3d v = new Vec3d(-Math.sin(phi) * Math.cos(tilt), Math.sin(tilt), Math.cos(phi) * Math.cos(tilt));
                double head = t * 3.2 + k * 2.1;
                List<Vec3d> pts = new ArrayList<>();
                int seg = 44;
                double len = 1.6;
                double[] wh = new double[seg + 1], wc = new double[seg + 1];
                int[] ch = new int[seg + 1], cc = new int[seg + 1];
                for (int i = 0; i <= seg; i++) {
                    double f = 1 - i / (double) seg;            // 0 = tail end, 1 = head
                    double a = head - len * (1 - f);
                    pts.add(c.add(u.multiply(Math.cos(a) * or)).add(v.multiply(Math.sin(a) * or)));
                    float g = (float) (f * f) * fa;
                    wh[i] = 0.2 * (0.25 + 0.75 * f);
                    wc[i] = 0.05 * f;
                    ch[i] = glow(Theme.lerp(Theme.MID, Theme.LIGHT, boost), g * (0.5f + 0.3f * boost));
                    cc[i] = glow(Theme.lerp(Theme.LIGHT, 0xFFFFFFFF, f), g);
                }
                Vec3d tip = pts.get(0);
                java.util.Collections.reverse(pts);
                reverse(wh); reverse(wc); reverse(ch); reverse(cc);
                WorldRender.ribbon(ms, glow, cam, pts, wh, ch);
                WorldRender.ribbon(ms, glow, cam, pts, wc, cc);
                // a soft light on each comet's head, flaring on a hit
                WorldRender.glowDot(ms, glow, cam, tip, 0.2 + 0.14 * boost, glow(Theme.LIGHT, fa * (0.4f + 0.3f * boost)));
                WorldRender.glowDot(ms, glow, cam, tip, 0.06, glow(0xFFFFFFFF, fa));
            }
        }
    }

    private static float targetFade;
    private static Entity fadeTarget;
    private static double targetPhase;
    private static long targetNs;

    private static void reverse(double[] a) { for (int i = 0, j = a.length - 1; i < j; i++, j--) { double x = a[i]; a[i] = a[j]; a[j] = x; } }
    private static void reverse(int[] a) { for (int i = 0, j = a.length - 1; i < j; i++, j--) { int x = a[i]; a[i] = a[j]; a[j] = x; } }

    // ------------------------------------------------------------------ helpers

    /** Colour with alpha scaled 0..1, for the additive glow pipeline. */
    private static int glow(int rgb, float a) { return Theme.withAlpha(rgb, Math.max(0, Math.min(255, (int) (255 * a)))); }

    private static void ring(MatrixStack ms, VertexConsumer vc, Vec3d cam, Vec3d c, double radius, int color, float width) {
        arc(ms, vc, cam, c, radius, 0, Math.PI * 2, color, width);
    }

    private static void arc(MatrixStack ms, VertexConsumer vc, Vec3d cam, Vec3d c, double radius, double start, double length, int color, float width) {
        int seg = Math.max(8, (int) (112 * length / (Math.PI * 2)));
        Vec3d prev = null;
        for (int i = 0; i <= seg; i++) {
            double a = start + length * i / seg;
            Vec3d p = c.add(Math.cos(a) * radius, 0, Math.sin(a) * radius);
            if (prev != null) WorldRender.line(ms, vc, cam, prev, p, color, width);
            prev = p;
        }
    }
}
