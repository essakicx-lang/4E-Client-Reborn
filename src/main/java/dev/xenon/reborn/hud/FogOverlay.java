package dev.xenon.reborn.hud;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.Fog;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.WorldRender;
import net.minecraft.block.enums.CameraSubmersionType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

/**
 * Fog drawn as layers of faint coloured spheres around the camera. Each layer is depth tested against the world, so
 * anything further away sits behind more layers and fades into the colour; the sky sits behind all of them. Unlike
 * vanilla fog this works with Sodium, Iris and shaders, since it does not rely on the game's fog settings.
 */
public final class FogOverlay {
    private FogOverlay() {}

    private static final int LAYERS = 20, LAT = 9, LON = 20;

    public static int color(Fog f) {
        int rgb = f.color.is("Light") ? Theme.LIGHT : f.color.is("Deep") ? Theme.DEEP : Theme.MID;
        float br = f.brightness.get().floatValue();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (f.dayNight.get() && mc.world != null) {
            double t = (mc.world.getTimeOfDay() % 24000) / 24000.0;
            float day = (float) Math.max(0, Math.min(1, 0.5 + Math.cos((t - 0.25) * Math.PI * 2) * 1.2));
            br *= 0.3f + 0.7f * day;
        }
        int r = Math.min(255, (int) (((rgb >> 16) & 255) * br)), g = Math.min(255, (int) (((rgb >> 8) & 255) * br)), b = Math.min(255, (int) ((rgb & 255) * br));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    public static void render(MatrixStack ms, net.minecraft.client.render.VertexConsumerProvider vcp, Vec3d cam) {
        Fog f = ModuleManager.get(Fog.class);
        if (!f.isEnabled() || f.mode.is("Vanilla")) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.gameRenderer.getCamera().getSubmersionType() != CameraSubmersionType.NONE) return;
        double start = f.start.get(), end = Math.max(start + 4, f.end.get());
        float tint = f.strength.get().floatValue();
        if (tint <= 0) return;
        int base = color(f);
        // draw whatever is still queued (sky lines, aurora) first so the fog covers it instead of the other way round
        if (vcp instanceof net.minecraft.client.render.VertexConsumerProvider.Immediate im) im.draw();
        // far to near, each sphere drawn on its own so the layers blend in order
        if (f.sky.get()) layer(ms, cam, end, base); // solid wall: everything past it, the sky included, is hidden
        // each layer's opacity is picked so that something at fraction t of the way from start to end is covered by
        // tint * (1 - (1 - t)^2.2): thick and smooth like real fog, reaching full cover at the end distance
        for (int i = LAYERS - 1; i >= 0; i--) {
            double before = coverage(tint, (double) i / LAYERS), after = coverage(tint, (double) (i + 1) / LAYERS);
            double a = 1 - (1 - after) / Math.max(1e-4, 1 - before);
            int alpha = Math.max(1, Math.min(255, (int) Math.round(255 * a)));
            layer(ms, cam, start + (end - start) * (i + 0.5) / LAYERS, Theme.withAlpha(base, alpha));
        }
    }

    private static double coverage(float tint, double t) {
        return tint * (1 - Math.pow(1 - t, 2.2));
    }

    /** Our own growable buffer: the shared world buffer has a size cap that a full set of fog spheres goes over. */
    private static net.minecraft.client.util.BufferAllocator alloc;

    private static void layer(MatrixStack ms, Vec3d cam, double r, int c) {
        if (alloc == null) alloc = new net.minecraft.client.util.BufferAllocator(1 << 16);
        net.minecraft.client.render.BufferBuilder bb = new net.minecraft.client.render.BufferBuilder(alloc,
                com.mojang.blaze3d.vertex.VertexFormat.DrawMode.QUADS, net.minecraft.client.render.VertexFormats.POSITION_COLOR);
        sphere(ms, bb, cam, r, c);
        net.minecraft.client.render.BuiltBuffer built = bb.endNullable();
        if (built != null) WorldRender.FILL.draw(built);
    }

    private static void sphere(MatrixStack ms, VertexConsumer vc, Vec3d cam, double r, int c) {
        for (int i = 0; i < LAT; i++) {
            double t0 = Math.PI * i / LAT - Math.PI / 2, t1 = Math.PI * (i + 1) / LAT - Math.PI / 2;
            double y0 = Math.sin(t0) * r, y1 = Math.sin(t1) * r, c0 = Math.cos(t0) * r, c1 = Math.cos(t1) * r;
            for (int j = 0; j < LON; j++) {
                double p0 = Math.PI * 2 * j / LON, p1 = Math.PI * 2 * (j + 1) / LON;
                double s0 = Math.sin(p0), k0 = Math.cos(p0), s1 = Math.sin(p1), k1 = Math.cos(p1);
                WorldRender.quad(ms, vc, cam,
                        cam.add(k0 * c0, y0, s0 * c0), c, cam.add(k1 * c0, y0, s1 * c0), c,
                        cam.add(k1 * c1, y1, s1 * c1), c, cam.add(k0 * c1, y1, s0 * c1), c);
            }
        }
    }
}
