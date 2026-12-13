package dev.xenon.reborn.mixin;

import net.minecraft.world.gen.heightprovider.HeightProvider;
import net.minecraft.world.gen.placementmodifier.HeightRangePlacementModifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** OreSim needs the height rule of an ore placement to roll it without a full world-generation context. */
@Mixin(HeightRangePlacementModifier.class)
public interface HeightRangeAccessor {
    @Accessor("height")
    HeightProvider xenon$height();
}
