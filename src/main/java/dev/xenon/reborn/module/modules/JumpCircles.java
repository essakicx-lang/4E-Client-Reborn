package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;

public class JumpCircles extends Module {
    public final NumberSetting radius = add(new NumberSetting("Radius", 1.4, 0.5, 4, 0.1));
    public JumpCircles() { super("JumpCircles", "Leaves an expanding circle where you jump.", Category.VISUALS); }
}
