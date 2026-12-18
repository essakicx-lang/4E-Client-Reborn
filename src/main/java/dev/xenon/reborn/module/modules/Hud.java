package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;

public class Hud extends Module {
    public final BooleanSetting watermark = add(new BooleanSetting("Watermark", true));
    public final BooleanSetting fps = add(new BooleanSetting("FPS", true));
    public final BooleanSetting ping = add(new BooleanSetting("Ping", true));
    public final BooleanSetting server = add(new BooleanSetting("Server", true));
    public final BooleanSetting coords = add(new BooleanSetting("Coords", true));
    public final BooleanSetting totems = add(new BooleanSetting("Totems", true));
    public final BooleanSetting time = add(new BooleanSetting("Time", true));
    public final NumberSetting scale = add(new NumberSetting("Scale", 1.0, 0.6, 2.0, 0.05));

    public Hud() {
        super("HUD", "The Love Macros info bar at the top of your screen.", Category.HUD);
        setVisible(false);
    }
}
