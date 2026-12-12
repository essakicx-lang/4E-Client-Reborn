package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;

import java.util.Objects;

public class BlockESP extends Module {
    public final BooleanSetting diamond = add(new BooleanSetting("Diamond", true));
    public final BooleanSetting debris = add(new BooleanSetting("Ancient Debris", true));
    public final BooleanSetting emerald = add(new BooleanSetting("Emerald", false));
    public final BooleanSetting gold = add(new BooleanSetting("Gold", false));
    public final BooleanSetting iron = add(new BooleanSetting("Iron", false));
    public final BooleanSetting spawner = add(new BooleanSetting("Spawners", true));
    public final BooleanSetting amethyst = add(new BooleanSetting("Budding Amethyst", false));
    public final BooleanSetting tracers = add(new BooleanSetting("Tracers", false));
    public final dev.xenon.reborn.setting.ModeSetting tracerOrigin = add(new dev.xenon.reborn.setting.ModeSetting("Tracer Origin", "Crosshair", "Crosshair", "Body", "Feet"));
    public final dev.xenon.reborn.setting.NumberSetting range = add(new dev.xenon.reborn.setting.NumberSetting("Range", 48, 8, 160, 4));
    public BlockESP() { super("BlockESP", "Highlights chosen blocks (ores, debris, spawners) through walls.", Category.RENDER); }

    public boolean matches(BlockState s) {
        Block b = s.getBlock();
        return diamond.get() && (b == Blocks.DIAMOND_ORE || b == Blocks.DEEPSLATE_DIAMOND_ORE)
                || debris.get() && b == Blocks.ANCIENT_DEBRIS
                || emerald.get() && (b == Blocks.EMERALD_ORE || b == Blocks.DEEPSLATE_EMERALD_ORE)
                || gold.get() && (b == Blocks.GOLD_ORE || b == Blocks.DEEPSLATE_GOLD_ORE || b == Blocks.NETHER_GOLD_ORE)
                || iron.get() && (b == Blocks.IRON_ORE || b == Blocks.DEEPSLATE_IRON_ORE)
                || spawner.get() && (b == Blocks.SPAWNER || b == Blocks.TRIAL_SPAWNER)
                || amethyst.get() && b == Blocks.BUDDING_AMETHYST;
    }

    public int color(BlockState s) {
        Block b = s.getBlock();
        if (b == Blocks.DIAMOND_ORE || b == Blocks.DEEPSLATE_DIAMOND_ORE) return 0xFF4FE8FF;
        if (b == Blocks.ANCIENT_DEBRIS) return 0xFFB0703A;
        if (b == Blocks.EMERALD_ORE || b == Blocks.DEEPSLATE_EMERALD_ORE) return 0xFF3BE07A;
        if (b == Blocks.GOLD_ORE || b == Blocks.DEEPSLATE_GOLD_ORE || b == Blocks.NETHER_GOLD_ORE) return 0xFFFFD23F;
        if (b == Blocks.IRON_ORE || b == Blocks.DEEPSLATE_IRON_ORE) return 0xFFE8C2A8;
        if (b == Blocks.SPAWNER || b == Blocks.TRIAL_SPAWNER) return 0xFFFF4D57;
        return 0xFFC9A6FF;
    }

    public int targetsHash() {
        return Objects.hash(diamond.get(), debris.get(), emerald.get(), gold.get(), iron.get(), spawner.get(), amethyst.get());
    }
}
