package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.gui.ClickGuiScreen;
import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.ModeSetting;
import dev.xenon.reborn.setting.NumberSetting;
import org.lwjgl.glfw.GLFW;

public class ClickGui extends Module {
    public final ModeSetting style = add(new ModeSetting("Style", "Dropdown", "Dropdown", "Panel"));
    public final ModeSetting theme = add(new ModeSetting("Theme", "4E", java.util.Arrays.stream(dev.xenon.reborn.util.Theme.PRESETS).map(dev.xenon.reborn.util.Theme.Preset::name).toArray(String[]::new)));
    public final NumberSetting scale = add(new NumberSetting("Scale", 1.0, 0.6, 1.6, 0.05));
    public final ModeSetting font = add(new ModeSetting("Font", "Inter", "Inter", "Minecraft"));
    public final NumberSetting maxHeight = add(new NumberSetting("Panel Height", 520, 250, 900, 10));
    public final BooleanSetting dim = add(new BooleanSetting("Dim Background", true));

    public ClickGui() {
        super("ClickGUI", "Opens this menu. Default key: Right Shift.", Category.XENON_PLUS);
        setKey(GLFW.GLFW_KEY_RIGHT_SHIFT);
        setVisible(false);
    }

    /** Keeps the live colours in step with the Theme setting. Cheap; called every frame. */
    public void syncTheme() {
        if (!theme.get().equals(dev.xenon.reborn.util.Theme.current)) dev.xenon.reborn.util.Theme.apply(theme.get());
    }

    @Override public void onEnable() {
        mc.setScreen(style.is("Panel") ? dev.xenon.reborn.gui.PanelGuiScreen.get() : ClickGuiScreen.get());
        setEnabled(false);
    }
}
