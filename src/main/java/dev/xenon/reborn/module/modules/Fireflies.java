package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;

/** Glowing fireflies that wander and blink around you (drawn by Sparks, client-side only). */
public class Fireflies extends Module {
    public final NumberSetting amount = add(new NumberSetting("Amount", 3, 1, 10, 1));
    public final NumberSetting range = add(new NumberSetting("Range", 12, 4, 24, 1));
    public Fireflies() { super("Fireflies", "Glowing fireflies wander and blink in the air around you.", Category.VISUALS); }
}
