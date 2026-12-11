package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;

import java.util.HashSet;
import java.util.Set;

/** Shift-clicks everything out of chests, barrels and shulkers you open. */
public class ChestStealer extends Module {
    public final NumberSetting delay = add(new NumberSetting("Delay", 2, 0, 10, 1));
    public final BooleanSetting autoClose = add(new BooleanSetting("Auto Close", true));
    private int timer, openTicks, lastSync = -1;
    private boolean took;
    /** Slots whose items had nowhere to go (inventory full): skipped instead of clicked again and again. */
    private final Set<Integer> stuck = new HashSet<>();

    public ChestStealer() { super("ChestStealer", "Takes everything out of containers you open.", Category.UTILITIES); }

    @Override public void onTick() {
        if (!(mc.currentScreen instanceof GenericContainerScreen || mc.currentScreen instanceof ShulkerBoxScreen)) {
            reset(-1);
            return;
        }
        ScreenHandler h = ((HandledScreen<?>) mc.currentScreen).getScreenHandler();
        if (h.syncId != lastSync) reset(h.syncId);
        // the contents arrive just after the screen opens: give them a moment before reading the slots
        if (++openTicks < 3) return;
        if (timer > 0) { timer--; return; }
        int containerSlots = h.slots.size() - 36;
        for (int i = 0; i < containerSlots; i++) {
            if (!h.getSlot(i).hasStack() || stuck.contains(i)) continue;
            int before = h.getSlot(i).getStack().getCount();
            mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.QUICK_MOVE, mc.player);
            if (h.getSlot(i).hasStack() && h.getSlot(i).getStack().getCount() == before) stuck.add(i);
            else took = true;
            timer = delay.get().intValue();
            if (timer > 0) return;
        }
        boolean done = true;
        for (int i = 0; i < containerSlots; i++) if (h.getSlot(i).hasStack() && !stuck.contains(i)) { done = false; break; }
        // only close what was actually looted, so an empty chest you open to fill stays open
        if (done && took && autoClose.get()) mc.player.closeHandledScreen();
    }

    private void reset(int sync) {
        lastSync = sync;
        timer = 0;
        openTicks = 0;
        took = false;
        stuck.clear();
    }
}
