package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.ModeSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.entity.state.FelineEntityRenderState;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.CatVariant;
import net.minecraft.entity.passive.CatVariants;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;

/**
 * Turns you into Mei Mei, the brown cat from the "tole tole" meme. Only on your screen: each player that is swapped
 * gets a cat that never joins the world, copies their position, turning, walking, sneaking and hits every frame, and
 * is drawn in their place.
 */
public class MeiMeify extends Module {
    public final ModeSetting coat = add(new ModeSetting("Coat", "Mei Mei", "Mei Mei", "Ginger", "Calico", "Siamese", "Black", "White", "Grey"));
    public final NumberSetting size = add(new NumberSetting("Size", 1.5, 0.5, 3.0, 0.1));
    public final BooleanSetting others = add(new BooleanSetting("Other Players", false));
    public final BooleanSetting meow = add(new BooleanSetting("Meow", true));

    private final Map<Integer, CatEntity> cats = new HashMap<>();
    private World catWorld;

    public MeiMeify() { super("Mei Meify", "Turns you into Mei Mei, the tole tole cat (third person).", Category.RENDER); }

    @Override public void onEnable() {
        if (meow.get() && mc.player != null) mc.getSoundManager().play(PositionedSoundInstance.ui(SoundEvents.ENTITY_CAT_AMBIENT, 1f));
    }

    @Override public void onDisable() { cats.clear(); }

    @Override public void onTick() {
        // forget the cats of players who left
        if (mc.world != null) cats.keySet().removeIf(id -> mc.world.getEntityById(id) == null);
    }

    public boolean applies(Object entity) {
        if (!isEnabled() || !(entity instanceof PlayerEntity p) || mc.world == null) return false;
        return p == mc.player || others.get();
    }

    private RegistryKey<CatVariant> variant() {
        return switch (coat.get()) {
            case "Ginger" -> CatVariants.RED;
            case "Calico" -> CatVariants.CALICO;
            case "Siamese" -> CatVariants.SIAMESE;
            case "Black" -> CatVariants.ALL_BLACK;
            case "White" -> CatVariants.WHITE;
            case "Grey" -> CatVariants.BRITISH_SHORTHAIR;
            default -> CatVariants.TABBY; // Mei Mei is a brown tabby
        };
    }

    /** The stand-in cat for {@code p}, moved into the exact pose the player is in this frame. */
    public CatEntity catFor(PlayerEntity p) {
        if (catWorld != mc.world) { cats.clear(); catWorld = mc.world; }
        CatEntity cat = cats.computeIfAbsent(p.getId(), id -> new CatEntity(EntityType.CAT, mc.world));
        mc.world.getRegistryManager().getOrThrow(RegistryKeys.CAT_VARIANT).getOptional(variant())
                .ifPresent(v -> { if (cat.getVariant() != v) cat.setComponent(DataComponentTypes.CAT_VARIANT, v); });
        cat.setPos(p.getX(), p.getY(), p.getZ());
        cat.lastX = p.lastX; cat.lastY = p.lastY; cat.lastZ = p.lastZ;
        cat.lastRenderX = p.lastRenderX; cat.lastRenderY = p.lastRenderY; cat.lastRenderZ = p.lastRenderZ;
        cat.setYaw(p.getYaw()); cat.lastYaw = p.lastYaw;
        cat.setPitch(p.getPitch()); cat.lastPitch = p.lastPitch;
        cat.bodyYaw = p.bodyYaw; cat.lastBodyYaw = p.lastBodyYaw;
        cat.headYaw = p.headYaw; cat.lastHeadYaw = p.lastHeadYaw;
        cat.age = p.age;
        cat.hurtTime = p.hurtTime;
        cat.setOnGround(p.isOnGround());
        return cat;
    }

    /** Copies what the cat's own update can't know (legs, crouching, sprinting, riding) and applies the size. */
    public void finish(PlayerEntity p, EntityRenderState s, float tickDelta) {
        if (s instanceof LivingEntityRenderState l) {
            l.limbSwingAnimationProgress = p.limbAnimator.getAnimationProgress(tickDelta);
            l.limbSwingAmplitude = Math.min(1f, p.limbAnimator.getAmplitude(tickDelta));
            l.baseScale *= size.get().floatValue();
            l.hurt = p.hurtTime > 0;
            l.invisibleToPlayer = false;
        }
        if (s instanceof FelineEntityRenderState f) {
            f.inSneakingPose = p.isInSneakingPose();
            f.sprinting = p.isSprinting();
            f.inSittingPose = p.hasVehicle();
        }
        s.invisible = p.isInvisible() && p != mc.player;
        s.onFire = p.isOnFire();
        if (p != mc.player) { // other players keep their name above the cat
            s.displayName = p.getDisplayName();
            s.nameLabelPos = new Vec3d(0, s.height * size.get() + 0.5, 0);
        }
    }
}
