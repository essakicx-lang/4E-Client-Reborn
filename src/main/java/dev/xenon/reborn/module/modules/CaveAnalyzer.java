package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.XenonClient;
import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.ModeSetting;
import dev.xenon.reborn.setting.NumberSetting;
import dev.xenon.reborn.util.cave.CaveMap;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Maps the caves in the chunks around you: their walls lit up through the rock, the big caverns rated 1 to 7, and
 * straight 1x2, 2x2 and 3x3 tunnels that players dug (mineshafts and other generated corridors are left out). Only reads chunks your game has already loaded.
 */
public class CaveAnalyzer extends Module {
    public final NumberSetting range = add(new NumberSetting("Range", 4, 2, 8, 1));
    public final NumberSetting maxY = add(new NumberSetting("Max Y", 40, -48, 128, 4));
    public final BooleanSetting walls = add(new BooleanSetting("Cave Walls", true));
    public final ModeSetting detail = add(new ModeSetting("Wall Detail", "Smooth", "Smooth", "Fast"));
    public final NumberSetting wallOpacity = add(new NumberSetting("Wall Opacity", 0.2, 0.05, 0.6, 0.01));
    public final BooleanSetting behindRock = add(new BooleanSetting("Only Behind Rock", true));
    public final BooleanSetting caves = add(new BooleanSetting("Big Caves", true));
    public final NumberSetting minRating = add(new NumberSetting("Min Rating", 3, 1, 7, 1));
    public final NumberSetting maxCaves = add(new NumberSetting("Max Caves", 6, 1, 16, 1));
    public final BooleanSetting tunnels = add(new BooleanSetting("Tunnels", true));
    public final NumberSetting minTunnel = add(new NumberSetting("Min Tunnel Length", 12, 8, 48, 1));
    public final BooleanSetting t1x2 = add(new BooleanSetting("1x2 Tunnels", true));
    public final BooleanSetting t2x2 = add(new BooleanSetting("2x2 Tunnels", true));
    public final BooleanSetting t3x3 = add(new BooleanSetting("3x3 Tunnels", true));
    public final BooleanSetting alerts = add(new BooleanSetting("Tunnel Alerts", true));
    public final BooleanSetting beams = add(new BooleanSetting("Beams", true));
    public final BooleanSetting labels = add(new BooleanSetting("Labels", true));

    public CaveAnalyzer() {
        super("Cave Analyzer", "Lights up caves through rock, rates big caves 1-7 and finds 1x2, 2x2 and 3x3 tunnels.", Category.BASEFINDING);
    }

    /** Something drawn in the world: a cave or a tunnel, with a smoothed position and fade. */
    public static final class Marker {
        public final boolean tunnel;
        public CaveMap.Cave cave;
        public CaveMap.Tunnel path;
        public double x, y, z, tx, ty, tz;
        public float fade, focus;
        public boolean alive = true, closest;

        Marker(CaveMap.Cave c) { tunnel = false; set(c); x = tx; y = ty; z = tz; }
        Marker(CaveMap.Tunnel t) { tunnel = true; set(t); x = tx; y = ty; z = tz; }

        void set(CaveMap.Cave c) { cave = c; tx = c.x(); ty = c.floorY(); tz = c.z(); }
        void set(CaveMap.Tunnel t) { path = t; tx = t.cx(); ty = t.floorY(); tz = t.cz(); }
    }

    private final Map<Long, CaveMap.Snapshot> snapshots = new HashMap<>();
    private final Map<Long, Long> scannedAt = new HashMap<>();
    private final List<Marker> markers = new ArrayList<>();
    private final List<CaveMap.Tunnel> announced = new ArrayList<>();
    private ExecutorService exec;
    private Future<CaveMap.Result> task;
    private CaveMap.Result result;
    private ClientWorld world;
    private int snapBottom = Integer.MIN_VALUE, snapTop, settingsHash, pickHash, centerCx = Integer.MIN_VALUE, centerCz;
    private boolean dirty;
    private long lastAnalysis;

    public CaveMap.Result result() { return result; }
    public List<Marker> markers() { return markers; }

    @Override public void onDisable() { reset(); }

    private void reset() {
        if (task != null) task.cancel(true);
        task = null;
        if (exec != null) exec.shutdownNow();
        exec = null;
        snapshots.clear();
        scannedAt.clear();
        markers.clear();
        announced.clear();
        result = null;
        world = null;
        centerCx = Integer.MIN_VALUE;
        dirty = false;
    }

    @Override public void onTick() {
        if (mc.world != world) { reset(); world = mc.world; }
        int bottom = mc.world.getBottomY();
        int top = Math.max(bottom + 8, Math.min(maxY.get().intValue(), mc.world.getTopYInclusive() + 1));
        if (bottom != snapBottom || top != snapTop) { snapshots.clear(); scannedAt.clear(); snapBottom = bottom; snapTop = top; dirty = true; }

        int r = Math.min(range.get().intValue(), mc.options.getClampedViewDistance());
        ChunkPos me = mc.player.getChunkPos();
        snapshots.keySet().removeIf(k -> Math.abs(ChunkPos.getPackedX(k) - me.x) > r + 1 || Math.abs(ChunkPos.getPackedZ(k) - me.z) > r + 1);
        scannedAt.keySet().retainAll(snapshots.keySet());
        capture(me, r, bottom, top);

        if (task != null && task.isDone()) {
            try { onResult(task.get()); }
            catch (Exception e) { if (!(e instanceof java.util.concurrent.CancellationException)) XenonClient.failed("cave analysis", e); }
            task = null;
        }

        // which caves are shown can change without working everything out again
        int pick = Objects.hash(caves.get(), minRating.get(), maxCaves.get());
        if (pick != pickHash) { pickHash = pick; if (result != null) pick(result); }
        int sizes = (t1x2.get() ? CaveMap.T_1X2 : 0) | (t2x2.get() ? CaveMap.T_2X2 : 0) | (t3x3.get() ? CaveMap.T_3X3 : 0);
        int hash = Objects.hash(r, walls.get(), detail.get(), tunnels.get(), minTunnel.get(), sizes);
        if (hash != settingsHash) { settingsHash = hash; dirty = true; }
        if (me.x != centerCx || me.z != centerCz) dirty = true; // the grid is centred on your chunk
        long now = System.currentTimeMillis();
        if (task == null && dirty && now - lastAnalysis > 600) {
            dirty = false;
            lastAnalysis = now;
            centerCx = me.x;
            centerCz = me.z;
            if (exec == null) exec = Executors.newSingleThreadExecutor(job -> {
                Thread t = new Thread(job, "4E Cave Analyzer");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
            CaveMap.Request req = new CaveMap.Request(new HashMap<>(snapshots), me.x, me.z, r, bottom, top,
                    walls.get(), detail.is("Smooth") ? 2 : 4, detail.is("Smooth") ? 40000 : 24000,
                    mc.player.getX(), mc.player.getY(), mc.player.getZ(), tunnels.get(), minTunnel.get().intValue(), sizes);
            task = exec.submit(() -> CaveMap.analyze(req));
        }
    }

    /** Snapshots the nearest chunks first, a few milliseconds' worth per tick; nearby chunks are refreshed more often. */
    private void capture(ChunkPos me, int r, int bottom, int top) {
        long deadline = System.nanoTime() + 2_500_000L, now = System.currentTimeMillis();
        for (int ring = 0; ring <= r; ring++) {
            for (int dx = -ring; dx <= ring; dx++) for (int dz = -ring; dz <= ring; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                long key = ChunkPos.toLong(me.x + dx, me.z + dz);
                Long at = scannedAt.get(key);
                if (at != null && now - at < (ring <= 1 ? 2000 : 8000)) continue;
                if (!(mc.world.getChunkManager().getChunk(me.x + dx, me.z + dz, ChunkStatus.FULL, false) instanceof WorldChunk chunk)) continue;
                CaveMap.Snapshot s = CaveMap.capture(chunk, bottom, top);
                scannedAt.put(key, now);
                if (!s.sameAs(snapshots.get(key))) { snapshots.put(key, s); dirty = true; }
                if (System.nanoTime() > deadline) return;
            }
        }
    }

    private void onResult(CaveMap.Result res) {
        result = res;
        pick(res);
        if (alerts.get() && tunnels.get()) announce(res.tunnels());
    }

    private void pick(CaveMap.Result res) {
        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        // caves: the nearest ones at or above the minimum rating
        List<CaveMap.Cave> cs = new ArrayList<>();
        if (caves.get()) for (CaveMap.Cave c : res.caves()) if (c.rating() >= minRating.get()) cs.add(c);
        cs.sort(Comparator.comparingDouble(c -> sq(c.x() - px, c.y() - py, c.z() - pz)));
        if (cs.size() > maxCaves.get()) cs = cs.subList(0, maxCaves.get().intValue());
        List<CaveMap.Tunnel> ts = new ArrayList<>(res.tunnels());
        ts.sort(Comparator.comparingDouble(t -> sq(t.cx() - px, t.floorY() - py, t.cz() - pz)));
        if (ts.size() > 12) ts = ts.subList(0, 12);

        // match to what is already shown, so labels glide instead of jumping when a cave grows as chunks load
        for (Marker m : markers) m.alive = false;
        for (CaveMap.Cave c : cs) {
            Marker best = null;
            double bestD = 12 * 12;
            for (Marker m : markers) {
                if (m.tunnel || m.alive) continue;
                double d = sq(m.tx - c.x(), m.ty - c.floorY(), m.tz - c.z());
                if (d < bestD) { bestD = d; best = m; }
            }
            if (best == null) markers.add(best = new Marker(c));
            else best.set(c);
            best.alive = true;
        }
        for (CaveMap.Tunnel t : ts) {
            Marker best = null;
            for (Marker m : markers) if (m.tunnel && !m.alive && m.path.sameAs(t)) { best = m; break; }
            if (best == null) markers.add(best = new Marker(t));
            else best.set(t);
            best.alive = true;
        }
        Marker closest = null;
        for (Marker m : markers) {
            m.closest = false;
            if (!m.tunnel && m.alive && (closest == null || sq(m.tx - px, m.ty - py, m.tz - pz) < sq(closest.tx - px, closest.ty - py, closest.tz - pz))) closest = m;
        }
        if (closest != null) closest.closest = true;
    }

    private void announce(List<CaveMap.Tunnel> found) {
        List<CaveMap.Tunnel> fresh = new ArrayList<>();
        for (CaveMap.Tunnel t : found) {
            boolean known = false;
            for (int i = 0; i < announced.size(); i++) if (announced.get(i).sameAs(t)) { announced.set(i, t); known = true; break; }
            if (!known) { announced.add(t); fresh.add(t); }
        }
        if (fresh.isEmpty() || mc.inGameHud == null) return;
        for (int i = 0; i < Math.min(3, fresh.size()); i++) {
            CaveMap.Tunnel t = fresh.get(i);
            String where = (int) Math.floor(t.cx()) + " " + t.floorY() + " " + (int) Math.floor(t.cz());
            String msg = t.size() + " tunnel " + t.length() + (t.edge() ? "+" : "") + " long, " + t.direction() + ", at " + where;
            chat(msg);
            ModuleManager.get(Notifications.class).alert(this, msg);
        }
        if (fresh.size() > 3) chat("and " + (fresh.size() - 3) + " more tunnel" + (fresh.size() == 4 ? "" : "s") + " around you");
    }

    private void chat(String msg) {
        mc.inGameHud.getChatHud().addMessage(Text.literal("[4E] ").formatted(Formatting.GOLD).append(Text.literal(msg).formatted(Formatting.WHITE)));
    }

    /** Called every frame: fades markers in and out and glides them to their latest position. */
    public void animate(float dt) {
        float k = 1f - (float) Math.exp(-5f * dt);
        for (Iterator<Marker> it = markers.iterator(); it.hasNext(); ) {
            Marker m = it.next();
            m.fade += ((m.alive ? 1f : 0f) - m.fade) * (1f - (float) Math.exp(-(m.alive ? 4f : 7f) * dt));
            m.x += (m.tx - m.x) * k;
            m.y += (m.ty - m.y) * k;
            m.z += (m.tz - m.z) * k;
            if (!m.alive && m.fade < 0.01f) it.remove();
        }
    }

    private static double sq(double x, double y, double z) { return x * x + y * y + z * z; }
}
