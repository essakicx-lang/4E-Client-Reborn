package dev.xenon.reborn.hud;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.*;
import dev.xenon.reborn.util.ChunkScanner;
import dev.xenon.reborn.util.Theme;
import net.minecraft.util.math.BlockPos;
import dev.xenon.reborn.util.WorldRender;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

/** 3D overlays: world effects and player tracers. */
public final class WorldOverlay {
    private WorldOverlay() {}

    // When each highlighted thing was first seen, so new boxes fade and pop in instead of appearing at once.
    private static final java.util.Map<Long, long[]> SEEN = new java.util.HashMap<>();
    private static long frame;

    /** 0 when {@code key} first shows up, easing to 1 over a quarter second. */
    private static float appear(long key, long now) {
        long[] s = SEEN.computeIfAbsent(key, k -> new long[]{now, frame});
        if (frame - s[1] > 30) s[0] = now; // gone for a while: fade in again
        s[1] = frame;
        return Math.min(1f, (now - s[0]) / 260f);
    }

    /** Dims boxes far from the camera so a screen full of distant ones stays readable. */
    private static float distFade(Vec3d cam, Box b) {
        double d = cam.distanceTo(b.getCenter());
        double t = Math.max(0, Math.min(1, (d - 20) / 80));
        return (float) (1 - 0.6 * t * t * (3 - 2 * t));
    }

    private static float shown(float a) { return dev.xenon.reborn.util.UI.easeOutCubic(a); }

    /** Pushes a matrix that scales a vein about its centre (for the pop-in); pop it after drawing. */
    private static void veinMatrix(MatrixStack ms, Vec3d cam, OreSim.Vein v, float scale) {
        ms.push();
        if (scale == 1f) return;
        float cx = (float) (v.center().x - cam.x), cy = (float) (v.center().y - cam.y), cz = (float) (v.center().z - cam.z);
        ms.translate(cx, cy, cz);
        ms.scale(scale, scale, scale);
        ms.translate(-cx, -cy, -cz);
    }

    private static Box pop(Box b, float a) {
        return WorldRender.scaled(b, 0.82 + 0.18 * dev.xenon.reborn.util.UI.easeOutBack(a));
    }

    private static boolean ghostsWork = true;

    /** A HiddenESP block to draw see-through: its state, the pop-in scale and the fade. */
    private record Ghost(BlockPos pos, net.minecraft.block.BlockState state, float scale, float k) {}

    /**
     * HiddenESP's blocks, drawn as their real models at 60% through walls.
     * Done in one go on its own layer, before the box fills, so the other buffers are not interrupted.
     */
    private static void renderGhosts(WorldRenderContext ctx, MatrixStack ms, Vec3d cam, java.util.List<Ghost> ghosts) {
        if (!ghostsWork) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            VertexConsumer base = ctx.consumers().getBuffer(net.minecraft.client.render.RenderLayers.textSeeThrough(
                    net.minecraft.client.texture.SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE));
            for (Ghost g : ghosts) {
                BlockPos p = g.pos;
                float scale = g.scale, k = g.k;
                var model = mc.getBlockRenderManager().getModel(g.state);
                ms.push();
                ms.translate(p.getX() - cam.x + 0.5, p.getY() - cam.y + 0.5, p.getZ() - cam.z + 0.5);
                ms.scale(scale, scale, scale);
                ms.translate(-0.5, -0.5, -0.5);
                net.minecraft.client.render.block.BlockModelRenderer.render(ms.peek(), new dev.xenon.reborn.util.FadedVertexConsumer(base, 0.6f * k),
                        model, 1f, 1f, 1f, 0xF000F0, net.minecraft.client.render.OverlayTexture.DEFAULT_UV);
                ms.pop();
            }
        } catch (Throwable t) {
            ghostsWork = false; // boxes only from here on
            dev.xenon.reborn.XenonClient.LOGGER.error("HiddenESP block models failed, showing boxes only", t);
        }
    }

    public static void render(WorldRenderContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) return;
        if (ctx.consumers() == null || ctx.matrices() == null) return;
        MatrixStack ms = ctx.matrices();
        Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
        float td = mc.getRenderTickCounter().getTickProgress(true);
        // effects: glow quads, then crisp lines, then the through-walls target ring
        Ambience.renderAurora(ms, ctx.consumers().getBuffer(WorldRender.GLOW), cam);
        Ambience.renderSkyLines(ms, ctx.consumers().getBuffer(net.minecraft.client.render.RenderLayers.lines()), cam);
        FogOverlay.render(ms, ctx.consumers(), cam); // after the sky effects so solid fog hides them
        CaveRender.render(ms, ctx.consumers(), cam);
        Effects.renderFill(ms, ctx.consumers().getBuffer(WorldRender.FILL), cam);
        Effects.renderGlow(ms, ctx.consumers().getBuffer(WorldRender.GLOW), cam, td);
        Effects.renderLines(ms, ctx.consumers().getBuffer(net.minecraft.client.render.RenderLayers.lines()), cam);
        Effects.renderTarget(ms, ctx.consumers().getBuffer(WorldRender.GLOW_XRAY), null, cam, td);
        // gather first, then draw each render layer in one go (switching layers mid-way would close the buffer)
        // flat: one even fill (StorageESP); otherwise the fill fades from the base to the lid. color 0 = no outline
        record Outline(Box box, int color, int fillColor, float k, boolean flat) {
            Outline(Box box, int color, int fillColor, float k) { this(box, color, fillColor, k, false); }
        }
        long now = System.currentTimeMillis();
        if (++frame % 60 == 0) SEEN.values().removeIf(v -> frame - v[1] > 30);
        record Line(Vec3d a, Vec3d b, int color, float width, boolean glow) {
            Line(Vec3d a, Vec3d b, int color, float width) { this(a, b, color, width, false); }
        }
        java.util.List<Outline> boxes = new java.util.ArrayList<>();
        record Solid(Box box, int color, boolean shaded) {}
        java.util.List<Solid> solids = new java.util.ArrayList<>(); // StorageESP: filled boxes, no outline
        java.util.List<Line> lines = new java.util.ArrayList<>();
        java.util.List<Vec3d[]> chunkQuads = new java.util.ArrayList<>();
        java.util.List<Integer> chunkCols = new java.util.ArrayList<>();

        PlayerESP pe = ModuleManager.get(PlayerESP.class);
        java.util.List<Vec3d[]> chams = new java.util.ArrayList<>();
        if (pe.isEnabled() && pe.chams.get()) {
            for (Entity e : mc.world.getEntities()) {
                if (!(e instanceof PlayerEntity p) || !p.isAlive() || p.isInvisible()) continue;
                if (p == mc.player && !(pe.self.get() && (!mc.options.getPerspective().isFirstPerson() || ModuleManager.get(Freecam.class).active()))) continue;
                chams.addAll(dev.xenon.reborn.util.PlayerShape.boxes(p, td));
            }
        }
        if (pe.isEnabled() && pe.tracers.get()) {
            Vec3d from = dev.xenon.reborn.util.Projection.tracerStart(pe.tracerOrigin.get(), td);
            for (Entity e : mc.world.getEntities()) {
                if (!(e instanceof PlayerEntity p) || p == mc.player || !p.isAlive()) continue;
                Vec3d pos = e.getLerpedPos(td).add(0, e.getHeight() / 2, 0);
                float dist = mc.player.distanceTo(e);
                int color = Theme.lerp(0xFFFF4040, Theme.MID, Math.min(1, dist / 40.0));
                lines.add(new Line(from, pos, color, pe.tracerWidth.get().floatValue(), true));
            }
        }

        StorageESP se = ModuleManager.get(StorageESP.class);
        if (se.isEnabled()) {
            int r = Math.min(se.range.get().intValue(), mc.options.getClampedViewDistance());
            int fillA = (int) Math.round(255 * se.opacity.get());
            Vec3d from = dev.xenon.reborn.util.Projection.tracerStart(se.tracerOrigin.get(), td);
            ChunkPos me = new ChunkPos(BlockPos.ofFloored(cam)); // around the camera, so it works in freecam
            for (int cx = me.x - r; cx <= me.x + r; cx++) for (int cz = me.z - r; cz <= me.z + r; cz++) {
                if (!(mc.world.getChunkManager().getChunk(cx, cz, ChunkStatus.FULL, false) instanceof WorldChunk chunk)) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    int c = se.color(be);
                    if (c == 0) continue;
                    Box real = StorageESP.box(mc.world, be);
                    if (real == null) continue; // second half of a double chest
                    float a = appear(be.getPos().asLong() * 31 + 1, now);
                    Box box = pop(real.expand(0.002), a);
                    float k = shown(a) * distFade(cam, box);
                    solids.add(new Solid(box, Theme.withAlpha(c, Math.round(fillA * k)), se.shaded.get()));
                    if (se.tracers.get()) lines.add(new Line(from, box.getCenter(), WorldRender.fade(Theme.withAlpha(c, 0xC8), k), 1.5f, true));
                }
            }
        }

        BlockESP bes = ModuleManager.get(BlockESP.class);
        if (bes.isEnabled()) {
            Vec3d from = dev.xenon.reborn.util.Projection.tracerStart(bes.tracerOrigin.get(), td);
            double maxSq = bes.range.get() * bes.range.get();
            Vec3d me = mc.player.getEntityPos();
            for (ChunkScanner.Result res : ChunkScanner.results().values()) for (BlockPos p : res.blocks) {
                if (p.toCenterPos().squaredDistanceTo(me) > maxSq) continue;
                var st = mc.world.getBlockState(p);
                if (!bes.matches(st)) continue; // mined since the scan
                int c = bes.color(st);
                float a = appear(p.asLong() * 31 + 2, now);
                Box box = pop(new Box(p), a);
                float k = shown(a) * distFade(cam, box);
                boxes.add(new Outline(box, c, Theme.withAlpha(c, 0x2C), k));
                if (bes.tracers.get()) lines.add(new Line(from, box.getCenter(), WorldRender.fade(Theme.withAlpha(c, 0xC8), k), 1.5f, true));
            }
        }

        ChunkFinder cf = ModuleManager.get(ChunkFinder.class);
        if (cf.isEnabled()) {
            double y = Math.floor(mc.player.getY()) + cf.height.get() + 0.02;
            for (var en : ChunkScanner.results().entrySet()) {
                ChunkScanner.Result res = en.getValue();
                if (res.score < cf.minScore.get()) continue;
                int x0 = ChunkPos.getPackedX(en.getKey()) << 4, z0 = ChunkPos.getPackedZ(en.getKey()) << 4;
                double heat = Math.min(1, res.score / 40.0);
                int col = Theme.lerp(Theme.MID, 0xFFFF4D57, heat);
                Vec3d a = new Vec3d(x0, y, z0), b = new Vec3d(x0 + 16, y, z0), c = new Vec3d(x0 + 16, y, z0 + 16), d = new Vec3d(x0, y, z0 + 16);
                chunkQuads.add(new Vec3d[]{a, b, c, d});
                chunkCols.add(Theme.withAlpha(col, (int) (40 + 50 * heat)));
                int lc = Theme.withAlpha(col, 230);
                lines.add(new Line(a, b, lc, 2.5f)); lines.add(new Line(b, c, lc, 2.5f));
                lines.add(new Line(c, d, lc, 2.5f)); lines.add(new Line(d, a, lc, 2.5f));
            }
        }

        ItemESP ie = ModuleManager.get(ItemESP.class);
        if (ie.isEnabled() && ie.boxes.get()) {
            double maxSq = ie.range.get() * ie.range.get();
            for (Entity e : mc.world.getEntities()) {
                if (!(e instanceof net.minecraft.entity.ItemEntity it) || !ie.shows(it) || e.squaredDistanceTo(mc.player) > maxSq) continue;
                Vec3d off = e.getLerpedPos(td).subtract(e.getEntityPos()).add(0, ItemESP.bob(it, td), 0);
                float a = appear(((long) e.getId() << 3) | 3, now);
                Box b = pop(e.getBoundingBox().offset(off).expand(0.04), a);
                int c = ItemESP.color(it.getStack());
                boxes.add(new Outline(b, Theme.withAlpha(c, 0xE0), Theme.withAlpha(c, 0x2A), shown(a)));
            }
        }

        StashFinder sf = ModuleManager.get(StashFinder.class);
        if (sf.isEnabled() && sf.highlight.get()) {
            for (StashFinder.Stash st : sf.stashes().values()) {
                Box b = st.bounds().expand(0.08);
                float a = appear(BlockPos.ofFloored(b.getCenter()).asLong() * 31 + 4, now);
                boxes.add(new Outline(b, 0xFFFFB13B, 0x1CFFB13B, shown(a)));
            }
        }

        HiddenESP hx = ModuleManager.get(HiddenESP.class);
        java.util.List<Ghost> ghosts = new java.util.ArrayList<>();
        if (hx.isEnabled()) {
            long life = hx.life();
            Vec3d from = dev.xenon.reborn.util.Projection.tracerStart("Crosshair", td);
            java.util.Set<Long> modelled = new java.util.HashSet<>();
            for (HiddenESP.Find f : hx.finds()) {
                float k = f.fade(now, life);
                if (k <= 0.01f) continue;
                boolean onBlock = f.onBlock();
                float a = appear(f.pos.asLong() * 31 + 5 + f.kind.ordinal() * 7L, now);
                Box box = f.area != null ? f.area.expand(0.06) : onBlock ? new Box(f.pos).expand(0.004) : Box.of(f.point.add(0, 0.25, 0), 0.5, 0.5, 0.5);
                box = pop(box, a);
                float flash = Math.max(0, 1 - (now - f.ping) / 700f); // fresh activity flares up for a moment
                float kk = shown(a) * k;
                // with the real block drawn inside, the fill only tints it
                boolean model = hx.models.get() && onBlock && f.model() != null;
                if (model && modelled.add(f.pos.asLong()))
                    ghosts.add(new Ghost(f.pos, f.model(), (float) (0.82 + 0.18 * dev.xenon.reborn.util.UI.easeOutBack(a)), kk));
                boxes.add(new Outline(box, f.kind.color, Theme.withAlpha(f.kind.color, Math.round((model ? 0x14 : 0x2C) + 0x50 * flash)), kk, true));
                // footstep trails would be a fan of lines: only fresh ones get a tracer
                if (hx.tracers.get() && (onBlock || now - f.last < 3000))
                    lines.add(new Line(from, box.getCenter(), WorldRender.fade(Theme.withAlpha(f.kind.color, 0xB8), kk), 1.4f, true));
            }
        }

        // OreSim: each vein is one lump, its outside faces filled and only its silhouette outlined
        record VeinDraw(OreSim.Vein v, float scale, float k) {}
        java.util.List<VeinDraw> veins = new java.util.ArrayList<>();
        OreSim os = ModuleManager.get(OreSim.class);
        if (os.isEnabled()) {
            Vec3d from = dev.xenon.reborn.util.Projection.tracerStart("Crosshair", td);
            int traced = 0;
            for (OreSim.Vein v : os.veins()) { // nearest first
                float a = appear(v.blocks()[0] * 31 + 6, now);
                float k = shown(a) * distFade(cam, v.bounds());
                veins.add(new VeinDraw(v, (float) (0.82 + 0.18 * dev.xenon.reborn.util.UI.easeOutBack(a)), k));
                if (os.tracers.get() && traced++ < 16)
                    lines.add(new Line(from, v.center(), WorldRender.fade(Theme.withAlpha(v.ore().color, 0xB0), k), 1.3f, true));
            }
        }

        boolean crumbs = ModuleManager.get(Breadcrumbs.class).isEnabled() && ModuleManager.get(Breadcrumbs.class).throughWalls.get();
        if (boxes.isEmpty() && solids.isEmpty() && lines.isEmpty() && chunkQuads.isEmpty() && chams.isEmpty() && veins.isEmpty() && !crumbs) return;
        if (!ghosts.isEmpty()) renderGhosts(ctx, ms, cam, ghosts);
        VertexConsumer fill = ctx.consumers().getBuffer(WorldRender.FILL_XRAY);
        if (!chams.isEmpty()) {
            int a = (int) (255 * pe.chamsAlpha.get());
            int top = Theme.withAlpha(Theme.LIGHT, a), bottom = Theme.withAlpha(Theme.DEEP, a);
            for (Vec3d[] b : chams) {
                double y0 = b[0].y, y1 = b[0].y;
                for (Vec3d v : b) { y0 = Math.min(y0, v.y); y1 = Math.max(y1, v.y); }
                for (int[] f : dev.xenon.reborn.util.PlayerShape.FACES) {
                    int[] cs = new int[4];
                    for (int i = 0; i < 4; i++) cs[i] = Theme.lerp(top, bottom, Math.max(0, Math.min(1, 1 - (b[f[i]].y - b[0].y + 0.9) / 1.9)));
                    WorldRender.quad(ms, fill, cam, b[f[0]], cs[0], b[f[1]], cs[1], b[f[2]], cs[2], b[f[3]], cs[3]);
                }
            }
        }
        for (Solid o : solids) {
            if (o.shaded) WorldRender.solidBox(ms, fill, cam, o.box, o.color);
            else WorldRender.boxFill(ms, fill, cam, o.box, o.color);
        }
        // fills are stronger at the base and fade towards the lid
        for (Outline o : boxes) if (o.fillColor != 0) {
            float base = (o.fillColor >>> 24) * o.k;
            if (o.flat) { WorldRender.boxFill(ms, fill, cam, o.box, Theme.withAlpha(o.fillColor, Math.round(base))); continue; }
            WorldRender.boxFill(ms, fill, cam, o.box, Theme.withAlpha(o.fillColor, Math.min(255, Math.round(base * 1.6f))),
                    Theme.withAlpha(o.fillColor, Math.round(base * 0.35f)));
        }
        for (VeinDraw d : veins) {
            int c = Theme.withAlpha(d.v.ore().color, Math.round(0x34 * d.k));
            veinMatrix(ms, cam, d.v, d.scale);
            for (int i = 0; i < d.v.blocks().length; i++) WorldRender.blockFaces(ms, fill, cam, d.v.blocks()[i], d.v.faces()[i], c);
            ms.pop();
        }
        if (!chunkQuads.isEmpty()) {
            VertexConsumer glow = ctx.consumers().getBuffer(WorldRender.GLOW_XRAY);
            for (int i = 0; i < chunkQuads.size(); i++) {
                Vec3d[] q = chunkQuads.get(i); int c = chunkCols.get(i);
                WorldRender.quad(ms, glow, cam, q[0], c, q[1], c, q[2], c, q[3], c);
            }
        }
        VertexConsumer vc = ctx.consumers().getBuffer(WorldRender.ESP_LINES);
        for (Outline o : boxes) if (o.color != 0) WorldRender.glowBox(ms, vc, cam, o.box, WorldRender.fade(o.color, o.k), o.flat ? 1.6f : 2f);
        for (VeinDraw d : veins) { // same soft halo as the boxes: wide and faint, then the crisp line
            int c = WorldRender.fade(d.v.ore().color, d.k), al = c >>> 24;
            veinMatrix(ms, cam, d.v, d.scale);
            for (int i = 0; i < d.v.blocks().length; i++) {
                long p = d.v.blocks()[i]; int e = d.v.edges()[i];
                if (e == 0) continue;
                WorldRender.blockEdges(ms, vc, cam, p, e, Theme.withAlpha(c, al * 10 / 100), 1.6f * 4.2f);
                WorldRender.blockEdges(ms, vc, cam, p, e, Theme.withAlpha(c, al * 22 / 100), 1.6f * 2.4f);
                WorldRender.blockEdges(ms, vc, cam, p, e, c, 1.6f);
            }
            ms.pop();
        }
        if (ModuleManager.get(Breadcrumbs.class).throughWalls.get()) Effects.renderBreadcrumbs(ms, vc, cam);
        // tracers get a soft halo under the crisp line so they read on bright and dark ground alike
        for (Line l : lines) if (l.glow) WorldRender.line(ms, vc, cam, l.a, l.b, WorldRender.fade(l.color, 0.22f), l.width * 3.2f);
        for (Line l : lines) WorldRender.line(ms, vc, cam, l.a, l.b, l.color, l.width);
    }
}
