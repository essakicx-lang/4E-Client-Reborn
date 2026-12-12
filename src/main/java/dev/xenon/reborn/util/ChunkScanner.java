package dev.xenon.reborn.util;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.BlockESP;
import dev.xenon.reborn.module.modules.ChunkFinder;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

import java.util.*;
import java.util.function.Predicate;

/**
 * Scans loaded chunks a couple per tick (nearest first) and caches what BlockESP and ChunkFinder need.
 * Sections that can't contain anything interesting are skipped with a palette check, so it stays cheap.
 */
public final class ChunkScanner {
    private ChunkScanner() {}

    public static final class Result {
        public final List<BlockPos> blocks = new ArrayList<>();
        public int rotatedDeepslate, playerBlocks, storage, score;
        public long scannedAt;
    }

    private static final Map<Long, Result> RESULTS = new HashMap<>();
    private static Object lastWorld;
    private static int settingsHash;

    public static Map<Long, Result> results() { return RESULTS; }

    public static void clear() { RESULTS.clear(); }

    public static void tick(MinecraftClient mc) {
        BlockESP esp = ModuleManager.get(BlockESP.class);
        ChunkFinder cf = ModuleManager.get(ChunkFinder.class);
        if (mc.world == null || mc.player == null || (!esp.isEnabled() && !cf.isEnabled())) { RESULTS.clear(); lastWorld = null; return; }
        int hash = Objects.hash(esp.isEnabled(), cf.isEnabled(), esp.targetsHash(), cf.settingsHash());
        if (mc.world != lastWorld || hash != settingsHash) { RESULTS.clear(); lastWorld = mc.world; settingsHash = hash; }

        int r = mc.options.getClampedViewDistance();
        ChunkPos me = mc.player.getChunkPos();
        long now = System.currentTimeMillis();
        // forget chunks that are far away
        RESULTS.keySet().removeIf(k -> Math.abs(ChunkPos.getPackedX(k) - me.x) > r + 2 || Math.abs(ChunkPos.getPackedZ(k) - me.z) > r + 2);

        // nearest chunks first; rescan every 20 s so placed / broken blocks are picked up
        int budget = 3;
        for (int ring = 0; ring <= r && budget > 0; ring++) {
            for (int dx = -ring; dx <= ring && budget > 0; dx++) for (int dz = -ring; dz <= ring && budget > 0; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                long key = ChunkPos.toLong(me.x + dx, me.z + dz);
                Result old = RESULTS.get(key);
                if (old != null && now - old.scannedAt < 20000) continue;
                if (!(mc.world.getChunkManager().getChunk(me.x + dx, me.z + dz, ChunkStatus.FULL, false) instanceof WorldChunk chunk)) continue;
                RESULTS.put(key, scan(mc, chunk, esp, cf, now));
                budget--;
            }
        }
    }

    private static Result scan(MinecraftClient mc, WorldChunk chunk, BlockESP esp, ChunkFinder cf, long now) {
        Result res = new Result();
        res.scannedAt = now;
        boolean wantEsp = esp.isEnabled(), wantCf = cf.isEnabled();
        Predicate<BlockState> espMatch = wantEsp ? esp::matches : s -> false;
        Predicate<BlockState> cfMatch = wantCf ? cf::interesting : s -> false;
        Predicate<BlockState> any = s -> espMatch.test(s) || cfMatch.test(s);
        ChunkSection[] sections = chunk.getSectionArray();
        int baseX = chunk.getPos().getStartX(), baseZ = chunk.getPos().getStartZ();
        for (int i = 0; i < sections.length; i++) {
            ChunkSection sec = sections[i];
            if (sec == null || sec.isEmpty() || !sec.hasAny(any)) continue;
            int baseY = chunk.sectionIndexToCoord(i) << 4;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState st = sec.getBlockState(x, y, z);
                if (wantEsp && espMatch.test(st) && res.blocks.size() < 2048) res.blocks.add(new BlockPos(baseX + x, baseY + y, baseZ + z));
                if (wantCf && cfMatch.test(st)) {
                    if (st.isOf(Blocks.DEEPSLATE) && st.contains(Properties.AXIS) && st.get(Properties.AXIS) != Direction.Axis.Y) res.rotatedDeepslate++;
                    else if (!st.isOf(Blocks.DEEPSLATE)) res.playerBlocks++;
                }
            }
        }
        if (wantCf) {
            for (BlockEntity be : chunk.getBlockEntities().values()) if (StorageUtil.isStorage(be)) res.storage++;
            res.score = cf.score(res);
        }
        return res;
    }
}
