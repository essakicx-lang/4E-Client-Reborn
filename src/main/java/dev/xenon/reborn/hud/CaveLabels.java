package dev.xenon.reborn.hud;

import dev.xenon.reborn.module.modules.CaveAnalyzer;
import dev.xenon.reborn.util.Projection;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.UI;
import dev.xenon.reborn.util.cave.CaveMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Cave Analyzer tags: rating (or length) and distance, opening up to show the size when you look at one.
 * Drawn in design units inside {@link Overlays}.
 */
public final class CaveLabels {
    private CaveLabels() {}

    private static final float TITLE = 15f, SMALL = 12.5f, PAD = 11f;

    private static final class Tag {
        final CaveAnalyzer.Marker m;
        final float sx, sy, alpha;
        final double dist;
        final String title, value, distance, detail;
        float w, h, y;

        Tag(CaveAnalyzer.Marker m, float sx, float sy, float alpha, double dist) {
            this.m = m; this.sx = sx; this.sy = sy; this.alpha = alpha; this.dist = dist;
            distance = Math.round(dist) + "m";
            if (m.tunnel) {
                CaveMap.Tunnel t = m.path;
                title = t.size() + " Tunnel";
                value = t.length() + (t.edge() ? "+" : "") + " long";
                detail = t.direction() + "  ·  Y " + t.floorY() + "  ·  " + t.ends();
            } else {
                CaveMap.Cave c = m.cave;
                title = m.closest ? "Closest cave" : "Cave";
                value = c.rating() + (c.cut() && c.rating() < 7 ? "+" : "") + "/7";
                detail = c.width() + " × " + c.depth() + " × " + c.height() + "  ·  floor Y " + c.floorY();
            }
        }
    }

    public static void render(DrawContext ctx, MinecraftClient mc, CaveAnalyzer ca) {
        if (ca.markers().isEmpty()) return;
        Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
        double reach = ca.range.get() * 16 * 1.25;
        List<Tag> tags = new ArrayList<>();
        for (CaveAnalyzer.Marker m : ca.markers()) {
            Vec3d anchor = new Vec3d(m.x, m.y + (m.tunnel ? 3.6 : 2.5), m.z);
            double dist = anchor.distanceTo(cam), flat = Math.hypot(m.x - cam.x, m.z - cam.z);
            float a = m.fade * (float) (1 - Math.max(0, Math.min(1, (flat - reach * 0.75) / (reach * 0.25))));
            if (a < 0.02f) { m.focus = 0; continue; }
            float[] s = Projection.toScreen(anchor);
            if (s == null) { m.focus = 0; continue; }
            tags.add(new Tag(m, (float) UI.toDesign(s[0]), (float) UI.toDesign(s[1]), a, dist));
        }
        if (tags.isEmpty()) return;
        tags.sort((x, y) -> Double.compare(x.dist, y.dist)); // nearest first: they get first pick of the space

        // the tag nearest the crosshair opens up to show its size
        Tag focused = null;
        float best = 90f;
        for (Tag t : tags) {
            float d = (float) Math.hypot(t.sx - UI.width / 2f, t.sy - UI.height / 2f);
            if (d < best) { best = d; focused = t; }
        }
        for (Tag t : tags) {
            t.m.focus = UI.smooth(t.m.focus, t == focused ? 1f : 0f, 12f);
            float main = UI.textWidth(t.title, TITLE, true) + 8 + UI.textWidth(t.value, TITLE, true) + 14 + UI.textWidth(t.distance, SMALL, false);
            float wide = Math.max(main, UI.textWidth(t.detail, SMALL, false));
            float f = UI.easeOutCubic(t.m.focus);
            t.w = 22 + PAD * 2 + main + (wide - main) * f;
            t.h = 34 + (t.m.tunnel ? 0 : 8) + 20 * f;
        }
        // stack tags that would overlap, nearest stays put
        List<Tag> placed = new ArrayList<>();
        for (Tag t : tags) {
            float y = t.sy - t.h;
            boolean moved = true;
            for (int guard = 0; moved && guard < 12; guard++) {
                moved = false;
                for (Tag p : placed) {
                    boolean overlapX = t.sx - t.w / 2 < p.sx + p.w / 2 && t.sx + t.w / 2 > p.sx - p.w / 2;
                    if (overlapX && y < p.y + p.h + 4 && y + t.h > p.y - 4) { y = p.y - t.h - 4; moved = true; }
                }
            }
            t.y = y;
            placed.add(t);
        }
        for (int i = tags.size() - 1; i >= 0; i--) draw(ctx, tags.get(i)); // far ones first, near ones on top
    }

    private static void draw(DrawContext ctx, Tag t) {
        float prev = UI.alpha;
        UI.alpha = prev * t.alpha;
        int col = CaveRender.color(t.m);
        int x = Math.round(t.sx - t.w / 2), y = Math.round(t.y), w = Math.round(t.w), h = Math.round(t.h);
        UI.shadow(ctx, x, y + 2, w, h, 10, 14, 0x50000000);
        UI.outlineRound(ctx, x, y, w, h, 10, Theme.withAlpha(col, 0x55), Theme.surface(0xD8));
        // dot, title, value, distance
        float cx = x + PAD;
        UI.circle(ctx, Math.round(cx + 4), y + 17, 4, col);
        cx += 15;
        cx = UI.textCentered(ctx, t.title, cx, y + 2, 30, TITLE, 0xFFF2F2F2, true) + 8;
        UI.textCentered(ctx, t.value, cx, y + 2, 30, TITLE, col, true);
        float dw = UI.textWidth(t.distance, SMALL, false);
        UI.textCentered(ctx, t.distance, x + w - PAD - dw, y + 3, 30, SMALL, Theme.SUB, false);
        float lineY = y + 32;
        if (!t.m.tunnel) { // rating: seven segments, filled up to the rating
            int segs = 7, gap = 3;
            float sw = (w - PAD * 2 - gap * (segs - 1)) / segs;
            int r = t.m.cave.rating();
            for (int i = 0; i < segs; i++) {
                int c = i < r ? col : i == r && t.m.cave.cut() ? Theme.withAlpha(col, 0x50) : 0x30FFFFFF;
                UI.round(ctx, Math.round(x + PAD + i * (sw + gap)), Math.round(lineY), Math.round(sw), 4, 2, c);
            }
            lineY += 8;
        }
        float f = UI.easeOutCubic(t.m.focus);
        if (f > 0.05f) {
            UI.alpha = prev * t.alpha * f;
            UI.textCentered(ctx, t.detail, x + PAD, lineY - 2, 22, SMALL, 0xFFC9CBD3, false);
        }
        UI.alpha = prev;
    }
}
