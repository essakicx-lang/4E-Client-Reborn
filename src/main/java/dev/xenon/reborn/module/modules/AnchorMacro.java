package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import dev.xenon.reborn.util.InvUtil;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.RespawnAnchorBlock;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;

/** Hold right-click on a block: places a respawn anchor, charges it with glowstone, then detonates it. */
public class AnchorMacro extends Module {
    public final NumberSetting delay = add(new NumberSetting("Delay", 2, 0, 10, 1));
    public final NumberSetting explodeSlot = add(new NumberSetting("Explode Slot", 9, 1, 9, 1));
    public final BooleanSetting autoPlace = add(new BooleanSetting("Place Anchor", true));
    public final BooleanSetting switchBack = add(new BooleanSetting("Switch Back", true));
    public final NumberSetting charges = add(new NumberSetting("Charges", 1, 1, 4, 1));
    public final BooleanSetting pauseEating = add(new BooleanSetting("Pause While Eating", true));

    private int timer, previousSlot = -1;

    public AnchorMacro() { super("AnchorMacro", "Places, charges and blows up respawn anchors where you look.", Category.COMBAT); }

    @Override public void onTick() {
        if (timer > 0) { timer--; return; }
        if (mc.player == null || mc.world == null || mc.interactionManager == null || mc.currentScreen != null) return;
        if (!mc.options.useKey.isPressed()) { restore(); return; }
        if (pauseEating.get() && mc.player.isUsingItem()) return;
        if (!(mc.crosshairTarget instanceof BlockHitResult bh)) return;
        BlockState state = mc.world.getBlockState(bh.getBlockPos());
        var inv = mc.player.getInventory();
        int before = inv.getSelectedSlot();

        if (state.isOf(Blocks.RESPAWN_ANCHOR)) {
            if (state.get(RespawnAnchorBlock.CHARGES) < charges.get().intValue()) {
                if (!InvUtil.select(Items.GLOWSTONE)) return;
            } else {
                int slot = explodeSlot();
                if (slot < 0) return; // only glowstone in the hotbar: using it would just add charge
                inv.setSelectedSlot(slot);
            }
        } else if (autoPlace.get() && !state.isAir() && mc.world.isAir(bh.getBlockPos().offset(bh.getSide()))) {
            if (!InvUtil.select(Items.RESPAWN_ANCHOR)) return;
        } else return;

        if (previousSlot < 0 && before != inv.getSelectedSlot()) previousSlot = before;
        mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, bh);
        mc.player.swingHand(Hand.MAIN_HAND);
        timer = delay.get().intValue();
    }

    /** The chosen explode slot, or the first hotbar slot that does not hold glowstone if that one does. */
    private int explodeSlot() {
        var inv = mc.player.getInventory();
        int slot = explodeSlot.get().intValue() - 1;
        if (!inv.getStack(slot).isOf(Items.GLOWSTONE)) return slot;
        for (int i = 0; i < 9; i++) if (!inv.getStack(i).isOf(Items.GLOWSTONE) && !inv.getStack(i).isOf(Items.RESPAWN_ANCHOR)) return i;
        return -1;
    }

    private void restore() {
        if (previousSlot >= 0 && switchBack.get()) mc.player.getInventory().setSelectedSlot(previousSlot);
        previousSlot = -1;
    }

    @Override public void onDisable() { if (mc.player != null) restore(); }
}
