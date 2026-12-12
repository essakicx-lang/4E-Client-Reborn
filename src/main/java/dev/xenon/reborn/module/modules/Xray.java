package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import dev.xenon.reborn.util.NightVision;

import java.util.HashSet;
import java.util.Set;

/** Client-side Xray: hides every block except ores and valuables, then rebuilds the world mesh. */
public class Xray extends Module {
    public final BooleanSetting ores = add(new BooleanSetting("Ores", true));
    public final BooleanSetting debris = add(new BooleanSetting("Ancient Debris", true));
    public final BooleanSetting spawners = add(new BooleanSetting("Spawners", true));
    public final BooleanSetting storage = add(new BooleanSetting("Storage", true));
    public final BooleanSetting fluids = add(new BooleanSetting("Show Fluids", false));

    /** Read from chunk-building threads, so swapped whole rather than modified. */
    public static volatile boolean active;
    public static volatile boolean showFluids;
    private static volatile Set<Block> visible = Set.of();

    public Xray() { super("Xray", "See ores, debris and spawners through the ground (client-side).", Category.RENDER); }

    public static boolean isVisible(Block b) { return visible.contains(b); }

    private void rebuild() {
        Set<Block> s = new HashSet<>();
        if (ores.get()) s.addAll(Set.of(Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE,
                Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE, Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.REDSTONE_ORE,
                Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE, Blocks.DIAMOND_ORE,
                Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE, Blocks.NETHER_GOLD_ORE,
                Blocks.NETHER_QUARTZ_ORE, Blocks.RAW_IRON_BLOCK, Blocks.RAW_GOLD_BLOCK, Blocks.RAW_COPPER_BLOCK));
        if (debris.get()) s.add(Blocks.ANCIENT_DEBRIS);
        if (spawners.get()) { s.add(Blocks.SPAWNER); s.add(Blocks.TRIAL_SPAWNER); s.add(Blocks.VAULT); }
        if (storage.get()) s.addAll(Set.of(Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL, Blocks.ENDER_CHEST, Blocks.SHULKER_BOX));
        visible = s;
        showFluids = fluids.get();
    }

    private int lastHash;

    @Override public void onEnable() {
        rebuild();
        lastHash = settingsHash();
        active = true;
        if (mc.worldRenderer != null) mc.worldRenderer.reload();
    }

    @Override public void onDisable() {
        active = false;
        if (mc.worldRenderer != null) mc.worldRenderer.reload();
        if (!dev.xenon.reborn.module.ModuleManager.get(Fullbright.class).isEnabled()) NightVision.clear(mc);
    }

    private int settingsHash() { return java.util.Objects.hash(ores.get(), debris.get(), spawners.get(), storage.get(), fluids.get()); }

    @Override public void onTick() {
        if (settingsHash() != lastHash) { lastHash = settingsHash(); rebuild(); mc.worldRenderer.reload(); }
        NightVision.keep(mc); // ores sit in darkness, so light them up
    }
}
