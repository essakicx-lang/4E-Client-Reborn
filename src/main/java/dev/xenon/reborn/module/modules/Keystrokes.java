package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.ModeSetting;

/** Your movement keys, mouse buttons and space bar on screen, lighting up as you press them, with clicks per second. */
public class Keystrokes extends Module {
    public final ModeSetting side = add(new ModeSetting("Side", "Right", "Right", "Left"));
    public final BooleanSetting mouse = add(new BooleanSetting("Mouse Buttons", true));
    public final BooleanSetting cps = add(new BooleanSetting("CPS", true));
    public final BooleanSetting space = add(new BooleanSetting("Space Bar", true));

    public Keystrokes() { super("Keystrokes", "Shows your keys and mouse buttons as you press them, with CPS.", Category.HUD); }
}
