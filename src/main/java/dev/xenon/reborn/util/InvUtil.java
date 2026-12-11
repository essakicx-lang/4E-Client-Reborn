package dev.xenon.reborn.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Item;

public final class InvUtil {
    private InvUtil() {}

    /** Hotbar slot (0-8) holding the item, or -1. Prefers the currently selected slot. */
    public static int findHotbar(Item item) {
        var inv = MinecraftClient.getInstance().player.getInventory();
        if (inv.getSelectedStack().isOf(item)) return inv.getSelectedSlot();
        for (int i = 0; i < 9; i++) if (inv.getStack(i).isOf(item)) return i;
        return -1;
    }

    /** Selects the slot holding the item. Returns false if it is not in the hotbar. */
    public static boolean select(Item item) {
        int slot = findHotbar(item);
        if (slot < 0) return false;
        MinecraftClient.getInstance().player.getInventory().setSelectedSlot(slot);
        return true;
    }
}
