package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import net.minecraft.block.BlockState;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;

public class AutoTool extends Module {
    public final BooleanSetting switchBack = add(new BooleanSetting("Switch Back", true));
    private int previousSlot = -1;

    public AutoTool() { super("AutoTool", "Picks the fastest hotbar tool for the block you mine.", Category.UTILITIES); }

    @Override public void onTick() {
        if (mc.player == null || mc.world == null) return;
        boolean mining = mc.options.attackKey.isPressed() && mc.crosshairTarget != null
                && mc.crosshairTarget.getType() == HitResult.Type.BLOCK;
        var inv = mc.player.getInventory();
        if (mining) {
            BlockState state = mc.world.getBlockState(((BlockHitResult) mc.crosshairTarget).getBlockPos());
            int best = inv.getSelectedSlot();
            float bestSpeed = inv.getStack(best).getMiningSpeedMultiplier(state);
            for (int i = 0; i < 9; i++) {
                float sp = inv.getStack(i).getMiningSpeedMultiplier(state);
                if (sp > bestSpeed) { bestSpeed = sp; best = i; }
            }
            if (best != inv.getSelectedSlot()) {
                if (previousSlot < 0) previousSlot = inv.getSelectedSlot();
                inv.setSelectedSlot(best);
            }
        } else if (previousSlot >= 0) {
            if (switchBack.get()) inv.setSelectedSlot(previousSlot);
            previousSlot = -1;
        }
    }
}
