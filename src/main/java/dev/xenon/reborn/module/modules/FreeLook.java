package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import net.minecraft.client.option.Perspective;

/** Look around your character in third person without turning it. */
public class FreeLook extends Module {
    public float yaw, pitch;
    private Perspective previous;

    public FreeLook() { super("FreeLook", "Orbit the camera around yourself without changing where you face.", Category.UTILITIES); }

    @Override public void onEnable() {
        if (mc.player == null) { setEnabled(false); return; }
        yaw = mc.player.getYaw(); pitch = mc.player.getPitch();
        previous = mc.options.getPerspective();
        mc.options.setPerspective(Perspective.THIRD_PERSON_BACK);
    }

    @Override public void onDisable() {
        if (previous != null) mc.options.setPerspective(previous);
    }

    public void look(double dx, double dy) {
        yaw += (float) dx * 0.15f;
        pitch = Math.max(-90, Math.min(90, pitch + (float) dy * 0.15f));
    }
}
