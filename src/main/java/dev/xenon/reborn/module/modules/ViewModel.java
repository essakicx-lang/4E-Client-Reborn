package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;

/** Moves and resizes the items held in first person. */
public class ViewModel extends Module {
    public final NumberSetting x = add(new NumberSetting("X", 0, -1, 1, 0.02));
    public final NumberSetting y = add(new NumberSetting("Y", 0, -1, 1, 0.02));
    public final NumberSetting z = add(new NumberSetting("Z", 0, -1, 1, 0.02));
    public final NumberSetting scale = add(new NumberSetting("Scale", 1, 0.3, 1.5, 0.05));

    public ViewModel() { super("ViewModel", "Move and resize the items in your hands (first person).", Category.VISUALS); }
}
