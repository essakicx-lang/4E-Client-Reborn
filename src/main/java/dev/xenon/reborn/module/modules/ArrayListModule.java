package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.ModeSetting;

public class ArrayListModule extends Module {
    public final ModeSetting sort = add(new ModeSetting("Sort", "Length", "Length", "Alphabet"));
    public ArrayListModule() {
        super("ArrayList", "Lists your enabled modules in the top-right corner.", Category.RENDER);
        setVisible(false);
    }
}
