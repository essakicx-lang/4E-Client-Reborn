package dev.xenon.reborn.hud;

import dev.xenon.reborn.XenonClient;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.MeiMeify;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Mei Mei, the "tole tole" cat, as a smooth 3D model: a round head with big glossy eyes, a white muzzle, large ears,
 * a chunky ticked-tabby body, four legs and a curling tail, all built from shaded ellipsoids and tubes over a fur
 * texture painted from photos of her. Units are blocks for Size 1, +Z is forward and y = 0 is the ground.
 */
public final class MeiMeiModel {
    private MeiMeiModel() {}

    private static final Identifier TEX = Identifier.of(XenonClient.MOD_ID, "textures/entity/meimei.png");

    /** A rectangle of the texture atlas (256 x 256). */
    private record Region(float u0, float v0, float u1, float v1) {
        static Region px(int x, int y, int w, int h) { return new Region(x / 256f, y / 256f, (x + w) / 256f, (y + h) / 256f); }
        float u(float t) { return u0 + (u1 - u0) * t; }
        float v(float t) { return v0 + (v1 - v0) * t; }
    }

    private static final Region BODY = Region.px(0, 0, 128, 64), HEAD = Region.px(128, 0, 128, 128),
            EAR_OUT = Region.px(0, 64, 64, 64), EAR_IN = Region.px(64, 64, 64, 64), EYE = Region.px(128, 128, 64, 64),
            NOSE = Region.px(194, 130, 28, 28), PALE = Region.px(226, 130, 28, 28), MUZZLE = Region.px(192, 160, 64, 64),
            LEG = Region.px(0, 128, 64, 64), TAIL = Region.px(64, 128, 64, 64);

    private static VertexConsumer vc;
    private static MatrixStack.Entry entry;
    private static int light, overlay;

    /** Draws every player Mei Meify swaps. Call from the world render pass, before other layers are opened. */
    public static void render(MatrixStack ms, VertexConsumerProvider consumers, Vec3d cam, float td) {
        MinecraftClient mc = MinecraftClient.getInstance();
        MeiMeify mm = ModuleManager.get(MeiMeify.class);
        if (!mm.isEnabled() || mc.world == null) return;
        List<PlayerEntity> who = new ArrayList<>();
        for (PlayerEntity p : mc.world.getPlayers()) {
            if (!mm.applies(p) || p.isSpectator() || (p.isInvisible() && p != mc.player)) continue;
            if (p == mc.player && !mc.gameRenderer.getCamera().isThirdPerson()) continue; // first person: no model
            if (p != mc.player && p.squaredDistanceTo(cam) > 96 * 96) continue;
            who.add(p);
        }
        if (who.isEmpty()) return;
        vc = consumers.getBuffer(RenderLayers.entityCutoutNoCull(TEX));
        for (PlayerEntity p : who) cat(ms, mc, p, cam, td, mm.size.get().floatValue());
    }

    private static void cat(MatrixStack ms, MinecraftClient mc, PlayerEntity p, Vec3d cam, float td, float size) {
        Vec3d pos = p.getLerpedPos(td);
        float bodyYaw = MathHelper.lerpAngleDegrees(td, p.lastBodyYaw, p.bodyYaw);
        float headYaw = MathHelper.lerpAngleDegrees(td, p.lastHeadYaw, p.headYaw);
        float rel = MathHelper.clamp(MathHelper.wrapDegrees(headYaw - bodyYaw), -70, 70);
        float pitch = MathHelper.clamp(p.getPitch(td), -45, 50);
        float swing = p.limbAnimator.getAnimationProgress(td), amp = Math.min(1f, p.limbAnimator.getAmplitude(td));
        float age = p.age + td;
        boolean crouch = p.isInSneakingPose();
        light = WorldRenderer.getLightmapCoordinates(mc.world, BlockPos.ofFloored(pos.x, pos.y + 0.4 * size, pos.z));
        overlay = OverlayTexture.getUv(0f, p.hurtTime > 0);

        ms.push();
        ms.translate(pos.x - cam.x, pos.y - cam.y, pos.z - cam.z);
        ms.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-bodyYaw));
        ms.scale(size, size, size);
        float drop = crouch ? 0.07f : 0f;
        // a little bob while walking, like a trotting cat
        float bob = (float) Math.abs(Math.sin(swing * 0.6662f)) * 0.02f * amp;

        // legs first (they hang from the hips), then everything the legs carry
        leg(ms, 0.105f, 0.31f - drop, 0.19f, swing, amp, 0f, false);
        leg(ms, -0.105f, 0.31f - drop, 0.19f, swing, amp, MathHelper.PI, false);
        leg(ms, 0.12f, 0.31f - drop, -0.25f, swing, amp, MathHelper.PI, true);
        leg(ms, -0.12f, 0.31f - drop, -0.25f, swing, amp, 0f, true);

        ms.push();
        ms.translate(0, bob - drop - 0.03f, 0);
        entry = ms.peek();
        ellipsoid(0, 0.41f, -0.03f, 0.205f, 0.19f, 0.34f, 'Z', BODY);   // body
        ellipsoid(0, 0.45f, 0.19f, 0.175f, 0.18f, 0.17f, 'Y', BODY);    // chunky chest (pale front)
        tail(ms, age, amp);
        head(ms, rel, pitch, age);
        ms.pop();
        ms.pop();
    }

    private static void leg(MatrixStack ms, float x, float y, float z, float swing, float amp, float phase, boolean hind) {
        ms.push();
        ms.translate(x, y, z);
        ms.multiply(RotationAxis.POSITIVE_X.rotation(MathHelper.cos(swing * 0.6662f + phase) * 1.1f * amp));
        entry = ms.peek();
        if (hind) ellipsoid(0, -0.02f, -0.01f, 0.095f, 0.14f, 0.12f, 'Y', LEG); // thigh
        ellipsoid(0, -0.14f, 0.01f, 0.065f, 0.16f, 0.07f, 'Y', LEG);
        ellipsoid(0, -0.29f, 0.035f, 0.068f, 0.035f, 0.08f, 'Y', LEG);   // paw
        ms.pop();
    }

    private static void head(MatrixStack ms, float yaw, float pitch, float age) {
        ms.push();
        ms.translate(0, 0.57f, 0.27f);
        ms.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
        ms.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitch));
        ms.translate(0, 0.1f, 0.09f);
        entry = ms.peek();
        ellipsoid(0, 0, 0, 0.205f, 0.178f, 0.178f, 'Y', HEAD);
        ellipsoid(0, -0.045f, 0.0f, 0.215f, 0.115f, 0.15f, 'Y', HEAD);       // full cheeks
        // white muzzle: two whisker pads and a small chin, with the brick-brown nose on top
        ellipsoid(0.038f, -0.06f, 0.15f, 0.046f, 0.038f, 0.036f, 'Y', MUZZLE);
        ellipsoid(-0.038f, -0.06f, 0.15f, 0.046f, 0.038f, 0.036f, 'Y', MUZZLE);
        ellipsoid(0, -0.098f, 0.132f, 0.04f, 0.028f, 0.034f, 'Y', MUZZLE);
        ellipsoid(0, -0.024f, 0.177f, 0.026f, 0.019f, 0.016f, 'Y', NOSE);
        // big ears, wide apart and tipped slightly out
        for (int s = -1; s <= 1; s += 2) ear(s);
        // big round glossy eyes; a quick blink every few seconds
        float cycle = (age % 90f), blink = cycle < 3f ? 0.12f : 1f;
        for (int s = -1; s <= 1; s += 2) {
            double phi = s * 0.43, theta = 1.40;
            float ex = (float) (Math.sin(theta) * Math.sin(phi)) * 0.205f * 0.86f;
            float ey = (float) Math.cos(theta) * 0.178f * 0.86f + 0.012f;
            float ez = (float) (Math.sin(theta) * Math.cos(phi)) * 0.178f * 0.86f;
            ms.push();
            ms.translate(ex, ey, ez);
            ms.multiply(RotationAxis.POSITIVE_Y.rotation((float) phi * 0.8f));
            ms.multiply(RotationAxis.POSITIVE_X.rotation(-0.12f));
            entry = ms.peek();
            ellipsoid(0, 0, 0, 0.06f, 0.062f, 0.05f, 'Z', EYE);
            ms.pop();
            ms.push();
            ms.translate(ex, ey, ez);
            ms.multiply(RotationAxis.POSITIVE_Y.rotation((float) phi * 0.8f));
            ms.multiply(RotationAxis.POSITIVE_Z.rotation(-s * 0.16f)); // lids slope down towards the outer corners: a sad look
            entry = ms.peek();
            lid(blink);
            ms.pop();
        }
        entry = ms.peek();
        ms.pop();
    }

    /** The upper lid: the front of a slightly bigger sphere above a cut line, so it hides the top of the eye. */
    private static void lid(float open) {
        int rings = 6, segs = 16;
        float r = 0.068f, cut = open < 0.5f ? -r : r * 0.3f; // closed when blinking
        float[][] p = new float[(rings + 1) * (segs + 1)][];
        for (int i = 0; i <= rings; i++) {
            float y = cut + (r - cut) * i / rings, rho = (float) Math.sqrt(Math.max(0, r * r - y * y));
            for (int j = 0; j <= segs; j++) {
                double a = -Math.PI / 2 + Math.PI * j / segs; // front half only
                float x = (float) Math.sin(a) * rho, z = (float) Math.cos(a) * rho * 0.85f;
                p[i * (segs + 1) + j] = new float[]{x, y, z, HEAD.u(0.47f + 0.06f * j / segs), HEAD.v(0.3f), x / r, y / r, z / r};
            }
        }
        for (int i = 0; i < rings; i++) for (int j = 0; j < segs; j++)
            quad(p[i * (segs + 1) + j], p[(i + 1) * (segs + 1) + j], p[(i + 1) * (segs + 1) + j + 1], p[i * (segs + 1) + j + 1]);
    }

    private static void ear(int s) {
        Vector3f tip = new Vector3f(s * 0.165f, 0.305f, -0.015f);
        Vector3f inner = new Vector3f(s * 0.04f, 0.15f, 0.035f), outer = new Vector3f(s * 0.195f, 0.055f, 0.02f);
        Vector3f back = new Vector3f(s * 0.125f, 0.125f, -0.075f);
        tri(inner, outer, tip, EAR_IN);
        tri(inner, tip, back, EAR_OUT);
        tri(tip, outer, back, EAR_OUT);
    }

    private static void tail(MatrixStack ms, float age, float amp) {
        int n = 14;
        List<Vector3f> pts = new ArrayList<>();
        float[] r = new float[n];
        for (int i = 0; i < n; i++) {
            float t = i / (float) (n - 1);
            float sway = (float) Math.sin(age * 0.09f + t * 2.4f) * (0.06f + 0.05f * amp) * t;
            pts.add(new Vector3f(sway, 0.42f - 0.08f * t + 0.22f * t * t * t, -0.34f - 0.42f * t + 0.06f * t * t));
            r[i] = 0.052f - 0.018f * t;
        }
        tube(pts, r, TAIL);
        ellipsoid(pts.get(n - 1).x, pts.get(n - 1).y, pts.get(n - 1).z, r[n - 1], r[n - 1], r[n - 1], 'Y', Region.px(64, 186, 64, 6)); // dark tip
    }

    // ------------------------------------------------------------------ mesh helpers

    private static void vert(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        vc.vertex(entry, x, y, z).color(0xFFFFFFFF).texture(u, v).overlay(overlay).light(light).normal(entry, nx, ny, nz);
    }

    /**
     * An ellipsoid with radii (rx, ry, rz) around (cx, cy, cz). axis 'Y': the texture's top edge is the top pole and
     * u = 0.5 faces forward (+Z). axis 'Z': the top edge is the front pole and u runs round from the top (+Y).
     */
    private static void ellipsoid(float cx, float cy, float cz, float rx, float ry, float rz, char axis, Region reg) {
        int rings = 14, segs = 22;
        float[][] p = new float[(rings + 1) * (segs + 1)][8];
        for (int i = 0; i <= rings; i++) {
            double th = Math.PI * i / rings;
            for (int j = 0; j <= segs; j++) {
                double u = j / (double) segs, ph = axis == 'Y' ? (u - 0.5) * Math.PI * 2 : u * Math.PI * 2;
                double dx, dy, dz;
                if (axis == 'Y') { dx = Math.sin(th) * Math.sin(ph); dy = Math.cos(th); dz = Math.sin(th) * Math.cos(ph); }
                else { dx = Math.sin(th) * Math.sin(ph); dy = Math.sin(th) * Math.cos(ph); dz = Math.cos(th); }
                float nx = (float) (dx / rx), ny = (float) (dy / ry), nz = (float) (dz / rz);
                float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                p[i * (segs + 1) + j] = new float[]{(float) (cx + dx * rx), (float) (cy + dy * ry), (float) (cz + dz * rz),
                        reg.u((float) u), reg.v(i / (float) rings), nx / l, ny / l, nz / l};
            }
        }
        for (int i = 0; i < rings; i++) for (int j = 0; j < segs; j++) {
            quad(p[i * (segs + 1) + j], p[(i + 1) * (segs + 1) + j], p[(i + 1) * (segs + 1) + j + 1], p[i * (segs + 1) + j + 1]);
        }
    }

    private static void quad(float[]... q) { for (float[] a : q) vert(a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7]); }

    /** A flat triangle (sent as a quad with a doubled corner); its texture runs from the base (a, b) to the tip (c). */
    private static void tri(Vector3f a, Vector3f b, Vector3f c, Region reg) {
        Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a)).normalize();
        float[] pa = {a.x, a.y, a.z, reg.u(0), reg.v(0), n.x, n.y, n.z}, pb = {b.x, b.y, b.z, reg.u(1), reg.v(0), n.x, n.y, n.z};
        float[] pc = {c.x, c.y, c.z, reg.u(0.5f), reg.v(1), n.x, n.y, n.z};
        quad(pa, pb, pc, pc);
    }

    /** A round tube through the points with the given radii; the texture runs along it from top (start) to bottom (end). */
    private static void tube(List<Vector3f> pts, float[] radius, Region reg) {
        int n = pts.size(), segs = 14;
        float[][][] ring = new float[n][segs + 1][];
        Vector3f up = new Vector3f(0, 1, 0);
        for (int i = 0; i < n; i++) {
            Vector3f t = new Vector3f(pts.get(Math.min(n - 1, i + 1))).sub(pts.get(Math.max(0, i - 1))).normalize();
            Vector3f side = new Vector3f(t).cross(up);
            if (side.lengthSquared() < 1e-6f) side.set(1, 0, 0);
            side.normalize();
            Vector3f nrm = new Vector3f(side).cross(t).normalize();
            for (int j = 0; j <= segs; j++) {
                double a = Math.PI * 2 * j / segs;
                Vector3f d = new Vector3f(side).mul((float) Math.cos(a)).add(new Vector3f(nrm).mul((float) Math.sin(a)));
                Vector3f p = new Vector3f(d).mul(radius[i]).add(pts.get(i));
                ring[i][j] = new float[]{p.x, p.y, p.z, reg.u(j / (float) segs), reg.v(i / (float) (n - 1)), d.x, d.y, d.z};
            }
        }
        for (int i = 0; i < n - 1; i++) for (int j = 0; j < segs; j++) quad(ring[i][j], ring[i + 1][j], ring[i + 1][j + 1], ring[i][j + 1]);
    }
}
