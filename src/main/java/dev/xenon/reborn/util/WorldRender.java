package dev.xenon.reborn.util;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShapes;
import org.joml.Vector3f;

/** Through-wall line rendering for ESP boxes and tracers. */
public final class WorldRender {
    private WorldRender() {}

    public static final RenderPipeline ESP_PIPELINE = RenderPipeline.builder(RenderPipelines.RENDERTYPE_LINES_SNIPPET)
            .withLocation(Identifier.of(dev.xenon.reborn.XenonClient.MOD_ID, "pipeline/esp_lines"))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .build();

    public static final RenderLayer ESP_LINES = RenderLayer.of("lovemacros_esp_lines", RenderSetup.builder(ESP_PIPELINE).build());

    private static RenderPipeline glowPipeline(String name, boolean xray) {
        return quadPipeline(name, xray, com.mojang.blaze3d.pipeline.BlendFunction.LIGHTNING); // additive: soft glow
    }

    private static RenderPipeline quadPipeline(String name, boolean xray, com.mojang.blaze3d.pipeline.BlendFunction blend) {
        RenderPipeline.Builder b = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
                .withLocation(Identifier.of(dev.xenon.reborn.XenonClient.MOD_ID, "pipeline/" + name))
                .withVertexFormat(net.minecraft.client.render.VertexFormats.POSITION_COLOR, com.mojang.blaze3d.vertex.VertexFormat.DrawMode.QUADS)
                .withBlend(blend)
                .withCull(false)
                .withDepthWrite(false);
        if (xray) b.withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST);
        return b.build();
    }

    /** Additive, depth-tested translucent quads (glows that sit in the world). */
    public static final RenderLayer GLOW = RenderLayer.of("lovemacros_glow", RenderSetup.builder(glowPipeline("glow", false)).translucent().build());
    /** Normal alpha-blended quads: tints that stay visible on bright ground. */
    public static final RenderLayer FILL = RenderLayer.of("lovemacros_fill", RenderSetup.builder(quadPipeline("fill", false, com.mojang.blaze3d.pipeline.BlendFunction.TRANSLUCENT)).translucent().build());
    /** Alpha-blended quads visible through walls (ESP fills). */
    public static final RenderLayer FILL_XRAY = RenderLayer.of("lovemacros_fill_xray", RenderSetup.builder(quadPipeline("fill_xray", true, com.mojang.blaze3d.pipeline.BlendFunction.TRANSLUCENT)).translucent().build());
    /** Alpha-blended quads drawn only where something is in front of them: shapes hidden inside the rock. */
    public static final RenderLayer FILL_BEHIND = RenderLayer.of("lovemacros_fill_behind", RenderSetup.builder(RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
            .withLocation(Identifier.of(dev.xenon.reborn.XenonClient.MOD_ID, "pipeline/fill_behind"))
            .withVertexFormat(net.minecraft.client.render.VertexFormats.POSITION_COLOR, com.mojang.blaze3d.vertex.VertexFormat.DrawMode.QUADS)
            .withBlend(com.mojang.blaze3d.pipeline.BlendFunction.TRANSLUCENT)
            .withCull(false)
            .withDepthWrite(false)
            .withDepthTestFunction(DepthTestFunction.GREATER_DEPTH_TEST)
            .build()).translucent().build());
    /** Same, but visible through walls. */
    public static final RenderLayer GLOW_XRAY = RenderLayer.of("lovemacros_glow_xray", RenderSetup.builder(glowPipeline("glow_xray", true)).translucent().build());

    public static void quad(MatrixStack ms, VertexConsumer vc, Vec3d cam, Vec3d a, int ca, Vec3d b, int cb, Vec3d c, int cc, Vec3d d, int cd) {
        MatrixStack.Entry e = ms.peek();
        vc.vertex(e, (float) (a.x - cam.x), (float) (a.y - cam.y), (float) (a.z - cam.z)).color(ca);
        vc.vertex(e, (float) (b.x - cam.x), (float) (b.y - cam.y), (float) (b.z - cam.z)).color(cb);
        vc.vertex(e, (float) (c.x - cam.x), (float) (c.y - cam.y), (float) (c.z - cam.z)).color(cc);
        vc.vertex(e, (float) (d.x - cam.x), (float) (d.y - cam.y), (float) (d.z - cam.z)).color(cd);
    }

    /** Flat ring band on the XZ plane fading from innerColor at innerR to outerColor at outerR. */
    public static void band(MatrixStack ms, VertexConsumer vc, Vec3d cam, Vec3d c, double innerR, double outerR, int innerColor, int outerColor) {
        int seg = 112;
        for (int i = 0; i < seg; i++) {
            double a0 = Math.PI * 2 * i / seg, a1 = Math.PI * 2 * (i + 1) / seg;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            quad(ms, vc, cam,
                    c.add(c0 * innerR, 0, s0 * innerR), innerColor,
                    c.add(c0 * outerR, 0, s0 * outerR), outerColor,
                    c.add(c1 * outerR, 0, s1 * outerR), outerColor,
                    c.add(c1 * innerR, 0, s1 * innerR), innerColor);
        }
    }

    /** Vertical cylinder wall from y0 (colour c0) to y1 (colour c1). */
    public static void cylinder(MatrixStack ms, VertexConsumer vc, Vec3d cam, Vec3d c, double r, double y0, double y1, int c0, int c1) {
        int seg = 72;
        for (int i = 0; i < seg; i++) {
            double a0 = Math.PI * 2 * i / seg, a1 = Math.PI * 2 * (i + 1) / seg;
            double x0 = Math.cos(a0) * r, z0 = Math.sin(a0) * r, x1 = Math.cos(a1) * r, z1 = Math.sin(a1) * r;
            quad(ms, vc, cam,
                    c.add(x0, y0, z0), c0, c.add(x1, y0, z1), c0,
                    c.add(x1, y1, z1), c1, c.add(x0, y1, z0), c1);
        }
    }

    /** Box in world coordinates, drawn relative to the camera. */
    public static void box(MatrixStack ms, VertexConsumer vc, Vec3d cam, Box box, int color, float width) {
        VertexRendering.drawOutline(ms, vc, VoxelShapes.cuboid(0, 0, 0, box.getLengthX(), box.getLengthY(), box.getLengthZ()),
                box.minX - cam.x, box.minY - cam.y, box.minZ - cam.z, color, width);
    }

    /**
     * Camera-facing ribbon through the points: widths and colours per point. Used for glowing trails and comets.
     */
    public static void ribbon(MatrixStack ms, VertexConsumer vc, Vec3d cam, java.util.List<Vec3d> pts, double[] widths, int[] colors) {
        for (int i = 1; i < pts.size(); i++) {
            Vec3d a = pts.get(i - 1), b = pts.get(i);
            Vec3d dir = b.subtract(a);
            if (dir.lengthSquared() < 1e-8) continue;
            Vec3d sa = dir.crossProduct(a.subtract(cam)).normalize(), sb = dir.crossProduct(b.subtract(cam)).normalize();
            Vec3d oa = sa.multiply(widths[i - 1] / 2), ob = sb.multiply(widths[i] / 2);
            quad(ms, vc, cam, a.subtract(oa), colors[i - 1], a.add(oa), colors[i - 1], b.add(ob), colors[i], b.subtract(ob), colors[i]);
        }
    }

    /** All six faces of a box, one colour. */
    public static void boxFill(MatrixStack ms, VertexConsumer vc, Vec3d cam, Box b, int c) {
        Vec3d a = new Vec3d(b.minX, b.minY, b.minZ), B = new Vec3d(b.maxX, b.minY, b.minZ), C = new Vec3d(b.maxX, b.minY, b.maxZ), D = new Vec3d(b.minX, b.minY, b.maxZ);
        Vec3d e = new Vec3d(b.minX, b.maxY, b.minZ), f = new Vec3d(b.maxX, b.maxY, b.minZ), g = new Vec3d(b.maxX, b.maxY, b.maxZ), h = new Vec3d(b.minX, b.maxY, b.maxZ);
        quad(ms, vc, cam, a, c, B, c, C, c, D, c);
        quad(ms, vc, cam, e, c, f, c, g, c, h, c);
        quad(ms, vc, cam, a, c, B, c, f, c, e, c);
        quad(ms, vc, cam, B, c, C, c, g, c, f, c);
        quad(ms, vc, cam, C, c, D, c, h, c, g, c);
        quad(ms, vc, cam, D, c, a, c, e, c, h, c);
    }

    /**
     * A box lit like a block: only the faces turned towards the camera (all of them from inside), the top brightest,
     * north and south a little darker, east and west darker again. Through walls it reads as a solid block.
     */
    public static void solidBox(MatrixStack ms, VertexConsumer vc, Vec3d cam, Box b, int c) {
        boolean in = b.contains(cam);
        int top = c, ns = shade(c, 0.82f), ew = shade(c, 0.66f), bottom = shade(c, 0.5f);
        Vec3d a = new Vec3d(b.minX, b.minY, b.minZ), B = new Vec3d(b.maxX, b.minY, b.minZ), C = new Vec3d(b.maxX, b.minY, b.maxZ), D = new Vec3d(b.minX, b.minY, b.maxZ);
        Vec3d e = new Vec3d(b.minX, b.maxY, b.minZ), f = new Vec3d(b.maxX, b.maxY, b.minZ), g = new Vec3d(b.maxX, b.maxY, b.maxZ), h = new Vec3d(b.minX, b.maxY, b.maxZ);
        if (in || cam.y < b.minY) quad(ms, vc, cam, a, bottom, B, bottom, C, bottom, D, bottom);
        if (in || cam.y > b.maxY) quad(ms, vc, cam, e, top, f, top, g, top, h, top);
        if (in || cam.z < b.minZ) quad(ms, vc, cam, a, ns, B, ns, f, ns, e, ns);
        if (in || cam.x > b.maxX) quad(ms, vc, cam, B, ew, C, ew, g, ew, f, ew);
        if (in || cam.z > b.maxZ) quad(ms, vc, cam, C, ns, D, ns, h, ns, g, ns);
        if (in || cam.x < b.minX) quad(ms, vc, cam, D, ew, a, ew, e, ew, h, ew);
    }

    /** Darkens the colour, keeping its alpha. */
    public static int shade(int c, float k) {
        int r = Math.round((c >> 16 & 0xFF) * k), g = Math.round((c >> 8 & 0xFF) * k), b = Math.round((c & 0xFF) * k);
        return c & 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** All six faces of a box, shaded from {@code bottom} at the base to {@code top} at the lid. */
    public static void boxFill(MatrixStack ms, VertexConsumer vc, Vec3d cam, Box b, int bottom, int top) {
        Vec3d a = new Vec3d(b.minX, b.minY, b.minZ), B = new Vec3d(b.maxX, b.minY, b.minZ), C = new Vec3d(b.maxX, b.minY, b.maxZ), D = new Vec3d(b.minX, b.minY, b.maxZ);
        Vec3d e = new Vec3d(b.minX, b.maxY, b.minZ), f = new Vec3d(b.maxX, b.maxY, b.minZ), g = new Vec3d(b.maxX, b.maxY, b.maxZ), h = new Vec3d(b.minX, b.maxY, b.maxZ);
        quad(ms, vc, cam, a, bottom, B, bottom, C, bottom, D, bottom);
        quad(ms, vc, cam, e, top, f, top, g, top, h, top);
        quad(ms, vc, cam, a, bottom, B, bottom, f, top, e, top);
        quad(ms, vc, cam, B, bottom, C, bottom, g, top, f, top);
        quad(ms, vc, cam, C, bottom, D, bottom, h, top, g, top);
        quad(ms, vc, cam, D, bottom, a, bottom, e, top, h, top);
    }

    /** The faces of block {@code p} whose bit is set in {@code open} (bit = Direction ordinal), one colour. */
    public static void blockFaces(MatrixStack ms, VertexConsumer vc, Vec3d cam, long p, int open, int c) {
        double x0 = net.minecraft.util.math.BlockPos.unpackLongX(p), y0 = net.minecraft.util.math.BlockPos.unpackLongY(p), z0 = net.minecraft.util.math.BlockPos.unpackLongZ(p);
        double x1 = x0 + 1, y1 = y0 + 1, z1 = z0 + 1;
        Vec3d a = new Vec3d(x0, y0, z0), B = new Vec3d(x1, y0, z0), C = new Vec3d(x1, y0, z1), D = new Vec3d(x0, y0, z1);
        Vec3d e = new Vec3d(x0, y1, z0), f = new Vec3d(x1, y1, z0), g = new Vec3d(x1, y1, z1), h = new Vec3d(x0, y1, z1);
        if ((open & 1) != 0) quad(ms, vc, cam, a, c, B, c, C, c, D, c);   // down
        if ((open & 2) != 0) quad(ms, vc, cam, e, c, f, c, g, c, h, c);   // up
        if ((open & 4) != 0) quad(ms, vc, cam, a, c, B, c, f, c, e, c);   // north
        if ((open & 8) != 0) quad(ms, vc, cam, C, c, D, c, h, c, g, c);   // south
        if ((open & 16) != 0) quad(ms, vc, cam, D, c, a, c, e, c, h, c);  // west
        if ((open & 32) != 0) quad(ms, vc, cam, B, c, C, c, g, c, f, c);  // east
    }

    /**
     * The edges of block {@code p} whose bit is set in {@code mask}, numbered like OreSim.EDGES:
     * 0-3 run along X, 4-7 along Y, 8-11 along Z.
     */
    public static void blockEdges(MatrixStack ms, VertexConsumer vc, Vec3d cam, long p, int mask, int color, float width) {
        double x = net.minecraft.util.math.BlockPos.unpackLongX(p), y = net.minecraft.util.math.BlockPos.unpackLongY(p), z = net.minecraft.util.math.BlockPos.unpackLongZ(p);
        for (int k = 0; k < 12; k++) {
            if ((mask >> k & 1) == 0) continue;
            int i = k & 3; // which corner of the cross-section: bit 0 = second face is the high side, bit 1 = first face is
            double u = (i >> 1) & 1, v = i & 1;
            Vec3d a, b;
            if (k < 4) { a = new Vec3d(x, y + u, z + v); b = new Vec3d(x + 1, y + u, z + v); }
            else if (k < 8) { a = new Vec3d(x + u, y, z + v); b = new Vec3d(x + u, y + 1, z + v); }
            else { a = new Vec3d(x + u, y + v, z); b = new Vec3d(x + u, y + v, z + 1); }
            line(ms, vc, cam, a, b, color, width);
        }
    }

    /** A crisp outline with a soft two-step halo behind it. */
    public static void glowBox(MatrixStack ms, VertexConsumer vc, Vec3d cam, Box box, int color, float width) {
        int a = color >>> 24;
        box(ms, vc, cam, box, Theme.withAlpha(color, a * 10 / 100), width * 4.2f);
        box(ms, vc, cam, box, Theme.withAlpha(color, a * 22 / 100), width * 2.4f);
        box(ms, vc, cam, box, color, width);
    }

    /** A soft camera-facing light: {@code color} at the centre fading to nothing at radius {@code r}. For additive layers. */
    public static void glowDot(MatrixStack ms, VertexConsumer vc, Vec3d cam, Vec3d c, double r, int color) {
        if ((color >>> 24) == 0) return;
        Vec3d to = cam.subtract(c);
        if (to.lengthSquared() < 1e-6) return;
        Vec3d n = to.normalize(), right = n.crossProduct(new Vec3d(0, 1, 0));
        right = right.lengthSquared() < 1e-6 ? new Vec3d(1, 0, 0) : right.normalize();
        Vec3d up = right.crossProduct(n).normalize();
        int edge = color & 0x00FFFFFF, seg = 10;
        Vec3d prev = c.add(right.multiply(r));
        for (int i = 1; i <= seg; i++) {
            double a = Math.PI * 2 * i / seg;
            Vec3d p = c.add(right.multiply(Math.cos(a) * r)).add(up.multiply(Math.sin(a) * r));
            quad(ms, vc, cam, c, color, c, color, prev, edge, p, edge);
            prev = p;
        }
    }

    /** {@code c} with its alpha multiplied by {@code k}. */
    public static int fade(int c, float k) {
        return Theme.withAlpha(c, Math.round((c >>> 24) * Math.max(0f, Math.min(1f, k))));
    }

    /** {@code b} scaled about its centre. */
    public static Box scaled(Box b, double k) {
        if (k == 1) return b;
        Vec3d c = b.getCenter();
        double hx = b.getLengthX() * k / 2, hy = b.getLengthY() * k / 2, hz = b.getLengthZ() * k / 2;
        return new Box(c.x - hx, c.y - hy, c.z - hz, c.x + hx, c.y + hy, c.z + hz);
    }

    public static void line(MatrixStack ms, VertexConsumer vc, Vec3d cam, Vec3d a, Vec3d b, int color, float width) {
        MatrixStack.Entry e = ms.peek();
        Vector3f n = new Vector3f((float) (b.x - a.x), (float) (b.y - a.y), (float) (b.z - a.z)).normalize();
        vc.vertex(e, (float) (a.x - cam.x), (float) (a.y - cam.y), (float) (a.z - cam.z)).color(color).normal(e, n).lineWidth(width);
        vc.vertex(e, (float) (b.x - cam.x), (float) (b.y - cam.y), (float) (b.z - cam.z)).color(color).normal(e, n).lineWidth(width);
    }
}
