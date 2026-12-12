package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.ModeSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.CopperChestBlock;
import net.minecraft.block.entity.*;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.DyeColor;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.shape.VoxelShape;

/**
 * Solid, colour-coded boxes on storage blocks through walls. Every kind of container has its own colour,
 * boxes follow the block's real shape (a double chest is one box) and tracers start at your crosshair.
 */
public class StorageESP extends Module {
    public final BooleanSetting chests = add(new BooleanSetting("Chests", true));
    public final BooleanSetting enderChests = add(new BooleanSetting("Ender Chests", true));
    public final BooleanSetting shulkers = add(new BooleanSetting("Shulkers", true));
    public final BooleanSetting barrels = add(new BooleanSetting("Barrels", true));
    public final BooleanSetting spawners = add(new BooleanSetting("Spawners", true));
    public final BooleanSetting furnaces = add(new BooleanSetting("Furnaces", false));
    public final BooleanSetting hoppers = add(new BooleanSetting("Hoppers & Droppers", false));
    public final BooleanSetting others = add(new BooleanSetting("Tables & Stands", false));
    public final NumberSetting range = add(new NumberSetting("Range", 8, 1, 32, 1));
    public final NumberSetting opacity = add(new NumberSetting("Fill Opacity", 0.45, 0.1, 1, 0.05));
    public final BooleanSetting outline = add(new BooleanSetting("Outline", true));
    public final BooleanSetting tracers = add(new BooleanSetting("Tracers", false));
    public final ModeSetting tracerOrigin = add(new ModeSetting("Tracer Origin", "Crosshair", "Crosshair", "Body", "Feet"));

    public StorageESP() { super("StorageESP", "Solid colour-coded boxes on chests, shulkers, spawners and more.", Category.RENDER); }

    // one colour per kind of block, picked to stay apart from each other on any theme
    public static final int CHEST = 0xFFF2A23A, TRAPPED = 0xFFFF5F3D, COPPER = 0xFFE0855A, ENDER = 0xFF8C4DFF,
            SHULKER = 0xFFC75CFF, BARREL = 0xFFFF8C8C, SPAWNER = 0xFF9C8CD0, FURNACE = 0xFFA4AAB4,
            HOPPER = 0xFF6F7884, ENCHANT = 0xFF5A63FF, BREWING = 0xFFFFD24D, BEACON = 0xFF4DF0E0;

    /** Colour for a block entity, or 0 if it shouldn't be shown. */
    public int color(BlockEntity be) {
        if (be instanceof ShulkerBoxBlockEntity s) return shulkers.get() ? shulkerColor(s.getColor()) : 0;
        if (be instanceof EnderChestBlockEntity) return enderChests.get() ? ENDER : 0;
        if (be instanceof TrappedChestBlockEntity) return chests.get() ? TRAPPED : 0;
        if (be instanceof ChestBlockEntity) return !chests.get() ? 0 : be.getCachedState().getBlock() instanceof CopperChestBlock ? COPPER : CHEST;
        if (be instanceof BarrelBlockEntity) return barrels.get() ? BARREL : 0;
        if (be instanceof MobSpawnerBlockEntity || be instanceof TrialSpawnerBlockEntity) return spawners.get() ? SPAWNER : 0;
        if (be instanceof AbstractFurnaceBlockEntity) return furnaces.get() ? FURNACE : 0;
        if (be instanceof HopperBlockEntity || be instanceof DispenserBlockEntity || be instanceof CrafterBlockEntity) return hoppers.get() ? HOPPER : 0;
        if (be instanceof EnchantingTableBlockEntity) return others.get() ? ENCHANT : 0;
        if (be instanceof BrewingStandBlockEntity) return others.get() ? BREWING : 0;
        if (be instanceof BeaconBlockEntity) return others.get() ? BEACON : 0;
        return 0;
    }

    /** Dyed shulkers keep their dye, brightened a little so dark dyes still show up through walls. */
    private static int shulkerColor(DyeColor dye) {
        if (dye == null) return SHULKER;
        int c = 0xFF000000 | dye.getEntityColor();
        return dev.xenon.reborn.util.Theme.lerp(c, 0xFFFFFFFF, dye == DyeColor.BLACK || dye == DyeColor.GRAY || dye == DyeColor.BROWN ? 0.3f : 0.12f);
    }

    /**
     * The box to draw for a block entity: the block's real outline, with both halves of a double chest joined.
     * Null for the half of a double chest that its partner already covers.
     */
    public static Box box(ClientWorld world, BlockEntity be) {
        BlockPos pos = be.getPos();
        BlockState st = be.getCachedState();
        Box b = shape(world, pos, st);
        if (st.getBlock() instanceof ChestBlock && st.contains(ChestBlock.CHEST_TYPE) && st.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE) {
            BlockPos other = pos.offset(ChestBlock.getFacing(st));
            BlockState os = world.getBlockState(other);
            if (os.getBlock() == st.getBlock() && os.contains(ChestBlock.CHEST_TYPE) && os.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE) {
                if (st.get(ChestBlock.CHEST_TYPE) == ChestType.RIGHT) return null; // the left half draws the pair
                b = b.union(shape(world, other, os));
            }
        }
        return b;
    }

    private static Box shape(ClientWorld world, BlockPos pos, BlockState st) {
        VoxelShape s = st.getOutlineShape(world, pos);
        return s.isEmpty() ? new Box(pos) : s.getBoundingBox().offset(pos);
    }
}
