package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.ColorSetting;
import dev.xenon.reborn.setting.ModeSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.*;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.DyeColor;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.shape.VoxelShape;

/**
 * Solid, colour-coded boxes on storage blocks through walls, with no outline. Every kind of container has its own
 * colour, which you can change; boxes follow the block's real shape (a double chest is one box) and are shaded like
 * a block, so they read as solid. Tracers start at your crosshair.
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
    public final BooleanSetting shaded = add(new BooleanSetting("Shaded", true));
    public final ModeSetting colours = add(new ModeSetting("Colours", "Per Block", "Per Block", "Theme"));
    public final ColorSetting chestColour = add(new ColorSetting("Chest Colour", 0xF2A23A));
    public final ColorSetting trappedColour = add(new ColorSetting("Trapped Colour", 0xFF5F3D));
    public final ColorSetting enderColour = add(new ColorSetting("Ender Colour", 0x8C4DFF));
    public final ColorSetting shulkerColour = add(new ColorSetting("Shulker Colour", 0xC75CFF));
    public final BooleanSetting shulkerDyes = add(new BooleanSetting("Shulker Dyes", true));
    public final ColorSetting barrelColour = add(new ColorSetting("Barrel Colour", 0xFF8C8C));
    public final ColorSetting spawnerColour = add(new ColorSetting("Spawner Colour", 0x9C8CD0));
    public final ColorSetting furnaceColour = add(new ColorSetting("Furnace Colour", 0xA4AAB4));
    public final ColorSetting hopperColour = add(new ColorSetting("Hopper Colour", 0x6F7884));
    public final ColorSetting tableColour = add(new ColorSetting("Table Colour", 0x5A63FF));
    public final BooleanSetting tracers = add(new BooleanSetting("Tracers", false));
    public final ModeSetting tracerOrigin = add(new ModeSetting("Tracer Origin", "Crosshair", "Crosshair", "Body", "Feet"));

    public StorageESP() { super("StorageESP", "Solid colour-coded boxes on chests, shulkers, spawners and more.", Category.RENDER); }

    /** Colour for a block entity, or 0 if it shouldn't be shown. */
    public int color(BlockEntity be) {
        int c = kind(be);
        return c == 0 || !colours.is("Theme") ? c : dev.xenon.reborn.util.Theme.MID;
    }

    private int kind(BlockEntity be) {
        if (be instanceof ShulkerBoxBlockEntity s) return !shulkers.get() ? 0 : shulkerDyes.get() && s.getColor() != null ? shulkerColor(s.getColor()) : shulkerColour.get();
        if (be instanceof EnderChestBlockEntity) return enderChests.get() ? enderColour.get() : 0;
        if (be instanceof TrappedChestBlockEntity) return chests.get() ? trappedColour.get() : 0;
        if (be instanceof ChestBlockEntity) return chests.get() ? chestColour.get() : 0;
        if (be instanceof BarrelBlockEntity) return barrels.get() ? barrelColour.get() : 0;
        if (be instanceof MobSpawnerBlockEntity || be instanceof TrialSpawnerBlockEntity) return spawners.get() ? spawnerColour.get() : 0;
        if (be instanceof AbstractFurnaceBlockEntity) return furnaces.get() ? furnaceColour.get() : 0;
        if (be instanceof HopperBlockEntity || be instanceof DispenserBlockEntity || be instanceof CrafterBlockEntity) return hoppers.get() ? hopperColour.get() : 0;
        if (be instanceof EnchantingTableBlockEntity || be instanceof BrewingStandBlockEntity || be instanceof BeaconBlockEntity) return others.get() ? tableColour.get() : 0;
        return 0;
    }

    /** Dyed shulkers keep their dye, brightened a little so dark dyes still show up through walls. */
    private static int shulkerColor(DyeColor dye) {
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
