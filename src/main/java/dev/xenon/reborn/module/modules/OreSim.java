package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.XenonClient;
import dev.xenon.reborn.mixin.HeightRangeAccessor;
import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.ChunkRandom;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.math.random.Xoroshiro128PlusPlusRandom;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.MultiNoiseBiomeSource;
import net.minecraft.world.biome.source.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.dimension.DimensionTypes;
import net.minecraft.world.gen.HeightContext;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.feature.ConfiguredFeature;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.OreFeature;
import net.minecraft.world.gen.feature.OreFeatureConfig;
import net.minecraft.world.gen.feature.PlacedFeature;
import net.minecraft.world.gen.feature.util.PlacedFeatureIndexer;
import net.minecraft.world.gen.heightprovider.HeightProvider;
import net.minecraft.world.gen.placementmodifier.BiomePlacementModifier;
import net.minecraft.world.gen.placementmodifier.HeightRangePlacementModifier;
import net.minecraft.world.gen.placementmodifier.PlacementModifier;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * OreSim: works out where the world generator put ores, from the world's seed, for the chunks you have loaded.
 * For every chunk it rolls the game's own ore placements (same random seeds, same placement rules, same vein shapes)
 * against the blocks your client can see, so it still finds ores when the server hides them. Purely client-side:
 * it only reads chunks you already have and sends nothing.
 */
public class OreSim extends Module {

    public enum Ore {
        DIAMOND("Diamond", 0xFF4FF0E0, true), DEBRIS("Ancient Debris", 0xFFD9825F, true), EMERALD("Emerald", 0xFF3BE07A, true),
        GOLD("Gold", 0xFFFFD84A, true), LAPIS("Lapis", 0xFF5C86FF, false), REDSTONE("Redstone", 0xFFFF4545, false),
        IRON("Iron", 0xFFE8B996, false), COPPER("Copper", 0xFFE88A5C, false), COAL("Coal", 0xFFA4AAB3, false),
        QUARTZ("Quartz", 0xFFF2ECE4, false);

        public final String label; public final int color; final boolean on;
        Ore(String label, int color, boolean on) { this.label = label; this.color = color; this.on = on; }
    }

    private static final Ore[] ORES = Ore.values();
    private final EnumMap<Ore, BooleanSetting> shown = new EnumMap<>(Ore.class);
    public final NumberSetting range;
    public final BooleanSetting hideMined, hideWrong, tracers;

    public OreSim() {
        super("OreSim", "Shows where ores generated, from the world seed. Set it with .oresim seed <seed>",
                Category.BASEFINDING);
        for (Ore o : Ore.values()) shown.put(o, add(new BooleanSetting(o.label, o.on)));
        range = add(new NumberSetting("Range", 64, 16, 128, 8));
        hideMined = add(new BooleanSetting("Hide Mined", true));
        hideWrong = add(new BooleanSetting("Hide Wrong", true));
        tracers = add(new BooleanSetting("Tracers", false));
    }

    public boolean shows(Ore o) { return shown.get(o).get(); }

    // ------------------------------------------------------------------ ore blocks

    private static final Map<Block, Ore> ORE_OF = new java.util.IdentityHashMap<>();
    static {
        put(Ore.COAL, Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE);
        put(Ore.IRON, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE);
        put(Ore.COPPER, Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE);
        put(Ore.GOLD, Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE);
        put(Ore.REDSTONE, Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE);
        put(Ore.LAPIS, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE);
        put(Ore.DIAMOND, Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE);
        put(Ore.EMERALD, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE);
        put(Ore.QUARTZ, Blocks.NETHER_QUARTZ_ORE);
        put(Ore.DEBRIS, Blocks.ANCIENT_DEBRIS);
    }
    private static void put(Ore o, Block... bs) { for (Block b : bs) ORE_OF.put(b, o); }

    public static Ore oreOf(BlockState s) { return ORE_OF.get(s.getBlock()); }

    /** The block an ore replaced: the client may be shown fake ores (or none), so every ore counts as its host stone. */
    private static BlockState host(BlockState s) {
        Block b = s.getBlock();
        if (!ORE_OF.containsKey(b)) return s;
        if (b == Blocks.ANCIENT_DEBRIS || b == Blocks.NETHER_GOLD_ORE || b == Blocks.NETHER_QUARTZ_ORE) return Blocks.NETHERRACK.getDefaultState();
        return b.getTranslationKey().contains("deepslate_") ? Blocks.DEEPSLATE.getDefaultState() : Blocks.STONE.getDefaultState();
    }

    // ------------------------------------------------------------------ the game's ore placements

    /** One ore placement from the game's feature list, with the step and index its random seed is made from. */
    private record Feat(PlacedFeature placed, OreFeatureConfig cfg, boolean scattered, int step, int index, Set<RegistryKey<Biome>> biomes) {}

    /** What one dimension needs: its ore placements in generation order and its height limits. */
    private record Dim(List<Feat> feats, HeightContext height) {}

    private static volatile Map<RegistryKey<World>, Dim> dims;
    private static volatile boolean building;
    private static volatile String buildError;

    /** Builds the vanilla worldgen registries once (about a second, off the game thread) and picks out the ore placements. */
    private static void build() {
        if (dims != null || building) return;
        building = true;
        Thread t = new Thread(() -> {
            try {
                long t0 = System.currentTimeMillis();
                RegistryWrapper.WrapperLookup lookup = BuiltinRegistries.createWrapperLookup();
                Map<RegistryKey<World>, Dim> out = new LinkedHashMap<>();
                out.put(World.OVERWORLD, dim(lookup, MultiNoiseBiomeSourceParameterLists.OVERWORLD, ChunkGeneratorSettings.OVERWORLD, DimensionTypes.OVERWORLD));
                out.put(World.NETHER, dim(lookup, MultiNoiseBiomeSourceParameterLists.NETHER, ChunkGeneratorSettings.NETHER, DimensionTypes.THE_NETHER));
                dims = out;
                XenonClient.LOGGER.info("OreSim ready in {} ms ({} overworld, {} nether ore placements)", System.currentTimeMillis() - t0,
                        out.get(World.OVERWORLD).feats().size(), out.get(World.NETHER).feats().size());
            } catch (Throwable e) {
                buildError = e.toString();
                XenonClient.LOGGER.error("OreSim could not read the world generation data", e);
            } finally { building = false; }
        }, "Love Macros OreSim setup");
        t.setDaemon(true);
        t.start();
    }

    private static Dim dim(RegistryWrapper.WrapperLookup lookup, RegistryKey<net.minecraft.world.biome.source.MultiNoiseBiomeSourceParameterList> params,
                           RegistryKey<ChunkGeneratorSettings> settings, RegistryKey<DimensionType> type) {
        MultiNoiseBiomeSource source = MultiNoiseBiomeSource.create(lookup.getOrThrow(RegistryKeys.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(params));
        NoiseChunkGenerator gen = new NoiseChunkGenerator(source, lookup.getOrThrow(RegistryKeys.CHUNK_GENERATOR_SETTINGS).getOrThrow(settings));
        DimensionType dt = lookup.getOrThrow(RegistryKeys.DIMENSION_TYPE).getOrThrow(type).value();
        int bottom = dt.minY(), h = dt.height();
        HeightContext height = new HeightContext(gen, new HeightLimitView() {
            @Override public int getHeight() { return h; }
            @Override public int getBottomY() { return bottom; }
        });
        // the same biome list, in the same order, that the server's generator indexes its features from
        List<RegistryEntry<Biome>> biomes = List.copyOf(source.getBiomes());
        List<PlacedFeatureIndexer.IndexedFeatures> steps = PlacedFeatureIndexer.collectIndexedFeatures(biomes, b -> b.value().getGenerationSettings().getFeatures(), true);
        List<Feat> feats = new ArrayList<>();
        for (int step = 0; step < steps.size(); step++) {
            PlacedFeatureIndexer.IndexedFeatures in = steps.get(step);
            for (PlacedFeature pf : in.features()) {
                ConfiguredFeature<?, ?> cf = pf.feature().value();
                if (!(cf.config() instanceof OreFeatureConfig oc) || (cf.feature() != Feature.ORE && cf.feature() != Feature.SCATTERED_ORE)) continue;
                if (oc.targets.stream().noneMatch(t -> ORE_OF.containsKey(t.state.getBlock()))) continue; // dirt, granite, tuff...
                Set<RegistryKey<Biome>> in2 = new HashSet<>();
                for (RegistryEntry<Biome> b : biomes) if (b.value().getGenerationSettings().isFeatureAllowed(pf)) b.getKey().ifPresent(in2::add);
                feats.add(new Feat(pf, oc, cf.feature() == Feature.SCATTERED_ORE, step, in.indexMapping().applyAsInt(pf), in2));
            }
        }
        feats.sort((a, b) -> a.step != b.step ? Integer.compare(a.step, b.step) : Integer.compare(a.index, b.index));
        return new Dim(List.copyOf(feats), height);
    }

    // ------------------------------------------------------------------ results

    /** The ores rolled for one chunk, plus how many of the exposed ones the client can see for itself (the seed check). */
    public record Found(long[] pos, byte[] ore, int exposed, int exposedHit, int solid, int solidHit) {}

    private final Long2ObjectOpenHashMap<Found> found = new Long2ObjectOpenHashMap<>();
    private final LongArrayList queue = new LongArrayList();
    private Object simWorld;
    private long simSeed;
    private boolean simHasSeed;
    private int lastCenter = Integer.MIN_VALUE, queueAge;
    private final Set<Feat> broken = new HashSet<>();
    private boolean toldNoSeed, toldTooClose;

    /**
     * Touching ores of one kind drawn as one shape: for each block, the faces that face out of the vein and the edges of
     * its silhouette (bit i of {@code edges} is edge i of {@link #EDGES}), so a vein reads as a solid lump, not a grid.
     */
    public record Vein(Ore ore, Vec3d center, Box bounds, long[] blocks, byte[] faces, short[] edges, double dist) {}
    private List<Vein> veins = List.of();
    private int markAge;

    public List<Vein> veins() { return veins; }
    public int simulatedChunks() { return found.size(); }

    @Override public void onEnable() {
        build();
        toldNoSeed = false;
        reset();
    }

    @Override public void onDisable() { reset(); }

    private void reset() { found.clear(); queue.clear(); veins = List.of(); lastCenter = Integer.MIN_VALUE; broken.clear(); }

    @Override public String getSuffix() {
        if (dims == null) return buildError != null ? "error" : "loading";
        Long seed = seed();
        if (seed == null) return "no seed";
        if (donutTooClose()) return "175k+ only";
        int[] c = check();
        return c[0] >= 12 ? Math.round(100f * c[1] / c[0]) + "% match" : null;
    }

    /** Exposed ores the client sees vs. how many of them were predicted: {exposed, matched, solid, solidMatched}. */
    public int[] check() {
        int[] c = new int[4];
        for (Found f : found.values()) { c[0] += f.exposed; c[1] += f.exposedHit; c[2] += f.solid; c[3] += f.solidHit; }
        return c;
    }

    @Override public void onTick() {
        ClientWorld w = mc.world;
        if (w == null || mc.player == null) return;
        Map<RegistryKey<World>, Dim> ds = dims;
        if (ds == null) { if (!building && buildError == null) build(); return; }
        Long seed = seed();
        if (seed == null) {
            if (!toldNoSeed) {
                toldNoSeed = true;
                ModuleManager.get(Notifications.class).alert(this, "Needs the world seed: type .oresim seed <seed>");
            }
            if (!found.isEmpty()) reset();
            return;
        }
        if (donutTooClose()) {
            if (!toldTooClose) {
                toldTooClose = true;
                ModuleManager.get(Notifications.class).alert(this, "On DonutSMP ores only match 175,000+ blocks out on X or Z");
            }
            if (!found.isEmpty() || !veins.isEmpty()) reset();
            return;
        }
        toldTooClose = false;
        Dim dim = ds.get(w.getRegistryKey() == World.NETHER ? World.NETHER : w.getRegistryKey() == World.END ? null : World.OVERWORLD);
        if (w != simWorld || !simHasSeed || simSeed != seed) { reset(); simWorld = w; simSeed = seed; simHasSeed = true; }
        if (dim == null) { veins = List.of(); return; }

        // which chunks still need rolling: nearest first, only once the chunk and its neighbours have arrived
        ChunkPos me = mc.player.getChunkPos();
        int view = Math.max(2, mc.options.getClampedViewDistance());
        int centre = me.x * 31 + me.z;
        if (centre != lastCenter || ++queueAge > 40) {
            lastCenter = centre; queueAge = 0;
            queue.clear();
            for (var it = found.keySet().iterator(); it.hasNext(); ) { // forget chunks far behind you
                long k = it.nextLong();
                if (Math.max(Math.abs(ChunkPos.getPackedX(k) - me.x), Math.abs(ChunkPos.getPackedZ(k) - me.z)) > view + 2) it.remove();
            }
            List<long[]> todo = new ArrayList<>();
            for (int dx = -view; dx <= view; dx++) for (int dz = -view; dz <= view; dz++) {
                long k = ChunkPos.toLong(me.x + dx, me.z + dz);
                if (!found.containsKey(k)) todo.add(new long[]{k, (long) dx * dx + (long) dz * dz});
            }
            todo.sort((a, b) -> Long.compare(a[1], b[1]));
            for (long[] t : todo) queue.add(t[0]);
        }
        long until = System.nanoTime() + 4_000_000L; // at most ~4 ms of each tick
        int i = 0;
        while (i < queue.size() && System.nanoTime() < until) {
            long k = queue.getLong(i);
            int cx = ChunkPos.getPackedX(k), cz = ChunkPos.getPackedZ(k);
            if (!loaded(w, cx, cz)) { i++; continue; }
            queue.removeLong(i);
            found.put(k, simulate(w, dim, seed, cx, cz));
        }
        if (++markAge >= 8) { markAge = 0; rebuildMarks(w); }
    }

    private static boolean loaded(ClientWorld w, int cx, int cz) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            if (w.getChunkManager().getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false) == null) return false;
        return true;
    }

    /** The 12 edges of a block: the two faces each one joins (as Direction ordinals). */
    public static final int[][] EDGES = {
            // along X: (y side, z side)
            {0, 2}, {0, 3}, {1, 2}, {1, 3},
            // along Y: (x side, z side)
            {4, 2}, {4, 3}, {5, 2}, {5, 3},
            // along Z: (x side, y side)
            {4, 0}, {4, 1}, {5, 0}, {5, 1}};
    private static final Direction[] DIRS = Direction.values();

    private void rebuildMarks(ClientWorld w) {
        double r = range.get(), r2 = r * r;
        BlockPos eye = BlockPos.ofFloored(mc.player.getEyePos());
        Long2ByteOpenHashMap keep = new Long2ByteOpenHashMap();
        keep.defaultReturnValue((byte) -1);
        for (Found f : found.values()) {
            for (int j = 0; j < f.pos.length; j++) {
                Ore o = ORES[f.ore[j]];
                if (!shows(o)) continue;
                BlockPos p = BlockPos.fromLong(f.pos[j]);
                if (p.getSquaredDistance(eye) > r2) continue;
                BlockState now = w.getBlockState(p);
                if (hideMined.get() && (now.isAir() || !now.getFluidState().isEmpty())) continue;
                // the server never hides an ore that touches air, so an exposed spot without one was a wrong guess
                if (hideWrong.get() && oreOf(now) == null && exposed(w, p)) continue;
                keep.put(f.pos[j], f.ore[j]);
            }
        }
        // touching ores of the same kind become one vein
        List<Vein> out = new ArrayList<>();
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayList stack = new LongArrayList(), members = new LongArrayList();
        for (var e : keep.long2ByteEntrySet()) {
            long start = e.getLongKey();
            if (!seen.add(start)) continue;
            byte kind = e.getByteValue();
            members.clear(); stack.clear(); stack.add(start);
            while (!stack.isEmpty()) {
                long p = stack.popLong();
                members.add(p);
                for (Direction d : DIRS) { long q = BlockPos.offset(p, d); if (keep.get(q) == kind && seen.add(q)) stack.add(q); }
            }
            int n = members.size();
            byte[] faces = new byte[n]; short[] edges = new short[n];
            double minX = Double.MAX_VALUE, minY = minX, minZ = minX, maxX = -minX, maxY = -minX, maxZ = -minX, best = Double.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                long p = members.getLong(i);
                int x = BlockPos.unpackLongX(p), y = BlockPos.unpackLongY(p), z = BlockPos.unpackLongZ(p);
                minX = Math.min(minX, x); minY = Math.min(minY, y); minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x + 1); maxY = Math.max(maxY, y + 1); maxZ = Math.max(maxZ, z + 1);
                best = Math.min(best, eye.getSquaredDistance(x, y, z));
                int has = 0;
                for (Direction d : DIRS) if (keep.get(BlockPos.offset(p, d)) == kind) has |= 1 << d.ordinal();
                faces[i] = (byte) (~has & 63);
                short em = 0;
                for (int k = 0; k < 12; k++) {
                    int a = EDGES[k][0], b = EDGES[k][1];
                    boolean ha = (has >> a & 1) != 0, hb = (has >> b & 1) != 0;
                    // outer corners, and inner corners where an L-shape folds back
                    if (!ha && !hb || ha && hb && keep.get(BlockPos.offset(BlockPos.offset(p, DIRS[a]), DIRS[b])) != kind) em |= (short) (1 << k);
                }
                edges[i] = em;
            }
            Box bounds = new Box(minX, minY, minZ, maxX, maxY, maxZ);
            out.add(new Vein(ORES[kind], bounds.getCenter(), bounds, members.toLongArray(), faces, edges, best));
        }
        out.sort((a, b) -> Double.compare(a.dist, b.dist));
        int total = 0, cut = out.size();
        for (int i = 0; i < out.size(); i++) { total += out.get(i).blocks.length; if (total > 1500) { cut = i; break; } }
        veins = cut < out.size() ? List.copyOf(out.subList(0, cut)) : out;
    }

    private static boolean exposed(ClientWorld w, BlockPos p) {
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (Direction d : Direction.values()) if (w.getBlockState(m.set(p, d)).isAir()) return true;
        return false;
    }

    // ------------------------------------------------------------------ rolling one chunk

    /** The blocks one chunk's ore placements see: the client's blocks with ores turned back into stone, plus what was placed. */
    private static final class View {
        final ClientWorld w;
        final Long2ObjectOpenHashMap<BlockState> placed = new Long2ObjectOpenHashMap<>();
        final Long2IntOpenHashMap tops = new Long2IntOpenHashMap();
        final int bottom, top;
        WorldChunk last; long lastKey = Long.MIN_VALUE;

        View(ClientWorld w) { this.w = w; bottom = w.getBottomY(); top = w.getTopYInclusive(); tops.defaultReturnValue(Integer.MIN_VALUE); }

        WorldChunk chunk(int cx, int cz) {
            long k = ChunkPos.toLong(cx, cz);
            if (k != lastKey) { last = w.getChunkManager().getChunk(cx, cz, ChunkStatus.FULL, false); lastKey = k; }
            return last;
        }

        BlockState client(BlockPos p) {
            if (p.getY() < bottom || p.getY() > top) return Blocks.AIR.getDefaultState();
            WorldChunk c = chunk(p.getX() >> 4, p.getZ() >> 4);
            return c == null ? Blocks.STONE.getDefaultState() : c.getBlockState(p);
        }

        BlockState get(BlockPos p) {
            if (p.getY() < bottom || p.getY() > top) return Blocks.AIR.getDefaultState();
            BlockState s = placed.get(p.asLong());
            return s != null ? s : host(client(p));
        }

        /** Like the generator's ocean-floor height map: the top block you can't walk through, ignoring trees grown later. */
        int topY(int x, int z) {
            long k = ChunkPos.toLong(x, z);
            int t = tops.get(k);
            if (t != Integer.MIN_VALUE) return t;
            WorldChunk c = chunk(x >> 4, z >> 4);
            if (c == null) t = top + 1;
            else {
                int y = c.sampleHeightmap(Heightmap.Type.WORLD_SURFACE, x & 15, z & 15);
                if (y < bottom) y = top;
                BlockPos.Mutable m = new BlockPos.Mutable(x, y, z);
                while (y >= bottom) {
                    BlockState s = c.getBlockState(m.setY(y));
                    if (s.blocksMovement() && !s.isIn(BlockTags.LEAVES) && !s.isIn(BlockTags.LOGS)) break;
                    y--;
                }
                t = y + 1;
            }
            tops.put(k, t);
            return t;
        }
    }

    private Found simulate(ClientWorld w, Dim dim, long seed, int cx, int cz) {
        View v = new View(w);
        LongArrayList pos = new LongArrayList();
        List<Byte> kinds = new ArrayList<>();
        ChunkRandom rnd = new ChunkRandom(new Xoroshiro128PlusPlusRandom(0L));
        BlockPos origin = new BlockPos(cx << 4, ChunkSectionPos.getBlockCoord(w.getBottomSectionCoord()), cz << 4);
        long population = rnd.setPopulationSeed(seed, origin.getX(), origin.getZ());
        for (Feat f : dim.feats()) {
            if (broken.contains(f)) continue;
            rnd.setDecoratorSeed(population, f.index(), f.step());
            try {
                Stream<BlockPos> s = Stream.of(origin);
                for (PlacementModifier mod : f.placed().placementModifiers()) {
                    if (mod instanceof BiomePlacementModifier) s = s.filter(p -> w.getBiome(p).getKey().map(f.biomes()::contains).orElse(false));
                    else if (mod instanceof HeightRangePlacementModifier hr) {
                        HeightProvider hp = ((HeightRangeAccessor) hr).xenon$height();
                        s = s.map(p -> p.withY(hp.get(rnd, dim.height())));
                    } else s = s.flatMap(p -> mod.getPositions(null, rnd, p)); // count, square and rarity rolls don't need a world
                }
                s.forEach(p -> {
                    if (f.scattered()) scattered(v, f.cfg(), rnd, p, pos, kinds);
                    else vein(v, f.cfg(), rnd, p, pos, kinds);
                });
            } catch (Throwable t) {
                broken.add(f);
                XenonClient.failed("OreSim placement " + f.index(), t);
            }
        }
        // the seed check: ores that touch air are never hidden by the server, so the client can confirm those
        int exposed = 0, exposedHit = 0, solid = 0, solidHit = 0;
        BlockPos.Mutable m = new BlockPos.Mutable();
        byte[] ore = new byte[kinds.size()];
        for (int j = 0; j < ore.length; j++) {
            ore[j] = kinds.get(j);
            m.set(pos.getLong(j));
            BlockState now = v.client(m);
            if (now.isAir() || !now.getFluidState().isEmpty()) continue;
            boolean hit = oreOf(now) != null;
            solid++; if (hit) solidHit++;
            if (exposed(w, m)) { exposed++; if (hit) exposedHit++; }
        }
        return new Found(pos.toLongArray(), ore, exposed, exposedHit, solid, solidHit);
    }

    private static void place(View v, BlockPos p, BlockState s, LongArrayList pos, List<Byte> kinds) {
        long k = p.asLong();
        v.placed.put(k, s);
        Ore o = ORE_OF.get(s.getBlock());
        if (o == null) return;
        pos.add(k);
        kinds.add((byte) o.ordinal());
    }

    /** A blob of ore along a short random line, the shape the game uses for every normal ore vein. */
    private static void vein(View v, OreFeatureConfig c, Random r, BlockPos o, LongArrayList pos, List<Byte> kinds) {
        float a = r.nextFloat() * (float) Math.PI;
        float g = (float) c.size / 8.0f;
        int i = MathHelper.ceil(((float) c.size / 16.0f * 2.0f + 1.0f) / 2.0f);
        double x1 = o.getX() + Math.sin(a) * g, x2 = o.getX() - Math.sin(a) * g;
        double z1 = o.getZ() + Math.cos(a) * g, z2 = o.getZ() - Math.cos(a) * g;
        double y1 = o.getY() + r.nextInt(3) - 2, y2 = o.getY() + r.nextInt(3) - 2;
        int x0 = o.getX() - MathHelper.ceil(g) - i, y0 = o.getY() - 2 - i, z0 = o.getZ() - MathHelper.ceil(g) - i;
        int hs = 2 * (MathHelper.ceil(g) + i), vs = 2 * (2 + i);
        for (int x = x0; x <= x0 + hs; x++) for (int z = z0; z <= z0 + hs; z++) {
            if (y0 > v.topY(x, z)) continue;
            veinPart(v, r, c, x1, x2, z1, z2, y1, y2, x0, y0, z0, hs, vs, pos, kinds);
            return;
        }
    }

    private static void veinPart(View v, Random r, OreFeatureConfig c, double x1, double x2, double z1, double z2, double y1, double y2,
                                 int x0, int y0, int z0, int hs, int vs, LongArrayList pos, List<Byte> kinds) {
        BitSet done = new BitSet(hs * vs * hs);
        BlockPos.Mutable m = new BlockPos.Mutable();
        int n = c.size;
        double[] ds = new double[n * 4];
        for (int k = 0; k < n; k++) {
            float f = (float) k / (float) n;
            double d = MathHelper.lerp(f, x1, x2), e = MathHelper.lerp(f, y1, y2), g = MathHelper.lerp(f, z1, z2);
            double h = r.nextDouble() * (double) n / 16.0;
            double l = ((double) (MathHelper.sin((float) Math.PI * f) + 1.0f) * h + 1.0) / 2.0;
            ds[k * 4] = d; ds[k * 4 + 1] = e; ds[k * 4 + 2] = g; ds[k * 4 + 3] = l;
        }
        // spheres swallowed by a bigger neighbour are dropped
        for (int k = 0; k < n - 1; k++) {
            if (ds[k * 4 + 3] <= 0.0) continue;
            for (int q = k + 1; q < n; q++) {
                if (ds[q * 4 + 3] <= 0.0) continue;
                double dx = ds[k * 4] - ds[q * 4], dy = ds[k * 4 + 1] - ds[q * 4 + 1], dz = ds[k * 4 + 2] - ds[q * 4 + 2], dr = ds[k * 4 + 3] - ds[q * 4 + 3];
                if (dr * dr > dx * dx + dy * dy + dz * dz) {
                    if (dr > 0.0) ds[q * 4 + 3] = -1.0; else ds[k * 4 + 3] = -1.0;
                }
            }
        }
        for (int k = 0; k < n; k++) {
            double rad = ds[k * 4 + 3];
            if (rad < 0.0) continue;
            double cx = ds[k * 4], cy = ds[k * 4 + 1], cz = ds[k * 4 + 2];
            int minX = Math.max(MathHelper.floor(cx - rad), x0), minY = Math.max(MathHelper.floor(cy - rad), y0), minZ = Math.max(MathHelper.floor(cz - rad), z0);
            int maxX = Math.max(MathHelper.floor(cx + rad), minX), maxY = Math.max(MathHelper.floor(cy + rad), minY), maxZ = Math.max(MathHelper.floor(cz + rad), minZ);
            for (int x = minX; x <= maxX; x++) {
                double px = ((double) x + 0.5 - cx) / rad;
                if (px * px >= 1.0) continue;
                for (int y = minY; y <= maxY; y++) {
                    double py = ((double) y + 0.5 - cy) / rad;
                    if (px * px + py * py >= 1.0) continue;
                    for (int z = minZ; z <= maxZ; z++) {
                        double pz = ((double) z + 0.5 - cz) / rad;
                        if (px * px + py * py + pz * pz >= 1.0) continue;
                        if (y < v.bottom || y > v.top) continue;
                        int bit = x - x0 + (y - y0) * hs + (z - z0) * hs * vs;
                        if (done.get(bit)) continue;
                        done.set(bit);
                        m.set(x, y, z);
                        BlockState here = v.get(m);
                        for (OreFeatureConfig.Target t : c.targets) {
                            if (!OreFeature.shouldPlace(here, v::get, r, c, t, m)) continue;
                            place(v, m, t.state, pos, kinds);
                            break;
                        }
                    }
                }
            }
        }
    }

    /** Single ores sprinkled around a point (ancient debris's small placement). */
    private static void scattered(View v, OreFeatureConfig c, Random r, BlockPos o, LongArrayList pos, List<Byte> kinds) {
        int count = r.nextInt(c.size + 1);
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int j = 0; j < count; j++) {
            int s = Math.min(j, 7);
            int dx = spread(r, s), dy = spread(r, s), dz = spread(r, s);
            m.set(o, dx, dy, dz);
            BlockState here = v.get(m);
            for (OreFeatureConfig.Target t : c.targets) {
                if (!OreFeature.shouldPlace(here, v::get, r, c, t, m)) continue;
                place(v, m, t.state, pos, kinds);
                break;
            }
        }
    }

    private static int spread(Random r, int s) { return Math.round((r.nextFloat() - r.nextFloat()) * (float) s); }

    // ------------------------------------------------------------------ seeds

    private static final Path SEEDS = dev.xenon.reborn.config.Config.dataFile("love-macros-oresim-seeds.txt", "4e-oresim-seeds.txt");
    private static Map<String, Long> seeds;

    /** DonutSMP's world seed, as the Petey+ OreSim Miner shipped it. Only right 175,000+ blocks out on X or Z. */
    static final long DONUT_SEED = 6608149111735331168L;
    static final int DONUT_EDGE = 175_000;

    /** The seed for where you are: the real one in singleplayer, otherwise the one you saved for this server (DonutSMP's by default there). */
    public Long seed() {
        if (mc.getServer() != null && mc.getServer().getOverworld() != null) return mc.getServer().getOverworld().getSeed();
        String key = serverKey();
        if (key == null) return null;
        Long s = seeds().get(key);
        return s != null ? s : onDonut() ? DONUT_SEED : null;
    }

    static boolean onDonut() {
        String key = serverKey();
        return key != null && key.contains("donutsmp");
    }

    /** On DonutSMP the land near spawn was made differently, so OreSim only works 175,000+ blocks out. */
    boolean donutTooClose() {
        return onDonut() && mc.player != null && Math.abs(mc.player.getX()) < DONUT_EDGE && Math.abs(mc.player.getZ()) < DONUT_EDGE;
    }

    private static String serverKey() {
        ServerInfo si = mc.getCurrentServerEntry();
        return si == null || si.address == null ? null : si.address.trim().toLowerCase(Locale.ROOT);
    }

    private static Map<String, Long> seeds() {
        if (seeds != null) return seeds;
        seeds = new LinkedHashMap<>();
        try {
            if (Files.exists(SEEDS)) for (String line : Files.readAllLines(SEEDS)) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int sp = line.lastIndexOf(' ');
                if (sp <= 0) continue;
                try { seeds.put(line.substring(0, sp).trim().toLowerCase(Locale.ROOT), Long.parseLong(line.substring(sp + 1).trim())); }
                catch (NumberFormatException ignored) {}
            }
        } catch (Exception e) { XenonClient.LOGGER.warn("Could not read {}", SEEDS, e); }
        return seeds;
    }

    private static void saveSeeds() {
        StringBuilder sb = new StringBuilder("# Love Macros OreSim: one server per line, \"address seed\".\n# Set with .oresim seed <seed> while on the server.\n");
        seeds().forEach((k, v) -> sb.append(k).append(' ').append(v).append('\n'));
        try { Files.createDirectories(SEEDS.getParent()); Files.writeString(SEEDS, sb.toString()); }
        catch (Exception e) { XenonClient.LOGGER.warn("Could not save {}", SEEDS, e); }
    }

    /** Text seeds work the way the game reads them: a number as is, anything else through its hash. */
    static long parseSeed(String s) {
        try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return s.trim().hashCode(); }
    }

    /** Handles ".oresim ..." typed in chat. Returns true if it was ours (so it is not sent to the server). */
    public static boolean command(String msg) {
        String m = msg.trim();
        String low = m.toLowerCase(Locale.ROOT);
        if (!(low.equals(".oresim") || low.startsWith(".oresim "))) return false;
        OreSim os = ModuleManager.get(OreSim.class);
        String[] a = m.split("\\s+", 3);
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "seed" -> {
                String key = serverKey();
                if (a.length < 3) { say(".oresim seed <seed>  (the number from /seed or the server's seed text)"); return true; }
                if (key == null) { say(mc.getServer() != null ? "Singleplayer uses the world's own seed, nothing to set." : "Join a server first."); return true; }
                long s = parseSeed(a[2]);
                seeds().put(key, s);
                saveSeeds();
                os.reset();
                os.toldNoSeed = false;
                say("Seed for " + key + " set to " + s + (os.isEnabled() ? "." : ". Turn on OreSim to see ores."));
            }
            case "clear" -> {
                String key = serverKey();
                if (key != null && seeds().remove(key) != null) { saveSeeds(); os.reset(); say("Seed for " + key + " removed."); }
                else say("No seed saved for this server.");
            }
            default -> {
                Long s = os.seed();
                if (dims == null) { say(buildError != null ? "OreSim couldn't load world generation data: " + buildError : "OreSim is loading, try again in a second."); return true; }
                if (s == null) { say("No seed for this server yet. Type .oresim seed <seed>"); return true; }
                if (os.donutTooClose()) { say("Using DonutSMP's seed. Ores only match 175,000+ blocks out on X or Z, so go out there first."); return true; }
                int[] c = os.check();
                String exp = c[0] == 0 ? "no ores touching air seen yet" : Math.round(100f * c[1] / c[0]) + "% of " + c[0] + " ores touching air are really there";
                String all = mc.getServer() != null && c[2] > 0 ? ", " + Math.round(100f * c[3] / c[2]) + "% of all " + c[2] : "";
                boolean donut = onDonut() && serverKey() != null && !seeds().containsKey(serverKey());
                say((donut ? "DonutSMP seed " : "Seed ") + s + ": " + os.found.size() + " chunks worked out, " + exp + all
                        + (c[0] >= 12 && c[1] * 2 < c[0] ? ". That's low: the seed is probably wrong, or the server changes ore generation." : "."));
            }
        }
        return true;
    }

    private static void say(String s) {
        if (mc.inGameHud == null) return;
        mc.inGameHud.getChatHud().addMessage(dev.xenon.reborn.XenonClient.prefix().append(Text.literal(s).formatted(Formatting.WHITE)));
    }
}
