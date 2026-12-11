package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;

/** Swaps to an axe and hits players who are blocking with a shield. */
public class ShieldBreaker extends Module {
    public final BooleanSetting switchBack = add(new BooleanSetting("Switch Back", true));
    private int previousSlot = -1, wait, cooldown;

    public ShieldBreaker() { super("ShieldBreaker", "Disables enemy shields by hitting them with your axe.", Category.COMBAT); }

    @Override public void onTick() {
        if (mc.player == null || mc.interactionManager == null || mc.currentScreen != null) return;
        var inv = mc.player.getInventory();
        if (previousSlot >= 0 && --wait <= 0) {
            if (switchBack.get()) inv.setSelectedSlot(previousSlot);
            previousSlot = -1;
        }
        if (cooldown > 0) cooldown--;
        if (!(mc.crosshairTarget instanceof EntityHitResult eh) || !(eh.getEntity() instanceof PlayerEntity p) || !p.isBlocking()) return;
        // one axe hit is enough to disable a shield; wait for the server to show it lowered instead of hitting every tick
        if (cooldown > 0 || mc.player.isUsingItem()) return;
        int axe = -1;
        for (int i = 0; i < 9; i++) if (inv.getStack(i).getItem() instanceof AxeItem) { axe = i; break; }
        if (axe < 0) return;
        if (inv.getSelectedSlot() != axe) { if (previousSlot < 0) previousSlot = inv.getSelectedSlot(); inv.setSelectedSlot(axe); }
        mc.interactionManager.attackEntity(mc.player, p);
        mc.player.swingHand(Hand.MAIN_HAND);
        wait = 3;
        cooldown = 10;
    }
}
