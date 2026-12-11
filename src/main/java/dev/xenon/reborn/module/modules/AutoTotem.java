package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;

/** Keeps a totem of undying in your offhand. */
public class AutoTotem extends Module {
    public final NumberSetting delay = add(new NumberSetting("Delay", 2, 0, 10, 1));
    public final dev.xenon.reborn.setting.BooleanSetting preferInventory = add(new dev.xenon.reborn.setting.BooleanSetting("Keep Hotbar Totems", true));
    private int timer;

    public AutoTotem() { super("AutoTotem", "Moves a totem into your offhand whenever it is empty.", Category.COMBAT); }

    @Override public void onTick() {
        if (mc.player == null || mc.interactionManager == null) return;
        if (mc.player.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) { timer = delay.get().intValue(); return; }
        if (timer > 0) { timer--; return; }
        if (mc.currentScreen instanceof HandledScreen<?> && !(mc.currentScreen instanceof InventoryScreen)) return;
        if (!mc.player.currentScreenHandler.getCursorStack().isEmpty()) return; // don't fight an item you are dragging
        var inv = mc.player.getInventory();
        // main inventory first, so the totems you keep on the hotbar for manual swaps stay there
        for (int n = 0; n < 36; n++) {
            int i = preferInventory.get() ? (n + 9) % 36 : n;
            if (!inv.getStack(i).isOf(Items.TOTEM_OF_UNDYING)) continue;
            int handlerSlot = i < 9 ? 36 + i : i; // hotbar lives at 36-44 in the player screen
            mc.interactionManager.clickSlot(mc.player.playerScreenHandler.syncId, handlerSlot, 40, SlotActionType.SWAP, mc.player);
            timer = delay.get().intValue();
            return;
        }
    }
}
