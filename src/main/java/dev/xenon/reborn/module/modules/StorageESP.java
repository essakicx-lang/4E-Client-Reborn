package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import net.minecraft.block.entity.*;

public class StorageESP extends Module {
    public final BooleanSetting chests = add(new BooleanSetting("Chests", true));
    public final BooleanSetting shulkers = add(new BooleanSetting("Shulkers", true));
    public final BooleanSetting barrels = add(new BooleanSetting("Barrels", true));
    public final BooleanSetting enderChests = add(new BooleanSetting("Ender Chests", true));
    public final BooleanSetting other = add(new BooleanSetting("Hoppers & Furnaces", false));
    public final BooleanSetting fill = add(new BooleanSetting("Fill", true));
    public final BooleanSetting tracers = add(new BooleanSetting("Tracers", false));
    public StorageESP() { super("StorageESP", "Outlines chests, shulkers, barrels and more through walls.", Category.RENDER); }

    /** Colour for a block entity, or 0 if it shouldn't be shown. */
    public int color(BlockEntity be) {
        if (be instanceof ShulkerBoxBlockEntity) return shulkers.get() ? 0xFFE070FF : 0;
        if (be instanceof EnderChestBlockEntity) return enderChests.get() ? 0xFF9A5CFF : 0;
        if (be instanceof ChestBlockEntity) return chests.get() ? 0xFFFFB13B : 0;
        if (be instanceof BarrelBlockEntity) return barrels.get() ? 0xFFC98A4B : 0;
        if (be instanceof HopperBlockEntity || be instanceof AbstractFurnaceBlockEntity || be instanceof DispenserBlockEntity)
            return other.get() ? 0xFFB8BCC6 : 0;
        return 0;
    }
}
