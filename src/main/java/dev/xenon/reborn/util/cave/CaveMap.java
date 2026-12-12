package dev.xenon.reborn.util.cave;

import net.minecraft.block.BlockState;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * The maths behind Cave Analyzer.
 * <p>
 * On the game thread each loaded chunk is turned into a {@link Snapshot}: one bit per block telling whether it is open
 * space under the surface. Everything else ({@link #analyze}) only reads those snapshots, so it runs on a background
 * thread: it stitches the chunks around you into one grid, builds the cave wall mesh, measures the open caverns and
 * looks for straight 1x2, 2x2 and 3x3 tunnels.
 */
public final class CaveMap {
    private CaveMap() {}

    /** Open: air, or something you can walk through that is not a fluid (torches, rails, grass, lichen...). */
    @SuppressWarnings("deprecation") // blocksMovement is the cheap, cached check vanilla's own fluids use
    public static boolean open(BlockState s) {
        return s.isAir() || (!s.blocksMovement() && s.getFluidState().isEmpty());
    }

    // ------------------------------------------------------------------ chunk snapshots

    /** One chunk's open blocks under the surface between {@code bottomY} (inclusive) and {@code topY} (exclusive). */
    public static final class Snapshot {
        public final int cx, cz, bottomY, topY;
        final long[] bits; // index (y - bottomY) * 256 + z * 16 + x
        final int[] marks; // same indexes: blocks that only generated structures use (mineshaft fences, cobwebs...)

        Snapshot(int cx, int cz, int bottomY, int topY, long[] bits, int[] marks) {
            this.cx = cx; this.cz = cz; this.bottomY = bottomY; this.topY = topY; this.bits = bits; this.marks = marks;
        }

        public boolean sameAs(Snapshot o) {
            return o != null && o.bottomY == bottomY && o.topY == topY && Arrays.equals(bits, o.bits) && Arrays.equals(marks, o.marks);
        }
    }

    /**
     * Blocks that give away a generated structure rather than a player's tunnel: mineshaft supports and cobwebs,
     * stronghold mossy/cracked/infested bricks and trial chamber tuff.
     */
    public static boolean structure(BlockState s) {
        if (s.isAir()) return false;
        net.minecraft.block.Block b = s.getBlock();
        return s.isIn(net.minecraft.registry.tag.BlockTags.WOODEN_FENCES) || b == net.minecraft.block.Blocks.COBWEB
                || b == net.minecraft.block.Blocks.MOSSY_STONE_BRICKS || b == net.minecraft.block.Blocks.CRACKED_STONE_BRICKS
                || b instanceof net.minecraft.block.InfestedBlock
                || b == net.minecraft.block.Blocks.TUFF_BRICKS || b == net.minecraft.block.Blocks.POLISHED_TUFF
                || b == net.minecraft.block.Blocks.CHISELED_TUFF || b == net.minecraft.block.Blocks.CHISELED_TUFF_BRICKS;
    }

    public static Snapshot capture(WorldChunk chunk, int bottomY, int topY) {
        int h = topY - bottomY;
        long[] bits = new long[(h * 256 + 63) >> 6];
        int[] surface = new int[256];
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++)
            surface[z * 16 + x] = chunk.sampleHeightmap(Heightmap.Type.WORLD_SURFACE, x, z);
        ChunkSection[] sections = chunk.getSectionArray();
        IntList marks = new IntList();
        for (int i = 0; i < sections.length; i++) {
            ChunkSection sec = sections[i];
            int secY = chunk.sectionIndexToCoord(i) << 4;
            if (sec == null || secY + 16 <= bottomY || secY >= topY) continue;
            boolean allAir = sec.isEmpty();
            if (!allAir && sec.hasAny(CaveMap::structure)) {
                for (int y = 0; y < 16; y++) {
                    int wy = secY + y;
                    if (wy < bottomY || wy >= topY) continue;
                    for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++)
                        if (structure(sec.getBlockState(x, y, z))) marks.add(((wy - bottomY) << 8) | (z << 4) | x);
                }
            }
            if (!allAir && !sec.hasAny(CaveMap::open)) continue; // solid all the way through
            for (int y = 0; y < 16; y++) {
                int wy = secY + y;
                if (wy < bottomY || wy >= topY) continue;
                int row = (wy - bottomY) << 8;
                for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    if (wy >= surface[z * 16 + x]) continue; // open sky above: not a cave
                    if (allAir || open(sec.getBlockState(x, y, z))) {
                        int idx = row | (z << 4) | x;
                        bits[idx >> 6] |= 1L << (idx & 63);
                    }
                }
            }
        }
        return new Snapshot(chunk.getPos().x, chunk.getPos().z, bottomY, topY, bits, marks.toArray());
    }

    // ------------------------------------------------------------------ results

    /** A big open cavern. Positions are block coordinates. */
    public record Cave(double x, double y, double z, int floorY, int width, int depth, int height, int volume, int rating, boolean cut) {}

    public enum End { DEAD, OPEN, EDGE }

    /**
     * A straight tunnel, {@code width} wide and {@code height} tall. (x0, z0) to (x1, z1) runs along the middle of its
     * floor; a and b are its two ends.
     */
    public record Tunnel(boolean alongX, double x0, double z0, double x1, double z1, int floorY, int length, End a, End b,
                         int width, int height) {
        public String size() { return width + "x" + height; }
        public String direction() { return alongX ? "east-west" : "north-south"; }
        /** Runs on past the chunks we can see, so it may be longer. */
        public boolean edge() { return a == End.EDGE || b == End.EDGE; }
        public String ends() {
            int open = (a == End.OPEN ? 1 : 0) + (b == End.OPEN ? 1 : 0);
            if (edge()) return open > 0 ? "opens into a cave" : "goes on out of range";
            return open == 2 ? "open at both ends" : open == 1 ? "dead end on one side" : "dead ends";
        }
        public double cx() { return (x0 + x1) / 2; }
        public double cz() { return (z0 + z1) / 2; }
        /** The line the tunnel runs along: axis, floor height and its fixed coordinate. */
        public String line() { return size() + (alongX ? "x" : "z") + floorY + ":" + (alongX ? (int) Math.floor(z0) : (int) Math.floor(x0)); }
        public double lo() { return alongX ? x0 : z0; }
        public double hi() { return alongX ? x1 : z1; }
        /** Same tunnel (seen again, maybe longer now that more chunks are loaded)? */
        public boolean sameAs(Tunnel o) { return line().equals(o.line()) && lo() <= o.hi() + 2 && o.lo() <= hi() + 2; }
    }

    /** Wall quads in block coordinates relative to (originX, originY, originZ). */
    public static final class Walls {
        public final float[] pos;   // 12 floats per quad
        public final byte[] level;  // 0..31, height in the scanned range (0 = bottom)
        public final byte[] face;   // 0 down, 1 up, 2 north, 3 south, 4 west, 5 east
        public final int count;

        Walls(float[] pos, byte[] level, byte[] face, int count) { this.pos = pos; this.level = level; this.face = face; this.count = count; }

        static final Walls EMPTY = new Walls(new float[0], new byte[0], new byte[0], 0);
    }

    public record Result(int originX, int originY, int originZ, Walls walls, List<Cave> caves, List<Tunnel> tunnels, long nanos) {}

    /** What to work out. */
    public record Request(Map<Long, Snapshot> snapshots, int centerCx, int centerCz, int radius, int bottomY, int topY,
                          boolean walls, int cellSize, int maxQuads, double playerX, double playerY, double playerZ,
                          boolean tunnels, int minTunnel, int sizes) {}

    /** Tunnel sizes to look for, as bits of {@link Request#sizes()}. */
    public static final int T_1X2 = 1, T_2X2 = 2, T_3X3 = 4;

    // ------------------------------------------------------------------ analysis

    public static Result analyze(Request r) {
        long start = System.nanoTime();
        Grid g = new Grid(r);
        Walls walls = r.walls() ? walls(g, r) : Walls.EMPTY;
        List<Cave> caves = caves(g);
        List<Tunnel> tunnels = r.tunnels() ? tunnels(g, r.minTunnel(), r.sizes()) : List.of();
        return new Result(g.ox, g.oy, g.oz, walls, caves, tunnels, System.nanoTime() - start);
    }

    /** All the snapshots around you stitched into one bit grid. */
    static final class Grid {
        final int ox, oy, oz, w, d, h, chunks;
        final long[] bits;
        final boolean[] known; // per chunk
        final java.util.Set<Long> marks = new java.util.HashSet<>(); // structure blocks, as grid indexes

        Grid(Request r) {
            chunks = r.radius() * 2 + 1;
            w = d = chunks * 16;
            h = r.topY() - r.bottomY();
            ox = (r.centerCx() - r.radius()) * 16;
            oz = (r.centerCz() - r.radius()) * 16;
            oy = r.bottomY();
            bits = new long[(int) (((long) w * d * h + 63) >> 6)];
            known = new boolean[chunks * chunks];
            for (int i = 0; i < chunks; i++) for (int k = 0; k < chunks; k++) {
                int cx = r.centerCx() - r.radius() + i, cz = r.centerCz() - r.radius() + k;
                Snapshot s = r.snapshots().get(net.minecraft.util.math.ChunkPos.toLong(cx, cz));
                if (s == null || s.bottomY != r.bottomY() || s.topY != r.topY()) continue;
                known[k * chunks + i] = true;
                for (int m : s.marks) {
                    int my = m >> 8, mz = (m >> 4) & 15, mx = m & 15;
                    marks.add(((long) my * d + (k * 16 + mz)) * w + i * 16 + mx);
                }
                // 16 bits of a chunk row map onto 16 aligned bits of a grid row
                for (int y = 0; y < h; y++) for (int z = 0; z < 16; z++) {
                    int si = (y << 8) | (z << 4);
                    long row = (s.bits[si >> 6] >>> (si & 63)) & 0xFFFFL;
                    if (row == 0) continue;
                    long gi = ((long) y * d + (k * 16 + z)) * w + i * 16;
                    bits[(int) (gi >> 6)] |= row << (gi & 63);
                }
            }
        }

        boolean open(int x, int y, int z) {
            if (x < 0 || z < 0 || y < 0 || x >= w || z >= d || y >= h) return false;
            long i = ((long) y * d + z) * w + x;
            return (bits[(int) (i >> 6)] & (1L << (i & 63))) != 0;
        }

        boolean mark(int x, int y, int z) {
            if (x < 0 || z < 0 || y < 0 || x >= w || z >= d || y >= h) return false;
            return marks.contains(((long) y * d + z) * w + x);
        }

        /** Is this block inside a chunk we have data for? */
        boolean known(int x, int z) {
            if (x < 0 || z < 0 || x >= w || z >= d) return false;
            return known[(z >> 4) * chunks + (x >> 4)];
        }

        /** Open blocks per cell of size c (c divides 16). */
        short[] cellCounts(int c) {
            int gw = w / c, gd = d / c, gh = (h + c - 1) / c;
            short[] counts = new short[gw * gd * gh];
            long plane = (long) w * d;
            for (int li = 0; li < bits.length; li++) {
                long word = bits[li];
                while (word != 0) {
                    int b = Long.numberOfTrailingZeros(word);
                    word &= word - 1;
                    long i = ((long) li << 6) + b;
                    int y = (int) (i / plane);
                    int rem = (int) (i - y * plane);
                    int z = rem / w, x = rem - z * w;
                    counts[((y / c) * gd + z / c) * gw + x / c]++;
                }
            }
            return counts;
        }
    }

    // ---- walls

    private static final int[][] DIRS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    private static Walls walls(Grid g, Request r) {
        int c = r.cellSize();
        int gw = g.w / c, gd = g.d / c, gh = (g.h + c - 1) / c;
        short[] counts = g.cellCounts(c);
        int threshold = c == 2 ? 3 : 8; // a narrow 1x2 passage still counts, a stray air pocket does not
        boolean[] cave = new boolean[counts.length];
        for (int i = 0; i < counts.length; i++) cave[i] = counts[i] >= threshold;

        FloatList pos = new FloatList();
        ByteList level = new ByteList(), face = new ByteList();
        for (int f = 0; f < 6; f++) {
            int[] dv = DIRS[f];
            boolean alongZ = f >= 4; // faces looking east/west merge along z, everything else along x
            int outer1 = gh, outer2 = alongZ ? gw : gd, inner = alongZ ? gd : gw;
            for (int cy = 0; cy < outer1; cy++) for (int o = 0; o < outer2; o++) {
                int runStart = -1;
                for (int in = 0; in <= inner; in++) {
                    boolean has = false;
                    if (in < inner) {
                        int cx = alongZ ? o : in, cz = alongZ ? in : o;
                        has = cave[(cy * gd + cz) * gw + cx] && faceNeeded(g, cave, c, gw, gd, gh, cx, cy, cz, dv);
                    }
                    if (has && runStart < 0) runStart = in;
                    else if (!has && runStart >= 0) {
                        emit(pos, level, face, g, c, f, cy, o, runStart, in, alongZ);
                        runStart = -1;
                    }
                }
            }
        }
        int n = face.size;
        float[] p = pos.data;
        byte[] lv = level.data, fc = face.data;
        if (n > r.maxQuads()) { // keep the nearest ones
            double px = r.playerX() - g.ox, py = r.playerY() - g.oy, pz = r.playerZ() - g.oz;
            long[] order = new long[n];
            for (int q = 0; q < n; q++) {
                int o = q * 12;
                double mx = (p[o] + p[o + 6]) / 2 - px, my = (p[o + 1] + p[o + 7]) / 2 - py, mz = (p[o + 2] + p[o + 8]) / 2 - pz;
                long dist = (long) Math.min(Integer.MAX_VALUE, mx * mx + my * my + mz * mz);
                order[q] = (dist << 32) | q;
            }
            Arrays.sort(order);
            float[] p2 = new float[r.maxQuads() * 12];
            byte[] lv2 = new byte[r.maxQuads()], fc2 = new byte[r.maxQuads()];
            for (int k = 0; k < r.maxQuads(); k++) {
                int q = (int) order[k];
                System.arraycopy(p, q * 12, p2, k * 12, 12);
                lv2[k] = lv[q];
                fc2[k] = fc[q];
            }
            return new Walls(p2, lv2, fc2, r.maxQuads());
        }
        return new Walls(Arrays.copyOf(p, n * 12), Arrays.copyOf(lv, n), Arrays.copyOf(fc, n), n);
    }

    /** A wall goes between a cave cell and a known solid one; never towards chunks we know nothing about. */
    private static boolean faceNeeded(Grid g, boolean[] cave, int c, int gw, int gd, int gh, int cx, int cy, int cz, int[] dv) {
        int nx = cx + dv[0], ny = cy + dv[1], nz = cz + dv[2];
        if (ny < 0) return true;          // the bottom of the world
        if (ny >= gh) return false;       // above the scanned height
        if (nx < 0 || nz < 0 || nx >= gw || nz >= gd) return false;
        if (!g.known(nx * c, nz * c)) return false;
        return !cave[(ny * gd + nz) * gw + nx];
    }

    private static void emit(FloatList pos, ByteList level, ByteList face, Grid g, int c, int f, int cy, int o, int a, int b, boolean alongZ) {
        float y0 = cy * c, y1 = Math.min(g.h, (cy + 1) * c);
        float lo = a * c, hi = b * c; // along the merge axis
        float fixed0 = o * c, fixed1 = (o + 1) * c;
        switch (f) {
            case 0 -> pos.quad(lo, y0, fixed0, hi, y0, fixed0, hi, y0, fixed1, lo, y0, fixed1);
            case 1 -> pos.quad(lo, y1, fixed0, lo, y1, fixed1, hi, y1, fixed1, hi, y1, fixed0);
            case 2 -> pos.quad(lo, y0, fixed0, lo, y1, fixed0, hi, y1, fixed0, hi, y0, fixed0);
            case 3 -> pos.quad(lo, y0, fixed1, hi, y0, fixed1, hi, y1, fixed1, lo, y1, fixed1);
            case 4 -> pos.quad(fixed0, y0, lo, fixed0, y0, hi, fixed0, y1, hi, fixed0, y1, lo);
            default -> pos.quad(fixed1, y0, lo, fixed1, y1, lo, fixed1, y1, hi, fixed1, y0, hi);
        }
        float mid = (f == 1 ? y1 : f == 0 ? y0 : (y0 + y1) / 2) / Math.max(1, g.h);
        level.add((byte) Math.max(0, Math.min(31, Math.round(mid * 31))));
        face.add((byte) f);
    }

    // ---- caverns

    /** Hollow 4x4x4 cells needed for each rating: 1 = a small room, 7 = a huge cavern. */
    private static final int[] RATING = {2, 6, 15, 35, 80, 180, 400};

    private static List<Cave> caves(Grid g) {
        int c = 4, gw = g.w / c, gd = g.d / c, gh = (g.h + c - 1) / c;
        short[] counts = g.cellCounts(c);
        boolean[] hollow = new boolean[counts.length];
        for (int i = 0; i < counts.length; i++) {
            int x = i % gw, z = (i / gw) % gd;
            hollow[i] = counts[i] >= 40 && g.known(x * c, z * c); // mostly empty: part of a room, not a passage
        }
        boolean[] seen = new boolean[counts.length];
        List<Cave> out = new ArrayList<>();
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int s = 0; s < hollow.length; s++) {
            if (!hollow[s] || seen[s]) continue;
            seen[s] = true;
            queue.add(s);
            int cells = 0, volume = 0, minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = -1, maxY = -1, maxZ = -1;
            double sx = 0, sy = 0, sz = 0;
            boolean cut = false;
            while (!queue.isEmpty()) {
                int i = queue.poll();
                int x = i % gw, z = (i / gw) % gd, y = i / (gw * gd);
                cells++;
                volume += counts[i];
                sx += (x + 0.5) * counts[i]; sy += (y + 0.5) * counts[i]; sz += (z + 0.5) * counts[i];
                minX = Math.min(minX, x); minY = Math.min(minY, y); minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); maxZ = Math.max(maxZ, z);
                for (int[] dv : DIRS) {
                    int nx = x + dv[0], ny = y + dv[1], nz = z + dv[2];
                    if (ny < 0 || ny >= gh) continue;
                    if (nx < 0 || nz < 0 || nx >= gw || nz >= gd || !g.known(nx * c, nz * c)) { cut = true; continue; }
                    int ni = (ny * gd + nz) * gw + nx;
                    if (hollow[ni] && !seen[ni]) { seen[ni] = true; queue.add(ni); }
                }
            }
            int rating = 0;
            while (rating < RATING.length && cells >= RATING[rating]) rating++;
            if (rating == 0) continue;
            // the floor: the lowest open block under the middle of the cavern
            double cxB = sx / volume * c, czB = sz / volume * c;
            int floor = minY * c;
            for (int y = maxY * c + c - 1; y >= minY * c; y--) {
                if (g.open((int) cxB, y, (int) czB) && !g.open((int) cxB, y - 1, (int) czB)) { floor = y; break; }
            }
            out.add(new Cave(g.ox + cxB, g.oy + sy / volume * c, g.oz + czB, g.oy + floor,
                    (maxX - minX + 1) * c, (maxZ - minZ + 1) * c, (maxY - minY + 1) * c, volume, rating, cut));
        }
        return out;
    }

    // ---- tunnels

    /**
     * One tunnel size. A slice counts when its w x h opening is clear and the ring of blocks round it is rock, apart
     * from at most {@code ringHoles} (a torch spot, an ore mined out of the wall). Thin tunnels must run further
     * before they count, as narrow natural passages are far more common than wide ones.
     */
    private record Profile(int w, int h, int ringHoles, int extraLength, int bit) {}

    private static final Profile[] PROFILES = {
            new Profile(3, 3, 2, 0, T_3X3),
            new Profile(2, 2, 1, 2, T_2X2),
            new Profile(1, 2, 1, 6, T_1X2),
    };

    private static List<Tunnel> tunnels(Grid g, int minLength, int sizes) {
        List<Tunnel> out = new ArrayList<>();
        for (Profile p : PROFILES) {
            if ((sizes & p.bit) == 0) continue;
            scanTunnels(g, p, true, minLength + p.extraLength, out);
            scanTunnels(g, p, false, minLength + p.extraLength, out);
        }
        return dedupe(out);
    }

    /** 0 blocked, 1 a clean slice of tunnel, 2 clear but with open sides (a crossing, a side cave). */
    private static int slice(Grid g, Profile p, boolean alongX, int s, int y, int u) {
        for (int dy = 0; dy < p.h; dy++) for (int du = 0; du < p.w; du++) if (!at(g, alongX, s, y + dy, u + du)) return 0;
        int openRing = 0;
        for (int du = 0; du < p.w; du++) {
            if (at(g, alongX, s, y - 1, u + du)) openRing++;
            if (at(g, alongX, s, y + p.h, u + du)) openRing++;
        }
        for (int dy = 0; dy < p.h; dy++) {
            if (at(g, alongX, s, y + dy, u - 1)) openRing++;
            if (at(g, alongX, s, y + dy, u + p.w)) openRing++;
        }
        return openRing <= p.ringHoles ? 1 : 2;
    }

    private static boolean at(Grid g, boolean alongX, int s, int y, int u) {
        return alongX ? g.open(s, y, u) : g.open(u, y, s);
    }

    private static void scanTunnels(Grid g, Profile p, boolean alongX, int minLength, List<Tunnel> out) {
        int span = alongX ? g.w : g.d, across = alongX ? g.d : g.w;
        for (int y = 1; y + p.h < g.h; y++) for (int u = 1; u + p.w < across; u++) {
            int start = -1, last = -1, gap = 0, blocked = 0, clean = 0;
            for (int s = 0; s <= span; s++) {
                int k = s < span ? slice(g, p, alongX, s, y, u) : -1;
                if (k == 1) {
                    if (start < 0) start = s;
                    last = s;
                    gap = 0;
                    blocked = 0;
                    clean++;
                    continue;
                }
                if (start < 0) continue;
                // The same tunnel carries on past a side cave or a crossing (open sides), and past a short
                // obstruction such as fallen gravel, a placed block or an amethyst bud (blocked for up to 3).
                if (k >= 0 && ++gap <= 12) {
                    blocked = k == 0 ? blocked + 1 : 0;
                    if (blocked <= 3) continue;
                }
                int len = last - start + 1;
                // most of it has to be clean tunnel: two stubs either side of a cave are not one tunnel
                if (len >= minLength && clean >= len * 0.7) {
                    Tunnel t = make(g, p, alongX, start, last, y, u, span);
                    if (!structure(g, p, alongX, start, last, y, u)) out.add(t);
                }
                start = -1;
                gap = 0;
                blocked = 0;
                clean = 0;
            }
        }
    }

    /** Fences, cobwebs or stronghold bricks in or around it: a mineshaft or other generated corridor, not a player. */
    private static boolean structure(Grid g, Profile p, boolean alongX, int start, int last, int y, int u) {
        if (g.marks.isEmpty()) return false;
        int found = 0;
        for (int s = start; s <= last; s++)
            for (int dy = -1; dy <= p.h; dy++) for (int du = -1; du <= p.w; du++)
                if ((alongX ? g.mark(s, y + dy, u + du) : g.mark(u + du, y + dy, s)) && ++found >= 2) return true;
        return false;
    }

    private static Tunnel make(Grid g, Profile p, boolean alongX, int start, int last, int y, int u, int span) {
        End a = end(g, p, alongX, start - 1, y, u, span), b = end(g, p, alongX, last + 1, y, u, span);
        double mid = u + p.w / 2.0, s0 = start, s1 = last + 1;
        double x0 = alongX ? g.ox + s0 : g.ox + mid, x1 = alongX ? g.ox + s1 : g.ox + mid;
        double z0 = alongX ? g.oz + mid : g.oz + s0, z1 = alongX ? g.oz + mid : g.oz + s1;
        return new Tunnel(alongX, x0, z0, x1, z1, g.oy + y, last - start + 1, a, b, p.w, p.h);
    }

    /** What is just past one end of a tunnel: more chunks we cannot see, open space, or rock. */
    private static End end(Grid g, Profile p, boolean alongX, int s, int y, int u, int span) {
        int cu = u + p.w / 2;
        if (s < 0 || s >= span || !knownAt(g, alongX, s, cu)) return End.EDGE;
        return at(g, alongX, s, y + (p.h > 2 ? 1 : 0), cu) ? End.OPEN : End.DEAD;
    }

    private static boolean knownAt(Grid g, boolean alongX, int s, int u) {
        return alongX ? g.known(s, u) : g.known(u, s);
    }

    /**
     * One tunnel can match twice (a 1x3 passage is a 1x2 at two heights). Where two found tunnels share space,
     * keep the bigger opening, then the longer one.
     */
    private static List<Tunnel> dedupe(List<Tunnel> in) {
        List<Tunnel> sorted = new ArrayList<>(in);
        sorted.sort((p, q) -> p.width() * p.height() != q.width() * q.height()
                ? q.width() * q.height() - p.width() * p.height() : q.length() - p.length());
        List<Tunnel> out = new ArrayList<>();
        for (Tunnel t : sorted) {
            boolean dup = false;
            for (Tunnel o : out) if (overlaps(t, o)) { dup = true; break; }
            if (!dup) out.add(t);
        }
        return out;
    }

    private static boolean overlaps(Tunnel a, Tunnel b) {
        if (a.alongX() != b.alongX()) return false;
        if (a.lo() > b.hi() || b.lo() > a.hi()) return false;
        double ca = a.alongX() ? a.z0() : a.x0(), cb = b.alongX() ? b.z0() : b.x0();
        if (Math.abs(ca - cb) > (a.width() + b.width()) / 2.0) return false;
        return a.floorY() < b.floorY() + b.height() + 1 && b.floorY() < a.floorY() + a.height() + 1;
    }

    // ------------------------------------------------------------------ small growable arrays

    static final class FloatList {
        float[] data = new float[12 * 1024];
        int size;

        void quad(float... v) {
            if (size + 12 > data.length) data = Arrays.copyOf(data, data.length * 2);
            System.arraycopy(v, 0, data, size, 12);
            size += 12;
        }
    }

    static final class IntList {
        int[] data = new int[16];
        int size;

        void add(int v) {
            if (size == data.length) data = Arrays.copyOf(data, size * 2);
            data[size++] = v;
        }

        int[] toArray() { return Arrays.copyOf(data, size); }
    }

    static final class ByteList {
        byte[] data = new byte[1024];
        int size;

        void add(byte b) {
            if (size == data.length) data = Arrays.copyOf(data, size * 2);
            data[size++] = b;
        }
    }
}
