package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;

/** Attacks whatever is under your crosshair once your weapon is charged. */
public class TriggerBot extends Module {
    public final BooleanSetting playersOnly = add(new BooleanSetting("Players Only", true));
    public final NumberSetting cooldown = add(new NumberSetting("Cooldown", 0.95, 0.5, 1.0, 0.05));
    public final BooleanSetting crits = add(new BooleanSetting("Wait For Crits", true));
    public final BooleanSetting weaponOnly = add(new BooleanSetting("Weapon Only", false));
    public final BooleanSetting pauseEating = add(new BooleanSetting("Pause While Eating", true));

    public TriggerBot() { super("TriggerBot", "Hits the entity under your crosshair when your swing is charged.", Category.COMBAT); }

    @Override public void onTick() {
        if (mc.player == null || mc.interactionManager == null || mc.currentScreen != null) return;
        if (!(mc.crosshairTarget instanceof EntityHitResult eh) || !(eh.getEntity() instanceof LivingEntity target)) return;
        if (!target.isAlive() || (playersOnly.get() && !(target instanceof PlayerEntity))) return;
        if (mc.player.getAttackCooldownProgress(0.5f) < cooldown.get()) return;
        if (pauseEating.get() && mc.player.isUsingItem()) return;
        if (weaponOnly.get()) {
            var it = mc.player.getMainHandStack();
            if (!(it.isIn(net.minecraft.registry.tag.ItemTags.SWORDS) || it.getItem() instanceof net.minecraft.item.AxeItem || it.isOf(net.minecraft.item.Items.MACE) || it.isOf(net.minecraft.item.Items.TRIDENT))) return;
        }
        // mid-jump on the way up: hold the hit until we start falling so it lands as a critical
        if (crits.get() && !mc.player.isOnGround() && !mc.player.isTouchingWater() && !mc.player.isClimbing()
                && !mc.player.hasVehicle() && !mc.player.isGliding() && mc.player.getVelocity().y > -0.08) return;
        mc.interactionManager.attackEntity(mc.player, target);
        mc.player.swingHand(Hand.MAIN_HAND);
    }
}
