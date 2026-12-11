package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.util.math.Vec3d;

/** Detach the camera and fly it around while your player stays put. Client-side only. */
public class Freecam extends Module {
    public final NumberSetting speed = add(new NumberSetting("Speed", 1.0, 0.1, 5, 0.1));
    public float yaw, pitch;
    public Vec3d pos = Vec3d.ZERO, prevPos = Vec3d.ZERO;

    public Freecam() { super("Freecam", "Fly the camera freely; your player stays where it is.", Category.UTILITIES); }

    @Override public void onEnable() {
        if (mc.player == null) { setEnabled(false); return; }
        world = mc.world;
        yaw = mc.player.getYaw(); pitch = mc.player.getPitch();
        pos = prevPos = mc.player.getEyePos();
        velocity = Vec3d.ZERO;
        // stay in first person so your hands still render; the camera mixin moves the view
        previous = mc.options.getPerspective();
        mc.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON);
    }

    private net.minecraft.client.option.Perspective previous;
    private net.minecraft.client.world.ClientWorld world;

    /** On, and still in the world it was turned on in (it switches itself off on death or a world change). */
    public boolean active() { return isEnabled() && mc.world != null && mc.world == world; }
    private Vec3d velocity = Vec3d.ZERO;

    @Override public void onDisable() {
        if (previous != null) mc.options.setPerspective(previous);
        if (mc.worldRenderer != null) mc.worldRenderer.scheduleTerrainUpdate();
    }

    public void look(double dx, double dy) {
        yaw += (float) dx * 0.15f;
        pitch = Math.max(-90, Math.min(90, pitch + (float) dy * 0.15f));
    }

    @Override public void onTick() {
        if (mc.world != world || !mc.player.isAlive()) { setEnabled(false); return; }
        prevPos = pos;
        double f = 0, s = 0, v = 0;
        if (mc.options.forwardKey.isPressed()) f++;
        if (mc.options.backKey.isPressed()) f--;
        if (mc.options.leftKey.isPressed()) s++;
        if (mc.options.rightKey.isPressed()) s--;
        if (mc.options.jumpKey.isPressed()) v++;
        if (mc.options.sneakKey.isPressed()) v--;
        // 1.0 = 8 blocks/s (about creative flight), sprint doubles it
        double rad = Math.toRadians(yaw), sp = speed.get() * 0.4 * (mc.options.sprintKey.isPressed() ? 2 : 1);
        Vec3d fwd = new Vec3d(-Math.sin(rad), 0, Math.cos(rad)), side = new Vec3d(Math.cos(rad), 0, Math.sin(rad));
        Vec3d move = fwd.multiply(f).add(side.multiply(s));
        if (move.lengthSquared() > 1e-4) move = move.normalize();
        Vec3d target = move.multiply(sp).add(0, v * sp, 0);
        velocity = velocity.lerp(target, 0.45); // short ease in/out instead of instant starts and stops
        pos = pos.add(velocity);
    }

    public Vec3d lerped(float td) { return prevPos.lerp(pos, td); }
}
