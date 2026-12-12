package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;

public class PlayerESP extends Module {
    public final BooleanSetting glow = add(new BooleanSetting("Glow Outline", true));
    public final BooleanSetting chams = add(new BooleanSetting("Fill Chams", false));
    public final NumberSetting chamsAlpha = add(new NumberSetting("Chams Opacity", 0.45, 0.1, 1, 0.05));
    public final BooleanSetting self = add(new BooleanSetting("Self", false));
    public final BooleanSetting tracers = add(new BooleanSetting("Tracers", false));
    public final NumberSetting tracerWidth = add(new NumberSetting("Tracer Width", 1.5, 1, 4, 0.5));
    public final dev.xenon.reborn.setting.ModeSetting tracerOrigin = add(new dev.xenon.reborn.setting.ModeSetting("Tracer Origin", "Crosshair", "Crosshair", "Body", "Feet"));
    public PlayerESP() { super("PlayerESP", "Glowing outline and coloured silhouettes on players through walls, with optional tracers.", Category.RENDER); }
}
