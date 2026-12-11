package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import dev.xenon.reborn.util.ChunkScanner;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;

import java.util.Objects;
import java.util.Set;

/**
 * ChunkFinder V3: scores every loaded chunk for signs of players (rotated deepslate, crafted blocks,
 * storage) and highlights the suspicious ones. Purely client-side; it only reads chunks you have loaded.
 */
public class ChunkFinder extends Module {
    public final BooleanSetting deepslate = add(new BooleanSetting("Rotated Deepslate", true));
    public final BooleanSetting crafted = add(new BooleanSetting("Crafted Blocks", true));
    public final BooleanSetting storage = add(new BooleanSetting("Storage", true));
    public final NumberSetting minScore = add(new NumberSetting("Min Score", 6, 1, 40, 1));
    public final NumberSetting height = add(new NumberSetting("Render Y Offset", -1, -10, 10, 1));
    public final BooleanSetting alerts = add(new BooleanSetting("Alerts", true));

    private static final Set<Block> CRAFTED = Set.of(
            Blocks.CRAFTING_TABLE, Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER, Blocks.ANVIL, Blocks.CHIPPED_ANVIL,
            Blocks.DAMAGED_ANVIL, Blocks.ENCHANTING_TABLE, Blocks.BREWING_STAND, Blocks.ENDER_CHEST, Blocks.BEACON,
            Blocks.HOPPER, Blocks.PISTON, Blocks.STICKY_PISTON, Blocks.OBSERVER, Blocks.REDSTONE_WIRE, Blocks.REPEATER,
            Blocks.COMPARATOR, Blocks.NOTE_BLOCK, Blocks.RESPAWN_ANCHOR, Blocks.LODESTONE, Blocks.SMITHING_TABLE,
            Blocks.GRINDSTONE, Blocks.STONECUTTER, Blocks.LOOM, Blocks.CARTOGRAPHY_TABLE, Blocks.JUKEBOX,
            Blocks.WHITE_BED, Blocks.RED_BED, Blocks.BLACK_BED, Blocks.BLUE_BED, Blocks.LIGHT_BLUE_BED, Blocks.GREEN_BED,
            Blocks.YELLOW_BED, Blocks.PURPLE_BED, Blocks.PINK_BED, Blocks.ORANGE_BED, Blocks.GRAY_BED, Blocks.LIGHT_GRAY_BED,
            Blocks.CYAN_BED, Blocks.BROWN_BED, Blocks.LIME_BED, Blocks.MAGENTA_BED, Blocks.GLASS, Blocks.GLASS_PANE,
            Blocks.NETHERITE_BLOCK, Blocks.DIAMOND_BLOCK, Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK, Blocks.EMERALD_BLOCK,
            Blocks.CRYING_OBSIDIAN, Blocks.SHROOMLIGHT, Blocks.SEA_LANTERN);

    public ChunkFinder() { super("ChunkFinder V3", "Finds chunks with signs of players: rotated deepslate, crafted blocks and storage.", Category.BASEFINDING); }

    private final java.util.Set<Long> alerted = new java.util.HashSet<>();
    private Object alertWorld;

    @Override public void onDisable() { ChunkScanner.clear(); alerted.clear(); }

    /** Pops a toast the first time a chunk crosses the score threshold. */
    public void checkAlerts() {
        if (!isEnabled() || !alerts.get() || mc.player == null) return;
        if (mc.world != alertWorld) { alerted.clear(); alertWorld = mc.world; } // same chunk numbers, different world
        for (var e : ChunkScanner.results().entrySet()) {
            if (e.getValue().score < minScore.get() || !alerted.add(e.getKey())) continue;
            int x = (net.minecraft.util.math.ChunkPos.getPackedX(e.getKey()) << 4) + 8, z = (net.minecraft.util.math.ChunkPos.getPackedZ(e.getKey()) << 4) + 8;
            dev.xenon.reborn.module.ModuleManager.get(Notifications.class).alert(this, "Chunk at " + x + ", " + z + "  (score " + e.getValue().score + ")");
        }
    }

    public boolean interesting(BlockState s) {
        if (deepslate.get() && s.isOf(Blocks.DEEPSLATE) && s.get(Properties.AXIS) != Direction.Axis.Y) return true;
        return crafted.get() && CRAFTED.contains(s.getBlock());
    }

    public int score(ChunkScanner.Result r) {
        int s = 0;
        if (deepslate.get()) s += Math.min(30, r.rotatedDeepslate * 3);
        if (crafted.get()) s += Math.min(20, r.playerBlocks);
        if (storage.get()) s += Math.min(30, r.storage * 2);
        return s;
    }

    public int settingsHash() { return Objects.hash(deepslate.get(), crafted.get(), storage.get()); }
}
