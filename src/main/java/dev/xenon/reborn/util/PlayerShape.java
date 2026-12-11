package dev.xenon.reborn.util;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** Approximates a player's model as six posed boxes (head, body, arms, legs) for silhouette "chams". */
public final class PlayerShape {
    private PlayerShape() {}

    private static final double PX = 0.9375 / 16.0;

    /** Each entry holds the 8 world-space corners of one box, in the order used by {@link #faces}. */
    public static List<Vec3d[]> boxes(PlayerEntity p, float td) {
        List<Vec3d[]> out = new ArrayList<>();
        Vec3d feet = p.getLerpedPos(td);
        double body = Math.toRadians(MathHelper.lerpAngleDegrees(td, p.lastBodyYaw, p.bodyYaw));
        double head = Math.toRadians(MathHelper.lerpAngleDegrees(td, p.lastHeadYaw, p.getHeadYaw())) - body;
        double pitch = Math.toRadians(p.getPitch(td));
        float lp = p.limbAnimator.getAnimationProgress(td), amp = Math.min(1f, p.limbAnimator.getAmplitude(td));
        double legA = Math.cos(lp * 0.6662) * 1.4 * amp, armA = Math.cos(lp * 0.6662) * amp;
        boolean sneak = p.isInSneakingPose();
        double lower = sneak ? 3 : 0, lean = sneak ? 0.5 : 0;

        add(out, feet, body, -4, 24 - lower, -4, 4, 32 - lower, 4, 0, 24 - lower, 0, pitch, head);       // head
        add(out, feet, body, -4, 12 - lower, -2, 4, 24 - lower, 2, 0, 12 - lower, 0, lean, 0);           // body
        add(out, feet, body, -8, 12 - lower, -2, -4, 24 - lower, 2, -6, 22 - lower, 0, -armA + lean, 0); // right arm
        add(out, feet, body, 4, 12 - lower, -2, 8, 24 - lower, 2, 6, 22 - lower, 0, armA + lean, 0);     // left arm
        add(out, feet, body, -4, 0, -2, 0, 12, 2, -2, 12, 0, legA, 0);                                    // right leg
        add(out, feet, body, 0, 0, -2, 4, 12, 2, 2, 12, 0, -legA, 0);                                     // left leg
        return out;
    }

    /** Box in model pixels, rotated by `pitch` about X and `yaw` about Y around the pivot, then by the body yaw. */
    private static void add(List<Vec3d[]> out, Vec3d feet, double bodyYaw, double x0, double y0, double z0, double x1, double y1, double z1,
                            double px, double py, double pz, double pitch, double yaw) {
        double g = 0.35; // slight inflation so the silhouette covers the skin's outer layer
        x0 -= g; y0 -= g; z0 -= g; x1 += g; y1 += g; z1 += g;
        double[][] c = {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}, {x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
        Vec3d[] w = new Vec3d[8];
        double cp = Math.cos(pitch), sp = Math.sin(pitch), cyw = Math.cos(-yaw), syw = Math.sin(-yaw);
        double cb = Math.cos(bodyYaw), sb = Math.sin(bodyYaw);
        for (int i = 0; i < 8; i++) {
            double x = c[i][0] - px, y = c[i][1] - py, z = c[i][2] - pz;
            double y2 = y * cp - z * sp, z2 = y * sp + z * cp;        // pitch about X
            double x3 = x * cyw + z2 * syw, z3 = -x * syw + z2 * cyw;  // yaw about Y
            x = x3 + px; y = y2 + py; z = z3 + pz;
            // model +Z faces where the player looks: yaw 0 looks toward +Z, +X is the player's left
            double wx = x * cb - z * sb, wz = x * sb + z * cb;
            w[i] = feet.add(wx * PX, y * PX, wz * PX);
        }
        out.add(w);
    }

    /** The 6 faces of a box from {@link #boxes}, as corner index quads. */
    public static final int[][] FACES = {{0, 1, 2, 3}, {7, 6, 5, 4}, {0, 4, 5, 1}, {1, 5, 6, 2}, {2, 6, 7, 3}, {3, 7, 4, 0}};
}
