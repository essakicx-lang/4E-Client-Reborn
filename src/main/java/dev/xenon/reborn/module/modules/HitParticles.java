package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.ModeSetting;
import dev.xenon.reborn.setting.NumberSetting;

public class HitParticles extends Module {
    public final ModeSetting type = add(new ModeSetting("Type", "Sparks", "Sparks", "Totem", "Crit", "Hearts", "Flame", "Glow"));
    public final NumberSetting amount = add(new NumberSetting("Amount", 10, 1, 40, 1));
    public HitParticles() { super("HitParticles", "Bursts of particles when you hit something.", Category.VISUALS); }
    @Override public String getSuffix() { return type.get(); }
}
