package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.ArrayList;
import java.util.List;

/** Highlights 1x1 holes fully surrounded by blast-proof blocks (safe spots in crystal PvP). */
public class HoleESP extends Module {
    public final NumberSetting range = add(new NumberSetting("Range", 8, 3, 16, 1));
    public record Hole(BlockPos pos, boolean bedrock) {}
    public final List<Hole> holes = new ArrayList<>();
    private int timer;

    public HoleESP() { super("HoleESP", "Shows safe obsidian / bedrock holes around you for crystal PvP.", Category.UTILITIES); }

    @Override public void onDisable() { holes.clear(); }

    @Override public void onTick() {
        if (++timer % 5 != 0) return; // 4 times a second is plenty
        holes.clear();
        int r = range.get().intValue();
        BlockPos me = mc.player.getBlockPos();
        for (BlockPos p : BlockPos.iterate(me.add(-r, -4, -r), me.add(r, 3, r))) {
            if (!mc.world.getBlockState(p).isAir() || !mc.world.getBlockState(p.up()).isAir() || !mc.world.getBlockState(p.up(2)).isAir()) continue;
            boolean ok = true, allBedrock = true;
            for (Direction d : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                var b = mc.world.getBlockState(p.offset(d)).getBlock();
                if (b == Blocks.BEDROCK) continue;
                allBedrock = false;
                if (b != Blocks.OBSIDIAN && b != Blocks.CRYING_OBSIDIAN && b != Blocks.REINFORCED_DEEPSLATE && b != Blocks.ENDER_CHEST
                        && b != Blocks.RESPAWN_ANCHOR && b != Blocks.NETHERITE_BLOCK) { ok = false; break; }
            }
            if (ok) holes.add(new Hole(p.toImmutable(), allBedrock));
        }
    }
}
