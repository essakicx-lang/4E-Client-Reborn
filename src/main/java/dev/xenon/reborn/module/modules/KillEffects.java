package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;

/** Light where something you hit dies: a rising beam, a ring on the ground and a burst of sparks. Client-side only. */
public class KillEffects extends Module {
    public final BooleanSetting beam = add(new BooleanSetting("Beam", true));
    public final BooleanSetting ring = add(new BooleanSetting("Ring", true));
    public final BooleanSetting sparks = add(new BooleanSetting("Sparks", true));
    public KillEffects() { super("KillEffects", "A beam of light, a ring and a burst of sparks where something you hit dies.", Category.VISUALS); }
}
