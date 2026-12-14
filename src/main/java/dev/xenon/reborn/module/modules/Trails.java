package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.*;

/** A glowing ribbon that follows you (and other players, if you like) and fades out behind. */
public class Trails extends Module {
    public final NumberSetting length = add(new NumberSetting("Length", 1.2, 0.3, 3, 0.1));
    public final NumberSetting width = add(new NumberSetting("Width", 0.2, 0.05, 0.6, 0.05));
    public final BooleanSetting self = add(new BooleanSetting("You", true));
    public final BooleanSetting others = add(new BooleanSetting("Other Players", false));

    /** A point the trail passed through, and when. */
    public record Point(Vec3d pos, long time) {}

    private final Map<Integer, ArrayDeque<Point>> trails = new HashMap<>();
    private Object world;

    public Trails() { super("Trails", "A glowing ribbon that follows you and fades out behind.", Category.VISUALS); }

    @Override public void onDisable() { trails.clear(); }

    public Map<Integer, ArrayDeque<Point>> trails() { return trails; }

    /** Where on the body the ribbon runs: along the ground when walking, through the middle when flying. */
    public static Vec3d anchor(Entity e, Vec3d feet) {
        boolean flying = e instanceof PlayerEntity p && (p.isGliding() || p.getAbilities().flying);
        return feet.add(0, flying ? e.getHeight() * 0.5 : 0.12, 0);
    }

    @Override public void onTick() {
        if (mc.world == null || mc.player == null) { trails.clear(); return; }
        if (mc.world != world) { trails.clear(); world = mc.world; }
        long now = System.currentTimeMillis(), life = (long) (length.get() * 1000);
        Set<Integer> live = new HashSet<>();
        for (PlayerEntity p : mc.world.getPlayers()) {
            if (p == mc.player ? !self.get() : !others.get()) continue;
            if (!p.isAlive() || p.isSpectator()) continue;
            live.add(p.getId());
            ArrayDeque<Point> q = trails.computeIfAbsent(p.getId(), k -> new ArrayDeque<>());
            Vec3d at = anchor(p, p.getEntityPos());
            Point lastP = q.peekLast();
            if (lastP != null && lastP.pos().squaredDistanceTo(at) > 64) q.clear(); // teleported: start a new trail
            if (lastP == null || lastP.pos().squaredDistanceTo(at) > 0.0004) q.addLast(new Point(at, now));
            while (!q.isEmpty() && now - q.peekFirst().time() > life) q.pollFirst();
        }
        trails.keySet().retainAll(live);
    }
}
