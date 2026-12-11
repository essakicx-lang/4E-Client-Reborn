package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;

public class NoRender extends Module {
    public final BooleanSetting hurtCam = add(new BooleanSetting("Hurt Cam", true));
    public final BooleanSetting fire = add(new BooleanSetting("Fire Overlay", true));
    public NoRender() { super("NoRender", "Removes screen shake when hit and the fire overlay.", Category.RENDER); }
}
