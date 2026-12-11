package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.particle.ParticleTypes;

/** Ambient glowing fireflies drifting around you (client-side particles only). */
public class Fireflies extends Module {
    public final NumberSetting amount = add(new NumberSetting("Amount", 3, 1, 10, 1));
    public final NumberSetting range = add(new NumberSetting("Range", 12, 4, 24, 1));
    public Fireflies() { super("Fireflies", "Glowing fireflies float in the air around you.", Category.RENDER); }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null) return;
        double r = range.get();
        for (int i = 0; i < amount.get(); i++) {
            double x = mc.player.getX() + (Math.random() * 2 - 1) * r;
            double z = mc.player.getZ() + (Math.random() * 2 - 1) * r;
            double y = mc.player.getY() + Math.random() * 4 - 0.5;
            mc.world.addParticleClient(ParticleTypes.FIREFLY, x, y, z, 0, 0, 0);
        }
    }
}
