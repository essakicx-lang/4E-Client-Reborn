package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.gui.ClickGuiScreen;
import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.ModeSetting;
import dev.xenon.reborn.setting.NumberSetting;
import org.lwjgl.glfw.GLFW;

public class ClickGui extends Module {
    public final ModeSetting style = add(new ModeSetting("Style", "Panel", "Panel", "Dropdown"));
    public final ModeSetting theme = add(new ModeSetting("Theme", "Love", java.util.Arrays.stream(dev.xenon.reborn.util.Theme.PRESETS).map(dev.xenon.reborn.util.Theme.Preset::name).toArray(String[]::new)));
    public final NumberSetting scale = add(new NumberSetting("Scale", 1.0, 0.6, 1.6, 0.05));
    public final ModeSetting font = add(new ModeSetting("Font", "Inter", "Inter", "Minecraft"));
    public final NumberSetting maxHeight = add(new NumberSetting("Panel Height", 520, 250, 900, 10));
    public final NumberSetting opacity = add(new NumberSetting("Opacity", 0.55, 0.2, 1.0, 0.05));
    public final NumberSetting blur = add(new NumberSetting("Blur", 1.2, 0.0, 2.0, 0.1));
    public final BooleanSetting dim = add(new BooleanSetting("Dim Background", true));

    public ClickGui() {
        super("ClickGUI", "Opens this menu. Default key: Right Shift.", Category.XENON_PLUS);
        setKey(GLFW.GLFW_KEY_RIGHT_SHIFT);
        setVisible(false);
    }

    /** Alpha (0..255) of the menu's glass, from the Opacity setting: lower shows more of the blurred world behind. */
    public int glass() { return (int) Math.round(opacity.get() * 255); }

    /** Alpha for a layer that was {@code full} at full opacity, scaled the same way as the glass. */
    public int glass(int full) { return (int) Math.round(full * Math.min(1, opacity.get() / 0.7)); }

    /** Keeps the live colours in step with the Theme setting. Cheap; called every frame. */
    public void syncTheme() {
        if (!theme.get().equals(dev.xenon.reborn.util.Theme.current)) dev.xenon.reborn.util.Theme.apply(theme.get());
    }

    @Override public void onEnable() {
        mc.setScreen(style.is("Panel") ? dev.xenon.reborn.gui.PanelGuiScreen.get() : ClickGuiScreen.get());
        setEnabled(false);
    }
}
