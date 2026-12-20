package dev.xenon.reborn.hud;

import dev.xenon.reborn.XenonClient;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.MeiMeify;
import dev.xenon.reborn.util.WorldRender;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Mei Mei, the "tole tole" cat, as a smooth 3D model: a round head with big glossy eyes under droopy lids, a white
 * muzzle with whiskers, big cupped ears, a chunky ticked-tabby body with a neck ruff and haunches, jointed legs and a
 * curling tail. Everything is built from shaded ellipsoids and tubes over a fur texture painted from photos of her
 * (tools/meimei_texture.py), with two sparse "fur shell" layers just above the skin so her outline looks soft.
 *
 * <p>She trots with bending knees and elbows, crouches when you sneak, stretches out when you jump, swipes a paw when
 * you hit, sits down with her tail round her paws when you stand still, twitches her ears, blinks and breathes.
 * Units are blocks at Size 1, +Z is forward and y = 0 is the ground.
 */
public final class MeiMeiModel {
    private MeiMeiModel() {}

    private static final Identifier TEX = Identifier.of(XenonClient.MOD_ID, "textures/entity/meimei.png");
    private static final float AW = 512f, AH = 768f;

    /** A rectangle of the texture atlas. */
    private record Region(float u0, float v0, float u1, float v1) {
        static Region px(int x, int y, int w, int h) { return new Region(x / AW, y / AH, (x + w) / AW, (y + h) / AH); }
        float u(float t) { return u0 + (u1 - u0) * t; }
        float v(float t) { return v0 + (v1 - v0) * t; }
        /** The rows of this region between a and b (0..1). */
        Region rows(float a, float b) { return new Region(u0, v(a), u1, v(b)); }
    }

    private static final Region BODY = Region.px(0, 0, 256, 128), FUR = Region.px(0, 128, 256, 128),
            HEAD = Region.px(256, 0, 256, 256), EAR_OUT = Region.px(0, 256, 128, 128), EAR_IN = Region.px(128, 256, 128, 128),
            EYE = Region.px(256, 256, 128, 128), MUZZLE = Region.px(384, 256, 128, 128),
            LEG = Region.px(0, 384, 128, 128), TAIL = Region.px(128, 384, 128, 128),
            NOSE = Region.px(258, 386, 28, 28), WHISKER = Region.px(322, 386, 28, 28), RIM = Region.px(354, 386, 28, 28),
            LINER = Region.px(386, 386, 28, 28), LID = Region.px(416, 384, 64, 64), TIP = Region.px(482, 386, 28, 28);
    private static final Region LEG_TUBE = LEG.rows(0f, 0.82f), PAW = LEG.rows(0.8f, 1f);

    /** The two fur-shell layers over each furry region: the same layout at half size, alpha = single hairs. */
    private static final Map<Region, Region[]> SHELLS = Map.of(
            BODY, new Region[]{Region.px(0, 512, 256, 128), Region.px(0, 640, 256, 128)},
            FUR, new Region[]{Region.px(256, 640, 128, 64), Region.px(256, 704, 128, 64)},
            HEAD, new Region[]{Region.px(256, 512, 128, 128), Region.px(384, 512, 128, 128)},
            LEG, new Region[]{Region.px(384, 640, 64, 64), Region.px(448, 640, 64, 64)},
            TAIL, new Region[]{Region.px(384, 704, 64, 64), Region.px(448, 704, 64, 64)});

    /** Per-player animation state: how far into sitting, jumping and crouching she is, and her ear and eye timers. */
    private static final class Anim {
        float sit, air, crouch, still, earTimer = 2f, earT, blinkTimer = 1.5f, blinkT;
        int earSide = 1;
        long lastNanos;
        boolean purred;
    }

    private static final Map<Integer, Anim> ANIM = new HashMap<>();
    private static final float EAR_TIME = 0.35f, BLINK_TIME = 0.2f;

    private static VertexConsumer vc;
    private static MatrixStack.Entry entry;
    private static int light, overlay;
    private static boolean fluffy;
    private static float tint = 1f;

    /** Draws every player Mei Meify swaps. Call from the world render pass, before other layers are opened. */
    public static void render(MatrixStack ms, VertexConsumerProvider consumers, Vec3d cam, float td) {
        MinecraftClient mc = MinecraftClient.getInstance();
        MeiMeify mm = ModuleManager.get(MeiMeify.class);
        if (!mm.isEnabled() || mc.world == null) { ANIM.clear(); return; }
        List<PlayerEntity> who = new ArrayList<>();
        for (PlayerEntity p : mc.world.getPlayers()) {
            if (!mm.applies(p) || p.isSpectator() || (p.isInvisible() && p != mc.player)) continue;
            if (p == mc.player && !mc.gameRenderer.getCamera().isThirdPerson()) continue; // first person: no model
            if (p != mc.player && p.squaredDistanceTo(cam) > 96 * 96) continue;
            who.add(p);
        }
        if (ANIM.size() > who.size() + 8) ANIM.keySet().removeIf(id -> mc.world.getEntityById(id) == null);
        if (who.isEmpty()) return;
        float size = mm.size.get().floatValue();
        vc = consumers.getBuffer(RenderLayers.entityCutoutNoCull(TEX));
        for (PlayerEntity p : who) {
            fluffy = mm.fluffy.get() && p.squaredDistanceTo(cam) < 40 * 40; // single hairs are too small to see further away
            cat(ms, mc, mm, p, cam, td, size);
        }
        // soft round shadows under her, in their own translucent pass after the cat
        VertexConsumer fill = consumers.getBuffer(WorldRender.FILL);
        for (PlayerEntity p : who) shadow(ms, fill, mc, p, cam, td, size);
    }

    // ------------------------------------------------------------------ the cat

    private static void cat(MatrixStack ms, MinecraftClient mc, MeiMeify mm, PlayerEntity p, Vec3d cam, float td, float size) {
        Anim an = ANIM.computeIfAbsent(p.getId(), id -> new Anim());
        long now = System.nanoTime();
        float dt = an.lastNanos == 0 ? 0f : Math.min(0.1f, (now - an.lastNanos) / 1e9f);
        an.lastNanos = now;
        animate(an, mc, mm, p, dt);

        Vec3d pos = p.getLerpedPos(td);
        float bodyYaw = MathHelper.lerpAngleDegrees(td, p.lastBodyYaw, p.bodyYaw);
        float headYaw = MathHelper.lerpAngleDegrees(td, p.lastHeadYaw, p.headYaw);
        float rel = MathHelper.clamp(MathHelper.wrapDegrees(headYaw - bodyYaw), -75, 75);
        float pitch = MathHelper.clamp(p.getPitch(td), -45, 50);
        float swing = p.limbAnimator.getAnimationProgress(td), amp = Math.min(1f, p.limbAnimator.getAmplitude(td));
        float age = p.age + td;
        float sp = p.getHandSwingProgress(td), swipe = sp > 0 ? MathHelper.sin(sp * MathHelper.PI) : 0f;
        float sit = smooth(an.sit), air = an.air, crouch = an.crouch;
        amp *= 1 - sit;
        light = WorldRenderer.getLightmapCoordinates(mc.world, BlockPos.ofFloored(pos.x, pos.y + 0.4 * size, pos.z));
        overlay = OverlayTexture.getUv(0f, p.hurtTime > 0);

        ms.push();
        ms.translate(pos.x - cam.x, pos.y - cam.y, pos.z - cam.z);
        ms.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-bodyYaw));
        ms.scale(size, size, size);

        float phase = swing * 0.6662f;
        float bob = Math.abs(MathHelper.sin(phase)) * 0.018f * amp; // a little trot
        float dy = -0.06f * crouch + bob + 0.03f * air;
        float sitA = -0.5f * sit;                                   // the body tips back onto its haunches
        float breathe = 1f + 0.012f * MathHelper.sin(age * 0.11f);

        // front legs hang from the shoulders and stay upright when she sits; her right paw swipes when you hit
        for (int s = -1; s <= 1; s += 2) {
            float ph = phase + (s < 0 ? MathHelper.PI : 0f);
            float a1 = MathHelper.cos(ph) * 0.7f * amp, a2 = Math.max(0, MathHelper.sin(ph)) * 1.1f * amp;
            a1 += -0.6f * crouch - 0.65f * air;
            a2 += 1.2f * crouch + 0.25f * air;
            a1 *= 1 - sit;
            a2 *= 1 - sit;
            if (s < 0) { a1 -= 1.7f * swipe; a2 -= 0.6f * swipe; } // she faces +Z, so her right is -X; swats sitting too
            limb(ms, s * 0.102f, 0.36f + dy, 0.2f, a1, a2, 0.17f, 0.16f, false);
        }

        // everything the body carries tips back around the shoulders when she sits
        ms.push();
        ms.translate(0, dy, 0);
        ms.translate(0, 0.36f, 0.2f);
        ms.multiply(RotationAxis.POSITIVE_X.rotation(sitA));
        ms.translate(0, -0.36f, -0.2f);
        entry = ms.peek();
        ellipsoid(0, 0.40f, -0.04f, 0.205f * breathe, 0.19f * breathe, 0.33f, 'Z', BODY);   // body
        ellipsoid(0, 0.335f, -0.03f, 0.172f, 0.13f, 0.26f, 'Z', BODY, 0);                   // round belly
        ellipsoid(0, 0.45f, 0.18f, 0.178f * breathe, 0.185f, 0.172f, 'Y', BODY);             // chunky chest
        ellipsoid(0, 0.545f, 0.245f, 0.14f, 0.12f, 0.125f, 'Y', FUR);                         // neck ruff
        for (int s = -1; s <= 1; s += 2) {
            ellipsoid(s * 0.1f, 0.37f, -0.25f, 0.105f, 0.15f, 0.15f, 'Y', FUR);              // haunches
            // hind legs: thigh forward, hock back; folded flat under her when she sits
            float ph = phase + (s > 0 ? MathHelper.PI : 0f);
            float t1 = -0.35f + MathHelper.cos(ph) * 0.5f * amp - 0.4f * crouch + 0.7f * air;
            float t2 = 0.7f + Math.max(0, MathHelper.sin(ph)) * 0.8f * amp + 0.7f * crouch - 0.3f * air;
            t1 = MathHelper.lerp(sit, t1, -1.3f) - sitA; // angles are relative to the tipped body
            t2 = MathHelper.lerp(sit, t2, 2.4f);
            limb(ms, s * 0.115f, 0.37f, -0.26f, t1, t2, 0.165f, 0.19f, true);
        }
        head(ms, an, rel, pitch, sitA, swipe);
        ms.pop();

        tail(ms, age, amp, crouch, sit, sitA, dy);
        ms.pop();
    }

    /** Moves her animation state along: sitting when idle, jumping, crouching, ear twitches and blinks. */
    private static void animate(Anim an, MinecraftClient mc, MeiMeify mm, PlayerEntity p, float dt) {
        double speed = Math.hypot(p.getX() - p.lastX, p.getZ() - p.lastZ);
        boolean busy = speed > 0.003 || !p.isOnGround() || p.isSneaking() || p.hurtTime > 0;
        an.still = busy ? 0f : an.still + dt;
        float sitTarget = p.hasVehicle() || (mm.idleSit.get() && an.still > 3.5f) ? 1f : 0f;
        an.sit = approach(an.sit, sitTarget, dt, sitTarget > an.sit ? 1.6f : 7f);
        an.air = approach(an.air, p.isOnGround() || p.hasVehicle() ? 0f : 1f, dt, 10f);
        an.crouch = approach(an.crouch, p.isInSneakingPose() ? 1f : 0f, dt, 12f);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if ((an.earTimer -= dt) < 0) { an.earTimer = 2.5f + r.nextFloat() * 5f; an.earT = EAR_TIME; an.earSide = r.nextBoolean() ? 1 : -1; }
        an.earT = Math.max(0, an.earT - dt);
        if ((an.blinkTimer -= dt) < 0) { an.blinkTimer = 2.5f + r.nextFloat() * 4f; an.blinkT = BLINK_TIME; }
        an.blinkT = Math.max(0, an.blinkT - dt);
        // a purr when she settles down, and not again until she gets up
        if (an.sit > 0.95f && !an.purred) {
            an.purred = true;
            if (p == mc.player && mm.sounds.get()) mc.getSoundManager().play(PositionedSoundInstance.ui(SoundEvents.ENTITY_CAT_PURR, 1f, 0.7f));
        }
        if (an.sit < 0.3f) an.purred = false;
    }

    private static float approach(float v, float target, float dt, float rate) { return v + (target - v) * (1 - (float) Math.exp(-rate * dt)); }

    private static float smooth(float t) { t = MathHelper.clamp(t, 0, 1); return t * t * (3 - 2 * t); }

    /**
     * A leg from a hip or shoulder at (x, y, z), in the current frame: the upper part turned a1 about X (positive swings
     * it back), the lower part a further a2. Drawn as one smooth tube that bends round the joint, with a level paw.
     */
    private static void limb(MatrixStack ms, float x, float y, float z, float a1, float a2, float l1, float l2, boolean hind) {
        entry = ms.peek();
        Vector3f hip = new Vector3f(x, y, z);
        Vector3f d1 = new Vector3f(0, -MathHelper.cos(a1), -MathHelper.sin(a1));
        Vector3f d2 = new Vector3f(0, -MathHelper.cos(a1 + a2), -MathHelper.sin(a1 + a2));
        Vector3f knee = new Vector3f(d1).mul(l1).add(hip), ankle = new Vector3f(d2).mul(l2).add(knee);
        float round = 0.045f;
        Vector3f kIn = new Vector3f(d1).mul(-round).add(knee), kOut = new Vector3f(d2).mul(round).add(knee);
        Vector3f top = new Vector3f(d1).mul(-0.05f).add(hip); // starts inside the body
        List<Vector3f> pts = new ArrayList<>();
        for (int i = 0; i < 4; i++) pts.add(new Vector3f(top).lerp(kIn, i / 4f));
        for (int i = 0; i < 4; i++) { // round the joint
            float t = i / 4f, a = (1 - t) * (1 - t), b = 2 * t * (1 - t), c = t * t;
            pts.add(new Vector3f(kIn).mul(a).add(new Vector3f(knee).mul(b)).add(new Vector3f(kOut).mul(c)));
        }
        for (int i = 0; i <= 4; i++) pts.add(new Vector3f(kOut).lerp(ankle, i / 4f));
        float[] r = new float[pts.size()];
        for (int i = 0; i < r.length; i++) {
            float t = i / (float) (r.length - 1);
            r[i] = hind ? 0.05f + 0.04f * (1 - smooth(t / 0.55f)) - 0.008f * t : 0.068f - 0.02f * t;
        }
        tube(pts, r, LEG_TUBE, new Vector3f(1, 0, 0));
        ellipsoid(ankle.x, ankle.y + 0.004f, ankle.z + 0.022f, 0.064f, 0.036f, 0.08f, 'Y', PAW, 0);
    }

    // ------------------------------------------------------------------ head

    private static void head(MatrixStack ms, Anim an, float yaw, float pitch, float sitA, float swipe) {
        ms.push();
        ms.translate(0, 0.57f, 0.27f);
        ms.multiply(RotationAxis.POSITIVE_X.rotation(-sitA)); // keeps looking ahead while the body tips back
        ms.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
        ms.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitch));
        ms.multiply(RotationAxis.POSITIVE_Z.rotation(0.12f * swipe)); // tilts into a swipe
        ms.translate(0, 0.1f, 0.09f);
        entry = ms.peek();
        ellipsoid(0, 0, 0, 0.205f, 0.178f, 0.178f, 'Y', HEAD, 2, 15, 26);
        ellipsoid(0, -0.045f, 0, 0.218f, 0.118f, 0.152f, 'Y', HEAD, 1); // full cheeks
        // white muzzle: two whisker pads and a small chin, with the brick-brown nose on top
        for (int s = -1; s <= 1; s += 2) ellipsoid(s * 0.037f, -0.058f, 0.154f, 0.046f, 0.037f, 0.036f, 'Y', MUZZLE);
        ellipsoid(0, -0.097f, 0.136f, 0.038f, 0.027f, 0.033f, 'Y', MUZZLE);
        ellipsoid(0, -0.021f, 0.179f, 0.028f, 0.019f, 0.018f, 'Y', NOSE);
        ellipsoid(0, -0.004f, 0.17f, 0.016f, 0.015f, 0.016f, 'Y', NOSE); // bridge
        for (int s = -1; s <= 1; s += 2) {
            float twitch = an.earT > 0 && an.earSide == s ? MathHelper.sin((1 - an.earT / EAR_TIME) * MathHelper.PI) * 0.45f : 0f;
            ear(ms, s, twitch);
        }
        float open = an.blinkT > 0 ? Math.abs(1 - 2 * (1 - an.blinkT / BLINK_TIME)) : 1f;
        for (int s = -1; s <= 1; s += 2) eye(ms, s, open);
        entry = ms.peek();
        whiskers();
        ms.pop();
    }

    /** A big round eye with a cream rim, dark liner and a droopy upper lid (her sad look); the lid closes to blink. */
    private static void eye(MatrixStack ms, int s, float open) {
        double phi = s * 0.43, theta = 1.40;
        float ex = (float) (Math.sin(theta) * Math.sin(phi)) * 0.205f * 0.85f;
        float ey = (float) Math.cos(theta) * 0.178f * 0.85f + 0.012f;
        float ez = (float) (Math.sin(theta) * Math.cos(phi)) * 0.178f * 0.84f;
        ms.push();
        ms.translate(ex, ey, ez);
        ms.multiply(RotationAxis.POSITIVE_Y.rotation((float) phi * 0.8f));
        ms.push();
        ms.multiply(RotationAxis.POSITIVE_X.rotation(-0.12f));
        entry = ms.peek();
        ellipsoid(0, 0.002f, -0.014f, 0.077f, 0.078f, 0.046f, 'Z', RIM, 0, 8, 20);
        ellipsoid(0, 0.001f, -0.005f, 0.066f, 0.068f, 0.05f, 'Z', LINER, 0, 8, 20);
        ellipsoid(0, 0, 0, 0.06f, 0.062f, 0.05f, 'Z', EYE, 0, 10, 20);
        ms.pop();
        ms.multiply(RotationAxis.POSITIVE_Z.rotation(-s * 0.16f)); // lids slope down to the outer corners
        entry = ms.peek();
        lid(open);
        ms.pop();
    }

    /** The upper lid: the front of a slightly bigger dome above a cut line, so it hides the top of the eye. */
    private static void lid(float open) {
        int rings = 5, segs = 14;
        float r = 0.07f, cut = MathHelper.lerp(open, -r, r * 0.3f);
        float[][] p = new float[(rings + 1) * (segs + 1)][];
        for (int i = 0; i <= rings; i++) {
            float y = cut + (r - cut) * i / rings, rho = (float) Math.sqrt(Math.max(0, r * r - y * y));
            for (int j = 0; j <= segs; j++) {
                double a = -Math.PI / 2 + Math.PI * j / segs; // front half only
                float x = (float) Math.sin(a) * rho, z = (float) Math.cos(a) * rho * 0.85f;
                p[i * (segs + 1) + j] = new float[]{x, y, z, LID.u(j / (float) segs), LID.v(i / (float) rings), x / r, y / r, z / r};
            }
        }
        grid(p, rings, segs);
    }

    /** A big ear: a cupped shell with a furry back, a pale tufted inside and a dark tip. */
    private static void ear(MatrixStack ms, int s, float twitch) {
        ms.push();
        ms.translate(s * 0.112f, 0.122f, -0.008f);
        ms.multiply(RotationAxis.POSITIVE_Y.rotation(s * 0.38f));
        ms.multiply(RotationAxis.POSITIVE_Z.rotation(-s * (0.42f + twitch)));
        ms.multiply(RotationAxis.POSITIVE_X.rotation(-0.12f - twitch * 0.4f));
        entry = ms.peek();
        int rows = 8, cols = 10;
        float h = 0.165f, half = 0.082f;
        float[][] in = new float[(rows + 1) * (cols + 1)][], out = new float[(rows + 1) * (cols + 1)][];
        for (int i = 0; i <= rows; i++) {
            float t = i / (float) rows, wHalf = half * (float) Math.pow(1 - t, 0.72) + 0.005f; // a softly rounded tip
            for (int j = 0; j <= cols; j++) {
                float w = j / (float) cols * 2 - 1;
                float x = w * wHalf, y = t * h;
                float cup = 0.03f * (1 - w * w) * (1 - t);            // the inside is hollowed out
                float back = 0.014f + 0.05f * (1 - w * w) * (1 - t);  // the back is rounded, like a cone
                float zi = -cup, zo = -cup - back * (1 - t * 0.6f);
                float nl = (float) Math.sqrt(w * w * 0.36f + 0.04f + 1);
                in[i * (cols + 1) + j] = new float[]{x, y, zi, EAR_IN.u((w + 1) / 2), EAR_IN.v(t), 0, 0, 1};
                out[i * (cols + 1) + j] = new float[]{x, y, zo, EAR_OUT.u((w + 1) / 2), EAR_OUT.v(t), w * 0.6f / nl, 0.2f / nl, -1 / nl};
            }
        }
        grid(in, rows, cols);
        grid(out, rows, cols);
        // close the rim between the two surfaces
        for (int i = 0; i < rows; i++) for (int j : new int[]{0, cols}) {
            quad(in[i * (cols + 1) + j], in[(i + 1) * (cols + 1) + j], out[(i + 1) * (cols + 1) + j], out[i * (cols + 1) + j]);
        }
        ms.pop();
    }

    /** Fine white whiskers fanning out from the muzzle, and a pair over each eye. */
    private static void whiskers() {
        for (int s = -1; s <= 1; s += 2) {
            for (int k = -1; k <= 1; k++) {
                whisker(new Vector3f(s * 0.068f, -0.058f + k * 0.009f, 0.162f),
                        new Vector3f(s, 0.14f * -k + 0.04f, 0.32f).normalize(), 0.17f + 0.02f * (1 - Math.abs(k)), 0.03f);
            }
            for (int k = 0; k <= 1; k++) {
                whisker(new Vector3f(s * (0.055f + k * 0.022f), 0.104f - k * 0.008f, 0.132f - k * 0.008f),
                        new Vector3f(s * (0.45f + 0.3f * k), 1f, 0.5f).normalize(), 0.075f - 0.01f * k, -0.012f);
            }
        }
    }

    private static void whisker(Vector3f start, Vector3f dir, float len, float droop) {
        int n = 5;
        float w = 0.0032f;
        float[][] a = new float[n + 1][], b = new float[n + 1][];
        for (int i = 0; i <= n; i++) {
            float t = i / (float) n, ww = w * (1 - t * 0.7f);
            Vector3f p = new Vector3f(dir).mul(len * t).add(start).add(0, -droop * t * t, 0);
            a[i] = new float[]{p.x, p.y + ww, p.z, WHISKER.u(0.2f), WHISKER.v(t), 0, 0, 1};
            b[i] = new float[]{p.x, p.y - ww, p.z, WHISKER.u(0.8f), WHISKER.v(t), 0, 0, 1};
        }
        for (int i = 0; i < n; i++) quad(a[i], b[i], b[i + 1], a[i + 1]);
    }

    // ------------------------------------------------------------------ tail

    /**
     * The tail: a chain that hangs down and back from the rump with the tip curling up, swaying; held up with a hook
     * while walking. When she sits it lies on the ground, wrapped round her side to the front of her paws.
     */
    private static void tail(MatrixStack ms, float age, float amp, float crouch, float sit, float sitA, float dy) {
        int n = 16;
        float seg = 0.04f;
        List<Vector3f> pts = new ArrayList<>(n + 1);
        float[] r = new float[n + 1];
        Vector3f stand = new Vector3f(0, 0.44f, -0.355f);
        Vector3f base = toModel(stand, sitA, dy);
        float elev = -0.75f + 1.0f * amp - 0.3f * crouch, bend = 0.075f + 0.035f * amp;
        for (int i = 0; i <= n; i++) {
            float t = i / (float) n;
            Vector3f standing = toModel(stand, sitA, dy);
            // sitting: on the ground, curving round her side to the front
            float ang = MathHelper.PI * 0.92f * t, w = smooth(t / 0.22f);
            Vector3f ring = new Vector3f(0.27f * MathHelper.sin(ang), 0.035f, -0.12f - 0.27f * MathHelper.cos(ang));
            ring.x += 0.025f * MathHelper.sin(age * 0.08f) * t * t * t; // the tip still flicks
            Vector3f seated = new Vector3f(base).lerp(ring, w);
            pts.add(standing.lerp(seated, sit));
            r[i] = 0.043f - 0.017f * t;
            float yaw = MathHelper.sin(age * 0.09f + i * 0.33f) * (0.1f + 0.06f * amp) * t;
            float e = elev + bend * i;
            stand.add(MathHelper.sin(yaw) * MathHelper.cos(e) * seg, MathHelper.sin(e) * seg, -MathHelper.cos(yaw) * MathHelper.cos(e) * seg);
        }
        entry = ms.peek();
        tube(pts, r, TAIL);
        Vector3f end = pts.get(n);
        ellipsoid(end.x, end.y, end.z, r[n], r[n], r[n], 'Y', TIP);
    }

    /** A point in the body's frame, moved the way the body is (lowered by dy, tipped back by sitA round the shoulders). */
    private static Vector3f toModel(Vector3f b, float sitA, float dy) {
        float qy = b.y - 0.36f, qz = b.z - 0.2f, c = MathHelper.cos(sitA), s = MathHelper.sin(sitA);
        return new Vector3f(b.x, qy * c - qz * s + 0.36f + dy, qy * s + qz * c + 0.2f);
    }

    // ------------------------------------------------------------------ shadow

    private static void shadow(MatrixStack ms, VertexConsumer fill, MinecraftClient mc, PlayerEntity p, Vec3d cam, float td, float size) {
        Vec3d pos = p.getLerpedPos(td);
        double ground = Double.NaN;
        BlockPos.Mutable bp = new BlockPos.Mutable();
        for (int i = 0; i <= 4 && Double.isNaN(ground); i++) {
            bp.set(pos.x, pos.y + 0.2 - i, pos.z);
            VoxelShape shape = mc.world.getBlockState(bp).getCollisionShape(mc.world, bp);
            if (!shape.isEmpty() && bp.getY() + shape.getMax(Direction.Axis.Y) <= pos.y + 0.25) ground = bp.getY() + shape.getMax(Direction.Axis.Y);
        }
        if (Double.isNaN(ground)) return;
        float k = (float) MathHelper.clamp(1 - (pos.y - ground) / 3.0, 0, 1);
        int a = Math.round(0x70 * k);
        if (a < 4) return;
        double r = 0.38 * size * (1 + (1 - k) * 0.4);
        Vec3d c = new Vec3d(pos.x, ground + 0.012, pos.z);
        WorldRender.band(ms, fill, cam, c, 0, r * 0.5, a << 24, (a * 3 / 4) << 24);
        WorldRender.band(ms, fill, cam, c, r * 0.5, r, (a * 3 / 4) << 24, 0);
    }

    // ------------------------------------------------------------------ mesh helpers

    private static void vert(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        // soft shading baked into the colour: undersides a little darker, like fur in its own shadow
        float ao = Math.min(1f, (0.8f + 0.2f * (ny * 0.5f + 0.5f)) * tint);
        int g = Math.round(255 * ao);
        vc.vertex(entry, x, y, z).color(g, g, g, 255).texture(u, v).overlay(overlay).light(light).normal(entry, nx, ny, nz);
    }

    private static void quad(float[]... q) { for (float[] a : q) vert(a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7]); }

    private static void grid(float[][] p, int rows, int cols) {
        for (int i = 0; i < rows; i++) for (int j = 0; j < cols; j++)
            quad(p[i * (cols + 1) + j], p[(i + 1) * (cols + 1) + j], p[(i + 1) * (cols + 1) + j + 1], p[i * (cols + 1) + j + 1]);
    }

    /** Fur shells: two layers on the head and body, one on the legs, tail and haunches, none elsewhere. */
    private static int defaultLayers(Region reg) { return reg == BODY || reg == HEAD ? 2 : reg == FUR || reg == LEG_TUBE || reg == TAIL ? 1 : 0; }

    private static void ellipsoid(float cx, float cy, float cz, float rx, float ry, float rz, char axis, Region reg) {
        ellipsoid(cx, cy, cz, rx, ry, rz, axis, reg, defaultLayers(reg));
    }

    /**
     * An ellipsoid with radii (rx, ry, rz) around (cx, cy, cz), plus the given number of fur shells. axis 'Y': the
     * texture's top edge is the top pole and u = 0.5 faces forward (+Z). axis 'Z': the top edge is the front pole and
     * u runs round from the top (+Y). Bigger parts get a finer mesh.
     */
    private static void ellipsoid(float cx, float cy, float cz, float rx, float ry, float rz, char axis, Region reg, int layers) {
        float big = Math.max(rx, Math.max(ry, rz));
        int rings = big > 0.12f ? 13 : big > 0.05f ? 9 : 6, segs = big > 0.12f ? 22 : big > 0.05f ? 14 : 10;
        ellipsoid(cx, cy, cz, rx, ry, rz, axis, reg, layers, rings, segs);
    }

    private static void ellipsoid(float cx, float cy, float cz, float rx, float ry, float rz, char axis, Region reg, int layers, int rings, int segs) {
        shape(cx, cy, cz, rx, ry, rz, axis, reg, rings, segs);
        Region[] shells = fluffy && layers > 0 ? shellsOf(reg) : null;
        if (shells == null) return;
        for (int k = 0; k < layers; k++) {
            float off = 0.007f * (k + 1);
            tint = 1.05f + 0.03f * k;
            shape(cx, cy, cz, rx + off, ry + off, rz + off, axis, shells[k], rings, segs);
        }
        tint = 1f;
    }

    /** The shell regions for a fur region, or for some rows of one. */
    private static Region[] shellsOf(Region reg) {
        for (Map.Entry<Region, Region[]> e : SHELLS.entrySet()) {
            Region b = e.getKey();
            if (reg.u0 < b.u0 - 1e-4f || reg.u1 > b.u1 + 1e-4f || reg.v0 < b.v0 - 1e-4f || reg.v1 > b.v1 + 1e-4f) continue;
            float a = (reg.v0 - b.v0) / (b.v1 - b.v0), c = (reg.v1 - b.v0) / (b.v1 - b.v0);
            Region[] s = e.getValue();
            return new Region[]{s[0].rows(a, c), s[1].rows(a, c)};
        }
        return null;
    }

    /** Unit-sphere directions and texture coordinates (dx, dy, dz, u, v per point) for each mesh size, made once. */
    private static final Map<Integer, float[]> UNIT = new HashMap<>();
    /** Scratch space for one mesh: x, y, z, u, v, nx, ny, nz per point. */
    private static float[] buf = new float[0];

    private static float[] unit(int rings, int segs, char axis) {
        return UNIT.computeIfAbsent(rings * 4096 + segs * 2 + (axis == 'Y' ? 1 : 0), key -> {
            float[] t = new float[(rings + 1) * (segs + 1) * 5];
            for (int i = 0, k = 0; i <= rings; i++) {
                double th = Math.PI * i / rings;
                for (int j = 0; j <= segs; j++, k += 5) {
                    double u = j / (double) segs, ph = axis == 'Y' ? (u - 0.5) * Math.PI * 2 : u * Math.PI * 2;
                    t[k] = (float) (Math.sin(th) * Math.sin(ph));
                    t[k + 1] = (float) (axis == 'Y' ? Math.cos(th) : Math.sin(th) * Math.cos(ph));
                    t[k + 2] = (float) (axis == 'Y' ? Math.sin(th) * Math.cos(ph) : Math.cos(th));
                    t[k + 3] = (float) u;
                    t[k + 4] = i / (float) rings;
                }
            }
            return t;
        });
    }

    private static void shape(float cx, float cy, float cz, float rx, float ry, float rz, char axis, Region reg, int rings, int segs) {
        float[] t = unit(rings, segs, axis);
        int n = (rings + 1) * (segs + 1);
        if (buf.length < n * 8) buf = new float[n * 8];
        for (int k = 0; k < n; k++) {
            float dx = t[k * 5], dy = t[k * 5 + 1], dz = t[k * 5 + 2];
            float nx = dx / rx, ny = dy / ry, nz = dz / rz, l = 1f / (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            int o = k * 8;
            buf[o] = cx + dx * rx; buf[o + 1] = cy + dy * ry; buf[o + 2] = cz + dz * rz;
            buf[o + 3] = reg.u(t[k * 5 + 3]); buf[o + 4] = reg.v(t[k * 5 + 4]);
            buf[o + 5] = nx * l; buf[o + 6] = ny * l; buf[o + 7] = nz * l;
        }
        emitGrid(rings, segs);
    }

    /** Sends the mesh in buf as quads: rows x cols cells. */
    private static void emitGrid(int rows, int cols) {
        for (int i = 0; i < rows; i++) for (int j = 0; j < cols; j++) {
            int a = i * (cols + 1) + j, b = a + cols + 1;
            emit(a); emit(b); emit(b + 1); emit(a + 1);
        }
    }

    private static void emit(int k) {
        int o = k * 8;
        vert(buf[o], buf[o + 1], buf[o + 2], buf[o + 3], buf[o + 4], buf[o + 5], buf[o + 6], buf[o + 7]);
    }

    /** A round tube through the points with the given radii (plus fur shells); the texture runs along it. */
    private static void tube(List<Vector3f> pts, float[] radius, Region reg) { tube(pts, radius, reg, null); }

    private static void tube(List<Vector3f> pts, float[] radius, Region reg, Vector3f firstSide) {
        tubeShape(pts, radius, 0f, reg, firstSide);
        int layers = defaultLayers(reg);
        Region[] shells = fluffy && layers > 0 ? shellsOf(reg) : null;
        if (shells == null) return;
        for (int k = 0; k < layers; k++) {
            tint = 1.05f + 0.03f * k;
            tubeShape(pts, radius, 0.007f * (k + 1), shells[k], firstSide);
        }
        tint = 1f;
    }

    /** One tube surface. Each ring's frame is carried along from the last one, so the tube never twists. */
    private static void tubeShape(List<Vector3f> pts, float[] radius, float off, Region reg, Vector3f firstSide) {
        int n = pts.size(), segs = 10;
        if (buf.length < n * (segs + 1) * 8) buf = new float[n * (segs + 1) * 8];
        Vector3f side = null, t = new Vector3f(), nrm = new Vector3f();
        for (int i = 0; i < n; i++) {
            t.set(pts.get(Math.min(n - 1, i + 1))).sub(pts.get(Math.max(0, i - 1)));
            if (t.lengthSquared() < 1e-10f) t.set(0, 0, -1);
            t.normalize();
            Vector3f ref = side != null ? side : firstSide != null ? new Vector3f(firstSide) : new Vector3f(t).cross(0, 1, 0);
            side = new Vector3f(ref).sub(new Vector3f(t).mul(ref.dot(t)));
            if (side.lengthSquared() < 1e-6f) side = new Vector3f(t).cross(1, 0, 0);
            side.normalize();
            nrm.set(side).cross(t).normalize();
            Vector3f p = pts.get(i);
            float rr = radius[i] + off, v = reg.v(i / (float) (n - 1));
            for (int j = 0; j <= segs; j++) {
                double a = Math.PI * 2 * j / segs;
                float c = (float) Math.cos(a), s = (float) Math.sin(a);
                float dx = side.x * c + nrm.x * s, dy = side.y * c + nrm.y * s, dz = side.z * c + nrm.z * s;
                int o = (i * (segs + 1) + j) * 8;
                buf[o] = p.x + dx * rr; buf[o + 1] = p.y + dy * rr; buf[o + 2] = p.z + dz * rr;
                buf[o + 3] = reg.u(j / (float) segs); buf[o + 4] = v;
                buf[o + 5] = dx; buf[o + 6] = dy; buf[o + 7] = dz;
            }
        }
        emitGrid(n - 1, segs);
    }
}
