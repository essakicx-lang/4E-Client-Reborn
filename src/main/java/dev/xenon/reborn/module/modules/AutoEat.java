package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/** Eats the best food in your hotbar when your hunger drops. */
public class AutoEat extends Module {
    public final NumberSetting hunger = add(new NumberSetting("Hunger", 14, 1, 19, 1));
    public final dev.xenon.reborn.setting.BooleanSetting gapples = add(new dev.xenon.reborn.setting.BooleanSetting("Eat Golden Apples", false));
    private boolean eating;
    private int previousSlot = -1, eatSlot = -1;

    public AutoEat() { super("AutoEat", "Eats automatically when your hunger gets low.", Category.UTILITIES); }

    private boolean edible(ItemStack s) {
        if (!gapples.get() && (s.isOf(Items.GOLDEN_APPLE) || s.isOf(Items.ENCHANTED_GOLDEN_APPLE))) return false;
        return s.get(DataComponentTypes.FOOD) != null && !s.isOf(Items.ROTTEN_FLESH) && !s.isOf(Items.SPIDER_EYE)
                && !s.isOf(Items.POISONOUS_POTATO) && !s.isOf(Items.PUFFERFISH) && !s.isOf(Items.CHORUS_FRUIT);
    }

    @Override public void onTick() {
        if (mc.player == null) return;
        if (mc.currentScreen != null) { if (eating) stop(); return; } // never leave the use key held behind a menu
        var inv = mc.player.getInventory();
        int food = mc.player.getHungerManager().getFoodLevel();
        if (eating) {
            if (food >= 20 || !edible(inv.getSelectedStack())) { stop(); return; }
            mc.options.useKey.setPressed(true);
            return;
        }
        if (food > hunger.get() || mc.options.attackKey.isPressed()) return;
        int best = -1, bestNutrition = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getStack(i);
            if (!edible(s)) continue;
            int n = s.get(DataComponentTypes.FOOD).nutrition();
            if (n > bestNutrition) { bestNutrition = n; best = i; }
        }
        if (best < 0) return;
        previousSlot = inv.getSelectedSlot();
        eatSlot = best;
        inv.setSelectedSlot(best);
        eating = true;
        mc.options.useKey.setPressed(true);
    }

    private void stop() {
        eating = false;
        mc.options.useKey.setPressed(false);
        // switch back only if you are still on the food slot: a slot you picked yourself is left alone
        if (previousSlot >= 0 && mc.player != null && mc.player.getInventory().getSelectedSlot() == eatSlot)
            mc.player.getInventory().setSelectedSlot(previousSlot);
        previousSlot = -1;
        eatSlot = -1;
    }

    @Override public void onDisable() { if (eating) stop(); }
}
