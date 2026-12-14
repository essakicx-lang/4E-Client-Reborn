package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.ModeSetting;

/** Clear skies, rain or a storm, on your screen only. */
public class Weather extends Module {
    public final ModeSetting mode = add(new ModeSetting("Weather", "Clear", "Clear", "Rain", "Thunder"));

    /** Read by the world while drawing: {rain, thunder} strength, or null to leave the weather alone. */
    public static volatile float[] override;

    public Weather() { super("Weather", "Clear skies, rain or a storm, on your screen only.", Category.WORLD); }

    @Override public void onEnable() { onTick(); }
    @Override public void onDisable() { override = null; }

    @Override public void onTick() {
        override = switch (mode.get()) {
            case "Rain" -> new float[]{1, 0};
            case "Thunder" -> new float[]{1, 1};
            default -> new float[]{0, 0};
        };
    }

    @Override public String getSuffix() { return mode.get(); }
}
