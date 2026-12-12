package dev.xenon.reborn.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** World → screen projection for 2D overlays (nametags, damage numbers), and where tracers start. */
public final class Projection {
    private Projection() {}

    /** Last world FOV in degrees, captured from GameRenderer.getFov (includes zoom and sprint effects). */
    public static volatile float fov = 70f;

    // The hurt tilt + view bob transform the game puts in front of its projection this frame (see GameRendererMixin).
    // Without it, anything we place "at the crosshair" sways around the middle of the screen while you walk.
    private static final Matrix4f BOB = new Matrix4f(), BOB_INV = new Matrix4f();

    /** Called on the render thread with the hurt/bob matrix renderWorld is about to apply. */
    public static void captureBob(Matrix4fc m) {
        BOB.set(m);
        if (BOB.invert(BOB_INV).isFinite()) return;
        BOB.identity();
        BOB_INV.identity();
    }

    /** World point that sits exactly under the crosshair, {@code d} blocks in front of the camera. */
    public static Vec3d crosshair(double d) {
        Camera cam = MinecraftClient.getInstance().gameRenderer.getCamera();
        Vector4f v = BOB_INV.transform(new Vector4f(0, 0, (float) -d, 1));
        Vector3f w = cam.getRotation().transform(new Vector3f(v.x, v.y, v.z));
        return cam.getCameraPos().add(w.x, w.y, w.z);
    }

    /**
     * Where tracers start. Crosshair follows the camera (third person, freecam and view bob included);
     * Feet and Body start at your own player.
     */
    public static Vec3d tracerStart(String mode, float tickProgress) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || "Crosshair".equalsIgnoreCase(mode)) return crosshair(1.0);
        Vec3d feet = mc.player.getLerpedPos(tickProgress);
        return "Feet".equalsIgnoreCase(mode) ? feet.add(0, 0.05, 0) : feet.add(0, mc.player.getHeight() / 2, 0);
    }

    /** Screen position in GUI-scaled pixels, or null if the point is behind the camera. */
    public static float[] toScreen(Vec3d world) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Camera cam = mc.gameRenderer.getCamera();
        Vec3d rel = world.subtract(cam.getCameraPos());
        Quaternionf inv = new Quaternionf(cam.getRotation()).conjugate();
        Vector3f r = inv.transform(new Vector3f((float) rel.x, (float) rel.y, (float) rel.z));
        Vector4f v = BOB.transform(new Vector4f(r, 1)); // follow the view bob so labels stay glued to things
        if (v.z >= -0.05f) return null;
        int w = mc.getWindow().getScaledWidth(), h = mc.getWindow().getScaledHeight();
        double f = 1.0 / Math.tan(Math.toRadians(fov) / 2);
        double aspect = (double) mc.getWindow().getFramebufferWidth() / mc.getWindow().getFramebufferHeight();
        double nx = (v.x / -v.z) * f / aspect, ny = (v.y / -v.z) * f;
        return new float[]{(float) ((nx + 1) / 2 * w), (float) ((1 - ny) / 2 * h), -v.z};
    }
}
