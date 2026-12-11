package dev.xenon.reborn.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** World → screen projection for 2D overlays (nametags, damage numbers). */
public final class Projection {
    private Projection() {}

    /** Last world FOV in degrees, captured from GameRenderer.getFov (includes zoom and sprint effects). */
    public static volatile float fov = 70f;

    /** Screen position in GUI-scaled pixels, or null if the point is behind the camera. */
    public static float[] toScreen(Vec3d world) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Camera cam = mc.gameRenderer.getCamera();
        Vec3d rel = world.subtract(cam.getCameraPos());
        Quaternionf inv = new Quaternionf(cam.getRotation()).conjugate();
        Vector3f v = inv.transform(new Vector3f((float) rel.x, (float) rel.y, (float) rel.z));
        if (v.z >= -0.05f) return null;
        int w = mc.getWindow().getScaledWidth(), h = mc.getWindow().getScaledHeight();
        double f = 1.0 / Math.tan(Math.toRadians(fov) / 2);
        double aspect = (double) mc.getWindow().getFramebufferWidth() / mc.getWindow().getFramebufferHeight();
        double nx = (v.x / -v.z) * f / aspect, ny = (v.y / -v.z) * f;
        return new float[]{(float) ((nx + 1) / 2 * w), (float) ((1 - ny) / 2 * h), -v.z};
    }
}
