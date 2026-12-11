package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import dev.xenon.reborn.util.InvUtil;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/**
 * Crosshair crystal macro: while you hold right-click it places a crystal on the obsidian you look at
 * and instantly breaks any crystal under your crosshair. Can place the obsidian for you first.
 */
public class AutoCrystal extends Module {
    public final NumberSetting placeDelay = add(new NumberSetting("Place Delay", 1, 0, 10, 1));
    public final NumberSetting breakDelay = add(new NumberSetting("Break Delay", 1, 0, 10, 1));
    public final BooleanSetting placeObsidian = add(new BooleanSetting("Place Obsidian", true));
    public final BooleanSetting holdRmb = add(new BooleanSetting("Hold Right-Click", true));
    public final BooleanSetting switchBack = add(new BooleanSetting("Switch Back", true));
    public final BooleanSetting pauseEating = add(new BooleanSetting("Pause While Eating", true));
    public final BooleanSetting topOnly = add(new BooleanSetting("Top Face Only", false));

    private int placeTimer, breakTimer, previousSlot = -1;

    public AutoCrystal() { super("AutoCrystal", "Places and breaks end crystals where you look. Can place obsidian too.", Category.COMBAT); }

    @Override public String getSuffix() { return placeObsidian.get() ? "Obby" : null; }

    @Override public void onTick() {
        if (placeTimer > 0) placeTimer--;
        if (breakTimer > 0) breakTimer--;
        if (mc.player == null || mc.world == null || mc.interactionManager == null || mc.currentScreen != null) return;
        if (holdRmb.get() && !mc.options.useKey.isPressed()) { restore(); return; }
        if (pauseEating.get() && mc.player.isUsingItem()) return;

        // 1) break the crystal under the crosshair
        if (mc.crosshairTarget instanceof EntityHitResult eh && eh.getEntity() instanceof EndCrystalEntity crystal) {
            if (breakTimer == 0 && crystal.isAlive()) {
                mc.interactionManager.attackEntity(mc.player, crystal);
                mc.player.swingHand(Hand.MAIN_HAND);
                breakTimer = breakDelay.get().intValue();
            }
            return;
        }
        if (!(mc.crosshairTarget instanceof BlockHitResult bh) || placeTimer > 0) return;
        BlockPos pos = bh.getBlockPos();
        BlockState state = mc.world.getBlockState(pos);

        // 2) place a crystal on obsidian / bedrock
        if (state.isOf(Blocks.OBSIDIAN) || state.isOf(Blocks.BEDROCK)) {
            if (topOnly.get() && bh.getSide() != net.minecraft.util.math.Direction.UP) return;
            BlockPos up = pos.up();
            if (!mc.world.isAir(up)) return;
            // a crystal already sitting there: hit it instead of trying to place into it
            for (var e : mc.world.getOtherEntities(null, new Box(up).stretch(0, 1, 0))) {
                if (e instanceof EndCrystalEntity c && c.isAlive() && breakTimer == 0) {
                    mc.interactionManager.attackEntity(mc.player, c);
                    mc.player.swingHand(Hand.MAIN_HAND);
                    breakTimer = breakDelay.get().intValue();
                }
                return;
            }
            if (use(Items.END_CRYSTAL, bh)) placeTimer = placeDelay.get().intValue();
            return;
        }

        // 3) no obsidian here yet: put some down
        if (placeObsidian.get() && !state.isAir() && mc.world.isAir(pos.offset(bh.getSide()))) {
            if (use(Items.OBSIDIAN, bh)) placeTimer = placeDelay.get().intValue();
        }
    }

    private boolean use(net.minecraft.item.Item item, BlockHitResult hit) {
        int before = mc.player.getInventory().getSelectedSlot();
        if (!InvUtil.select(item)) return false;
        if (previousSlot < 0 && before != mc.player.getInventory().getSelectedSlot()) previousSlot = before;
        mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hit);
        mc.player.swingHand(Hand.MAIN_HAND);
        return true;
    }

    private void restore() {
        if (previousSlot >= 0 && switchBack.get()) mc.player.getInventory().setSelectedSlot(previousSlot);
        previousSlot = -1;
    }

    @Override public void onDisable() { if (mc.player != null) restore(); }
}
