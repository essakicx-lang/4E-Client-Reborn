package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.ModeSetting;

/** How fast you are moving, in the info bar. */
public class Speedometer extends Module {
    public final ModeSetting unit = add(new ModeSetting("Unit", "Blocks/s", "Blocks/s", "km/h"));
    private double speed;
    private net.minecraft.util.math.Vec3d last;

    public Speedometer() { super("Speedometer", "Shows how fast you are moving in the info bar.", Category.HUD); }

    @Override public void onEnable() { last = null; speed = 0; }

    @Override public void onTick() {
        if (mc.player == null) { last = null; return; }
        var pos = mc.player.getEntityPos();
        // horizontal only, so jumping doesn't spike it; eased so it reads steadily
        double now = last == null ? 0 : Math.hypot(pos.x - last.x, pos.z - last.z) * 20;
        if (now > 200) now = speed; // a teleport, not a speed
        speed += (now - speed) * 0.35;
        last = pos;
    }

    /** {value, unit} for the info bar. */
    public String[] reading() {
        boolean kmh = unit.is("km/h");
        double v = kmh ? speed * 3.6 : speed;
        return new String[]{String.format(java.util.Locale.ROOT, "%.1f", v), kmh ? " km/h" : " b/s"};
    }
}
