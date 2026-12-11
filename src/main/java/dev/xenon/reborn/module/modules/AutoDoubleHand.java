package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.item.Items;

/** Switches to a hotbar totem when you are low or just popped, so you hold two totems at once. */
public class AutoDoubleHand extends Module {
    public final NumberSetting health = add(new NumberSetting("Health", 8, 1, 20, 1));
    public final BooleanSetting onPop = add(new BooleanSetting("On Totem Pop", true));
    public final BooleanSetting onlyWithOffhand = add(new BooleanSetting("Only With Offhand Totem", false));
    private boolean popped, wasLow;

    public AutoDoubleHand() { super("AutoDoubleHand", "Swaps to a hotbar totem when your health is low or you pop.", Category.COMBAT); }

    /** Called when your own totem pops. */
    public void onSelfPop() { if (isEnabled() && onPop.get()) popped = true; }

    @Override public void onDisable() { popped = false; wasLow = false; }

    @Override public void onTick() {
        if (!mc.player.isAlive()) { popped = false; wasLow = false; return; }
        boolean low = mc.player.getHealth() + mc.player.getAbsorptionAmount() <= health.get();
        // switch once when you drop low (or pop), not every tick: you can still swap back to your weapon
        boolean pop = popped, drop = low && !wasLow;
        wasLow = low;
        popped = false;
        if (!(pop || drop) || mc.currentScreen != null) return;
        // the offhand check only applies to low health: right after a pop the offhand totem is gone by definition
        if (!pop && onlyWithOffhand.get() && !mc.player.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) return;
        var inv = mc.player.getInventory();
        if (inv.getSelectedStack().isOf(Items.TOTEM_OF_UNDYING)) return;
        for (int i = 0; i < 9; i++) {
            if (inv.getStack(i).isOf(Items.TOTEM_OF_UNDYING)) { inv.setSelectedSlot(i); return; }
        }
    }
}
