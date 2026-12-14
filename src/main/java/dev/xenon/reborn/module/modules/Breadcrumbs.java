package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;

/** Leaves a line along the way you walked, so you can find your way back out of caves and tunnels. */
public class Breadcrumbs extends Module {
    public final NumberSetting length = add(new NumberSetting("Length", 1500, 100, 5000, 100));
    public final BooleanSetting throughWalls = add(new BooleanSetting("Through Walls", false));

    /** Marks a break in the line, where you teleported or changed dimension. */
    public static final Vec3d GAP = new Vec3d(Double.NaN, Double.NaN, Double.NaN);

    private final ArrayDeque<Vec3d> points = new ArrayDeque<>();
    private Vec3d last;
    private Object world;

    public Breadcrumbs() { super("Breadcrumbs", "Leaves a line along your path so you can find your way back.", Category.WORLD); }

    public ArrayDeque<Vec3d> points() { return points; }

    @Override public void onEnable() { points.clear(); last = null; }
    @Override public void onDisable() { points.clear(); last = null; }

    @Override public void onTick() {
        if (mc.world == null || mc.player == null) return;
        if (mc.world != world) { points.clear(); last = null; world = mc.world; } // new world or dimension: a new path
        Vec3d at = mc.player.getEntityPos().add(0, 0.1, 0);
        if (last != null && last.squaredDistanceTo(at) > 100) { points.addLast(GAP); last = null; } // teleported: break the line
        if (last == null || last.squaredDistanceTo(at) > 0.36) { points.addLast(at); last = at; }
        while (points.size() > length.get()) points.pollFirst();
    }
}
