package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;

public class BlockOverlay extends Module {
    public final BooleanSetting fill = add(new BooleanSetting("Fill", true));
    public final BooleanSetting progress = add(new BooleanSetting("Break Progress", true));
    public BlockOverlay() { super("BlockOverlay", "A glowing outline on the block you're looking at, filling up as you mine it.", Category.VISUALS); }
}
