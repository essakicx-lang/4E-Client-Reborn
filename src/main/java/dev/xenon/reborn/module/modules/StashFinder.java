package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Flags loaded chunks holding lots of containers (chests, barrels, shulkers): the classic sign of a stash.
 * Only reads chunks your client already has loaded.
 */
public class StashFinder extends Module {
    public final NumberSetting minContainers = add(new NumberSetting("Min Containers", 8, 2, 60, 1));
    public final BooleanSetting shulkers = add(new BooleanSetting("Count Shulkers", true));
    public final BooleanSetting barrels = add(new BooleanSetting("Count Barrels", true));
    public final BooleanSetting highlight = add(new BooleanSetting("Highlight", true));
    public final BooleanSetting alerts = add(new BooleanSetting("Alerts", true));
    public final BooleanSetting chat = add(new BooleanSetting("Log To Chat", true));

    /** A chunk that passed the threshold: how many containers and the box around them. */
    public record Stash(ChunkPos chunk, int count, Box bounds) {}

    private final Map<Long, Stash> stashes = new LinkedHashMap<>();
    private final Set<Long> announced = new HashSet<>();
    private Object lastWorld;
    private int timer;

    public StashFinder() { super("StashFinder", "Flags chunks with lots of chests, barrels and shulkers: likely stashes.", Category.RENDER); }

    public Map<Long, Stash> stashes() { return stashes; }

    @Override public String getSuffix() { return stashes.isEmpty() ? null : String.valueOf(stashes.size()); }

    @Override public void onDisable() { stashes.clear(); announced.clear(); lastWorld = null; }

    @Override public void onTick() {
        if (mc.world != lastWorld) { stashes.clear(); announced.clear(); lastWorld = mc.world; }
        if (++timer % 20 != 0) return; // once a second is plenty
        int r = mc.options.getClampedViewDistance();
        ChunkPos me = mc.player.getChunkPos();
        for (int cx = me.x - r; cx <= me.x + r; cx++) for (int cz = me.z - r; cz <= me.z + r; cz++) {
            if (!(mc.world.getChunkManager().getChunk(cx, cz, ChunkStatus.FULL, false) instanceof WorldChunk chunk)) continue;
            int count = 0;
            int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
            for (BlockEntity be : chunk.getBlockEntities().values()) {
                if (!counts(be)) continue;
                count++;
                BlockPos p = be.getPos();
                x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
                x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
            }
            long key = chunk.getPos().toLong();
            if (count < minContainers.get()) { stashes.remove(key); continue; }
            Stash s = new Stash(chunk.getPos(), count, new Box(x0, y0, z0, x1 + 1, y1 + 1, z1 + 1));
            stashes.put(key, s);
            if (announced.add(key)) announce(s);
        }
    }

    private boolean counts(BlockEntity be) {
        if (be instanceof ChestBlockEntity) return true; // includes trapped chests
        if (be instanceof ShulkerBoxBlockEntity) return shulkers.get();
        if (be instanceof BarrelBlockEntity) return barrels.get();
        return false;
    }

    private void announce(Stash s) {
        int x = s.chunk().getCenterX(), z = s.chunk().getCenterZ();
        String msg = "Stash: " + s.count() + " containers at " + x + ", " + z;
        if (alerts.get()) ModuleManager.get(Notifications.class).alert(this, msg);
        if (chat.get() && mc.inGameHud != null)
            mc.inGameHud.getChatHud().addMessage(Text.literal("[4E] ").formatted(Formatting.GOLD).append(Text.literal(msg).formatted(Formatting.WHITE)));
    }
}
