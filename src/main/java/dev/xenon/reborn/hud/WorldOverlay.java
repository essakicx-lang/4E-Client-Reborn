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
        Vec3d eye = cam.add(mc.player.getRotationVec(td).multiply(0.5));
        // gather first, then draw each render layer in one go (switching layers mid-way would close the buffer)
        record Outline(Box box, int color, int fillColor) {}
        record Line(Vec3d a, Vec3d b, int color, float width) {}
        java.util.List<Outline> boxes = new java.util.ArrayList<>();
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
            for (Entity e : mc.world.getEntities()) {
                if (!(e instanceof PlayerEntity p) || p == mc.player || !p.isAlive()) continue;
                Vec3d pos = e.getLerpedPos(td).add(0, e.getHeight() / 2, 0);
                float dist = mc.player.distanceTo(e);
                int color = Theme.lerp(0xFFFF4040, Theme.MID, Math.min(1, dist / 40.0));
                lines.add(new Line(eye, pos, color, pe.tracerWidth.get().floatValue()));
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
                Box b = e.getBoundingBox().offset(off).expand(0.04);
                int c = ItemESP.color(it.getStack());
                boxes.add(new Outline(b, Theme.withAlpha(c, 0xE0), Theme.withAlpha(c, 0x26)));
            }
        }

        if (boxes.isEmpty() && lines.isEmpty() && chunkQuads.isEmpty() && chams.isEmpty()) return;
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
        for (Outline o : boxes) if (o.fillColor != 0) WorldRender.boxFill(ms, fill, cam, o.box, o.fillColor);
        if (!chunkQuads.isEmpty()) {
            VertexConsumer glow = ctx.consumers().getBuffer(WorldRender.GLOW_XRAY);
            for (int i = 0; i < chunkQuads.size(); i++) {
                Vec3d[] q = chunkQuads.get(i); int c = chunkCols.get(i);
                WorldRender.quad(ms, glow, cam, q[0], c, q[1], c, q[2], c, q[3], c);
            }
        }
        VertexConsumer vc = ctx.consumers().getBuffer(WorldRender.ESP_LINES);
        for (Outline o : boxes) WorldRender.box(ms, vc, cam, o.box, o.color, 2f);
        for (Line l : lines) WorldRender.line(ms, vc, cam, l.a, l.b, l.color, l.width);
    }
}
