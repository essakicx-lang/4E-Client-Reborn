package dev.xenon.reborn.hud;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.*;
import dev.xenon.reborn.util.Projection;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.UI;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 2D overlays drawn in design units: nametags, damage numbers, hitmarker and keystrokes. */
public final class Overlays {
    private Overlays() {}

    public static void render(DrawContext ctx, MinecraftClient mc) {
        float td = mc.getRenderTickCounter().getTickProgress(true);
        if (ModuleManager.get(DamageNumbers.class).isEnabled()) damageNumbers(ctx);
        if (ModuleManager.get(Hitmarker.class).isEnabled()) hitmarker(ctx);
        ItemESP ie = ModuleManager.get(ItemESP.class);
        if (ie.isEnabled() && ie.labels.get()) itemLabels(ctx, mc, ie, td);
        StashFinder sf = ModuleManager.get(StashFinder.class);
        if (sf.isEnabled() && sf.highlight.get()) stashLabels(ctx, sf);
        HiddenESP hx = ModuleManager.get(HiddenESP.class);
        if (hx.isEnabled() && hx.labels.get()) hiddenLabels(ctx, mc, hx);
        CaveAnalyzer ca = ModuleManager.get(CaveAnalyzer.class);
        if (ca.isEnabled() && ca.labels.get()) CaveLabels.render(ctx, mc, ca);
    }

    private static float[] design(Vec3d p) {
        float[] s = Projection.toScreen(p);
        if (s == null) return null;
        return new float[]{(float) UI.toDesign(s[0]), (float) UI.toDesign(s[1]), s[2]};
    }

    // ---------------------------------------------------------------- damage numbers
    private static void damageNumbers(DrawContext ctx) {
        long now = System.currentTimeMillis();
        for (Effects.DamageNum d : Effects.DAMAGE) {
            float t = (now - d.time()) / 1000f;
            // rises fast then settles, pops in with a little overshoot, and fades out smoothly
            float[] s = design(d.pos().add(0, 1.05 * UI.easeOutCubic(t), 0));
            if (s == null) continue;
            float pop = 0.55f + 0.55f * UI.easeOutBack(t / 0.28f) - 0.1f * Math.max(0, t - 0.28f);
            float ft = Math.max(0, Math.min(1, (t - 0.55f) / 0.45f));
            float fade = 1 - ft * ft * (3 - 2 * ft);
            float size = 34 * pop * Math.max(0.6f, Math.min(1.1f, 8f / s[2] + 0.5f));
            String str = String.format(java.util.Locale.ROOT, d.amount() % 1 == 0 ? "%.0f" : "%.1f", d.amount());
            boolean big = d.amount() >= 6;
            int col = big ? Theme.LIGHT : 0xFFFFFFFF;
            float prev = UI.alpha;
            UI.alpha = prev * Math.max(0, fade);
            float w = UI.textWidth(str, size, true);
            UI.shadow(ctx, Math.round(s[0] - w / 2 - 4), Math.round(s[1] - size * 0.6f), Math.round(w + 8), Math.round(size * 1.2f),
                    Math.round(size * 0.5f), Math.round(size * 0.7f), Theme.withAlpha(Theme.MID, big ? 0x90 : 0x50));
            UI.textCentered(ctx, str, s[0] - w / 2 + 1.5f, s[1] - size / 2 + 1.5f, size, size, 0x90000000, true);
            UI.textCentered(ctx, str, s[0] - w / 2, s[1] - size / 2, size, size, col, true);
            UI.alpha = prev;
        }
    }

    // ---------------------------------------------------------------- item labels
    private static void itemLabels(DrawContext ctx, MinecraftClient mc, ItemESP ie, float td) {
        double maxSq = ie.range.get() * ie.range.get();
        List<net.minecraft.entity.ItemEntity> items = new ArrayList<>();
        for (var e : mc.world.getEntities())
            if (e instanceof net.minecraft.entity.ItemEntity it && ie.shows(it) && e.squaredDistanceTo(mc.player) <= maxSq) items.add(it);
        items.sort((a, b) -> Double.compare(a.squaredDistanceTo(mc.player), b.squaredDistanceTo(mc.player)));
        // drops lying together share one label: the nearest names it, the rest are counted
        List<ItemGroup> groups = new ArrayList<>();
        for (var it : items) {
            Vec3d at = it.getLerpedPos(td);
            ItemGroup g = null;
            for (ItemGroup o : groups) if (o.at.squaredDistanceTo(at) < 1.0) { g = o; break; }
            if (g != null) {
                if (net.minecraft.item.ItemStack.areItemsAndComponentsEqual(g.lead.getStack(), it.getStack())) g.count += it.getStack().getCount();
                else g.others++;
                continue;
            }
            if (groups.size() >= 40) continue; // piles of drops stay readable
            groups.add(new ItemGroup(it, at, it.getStack().getCount()));
        }
        // nearest first gets its spot; a label that would cover one already placed moves up above it
        List<float[]> placed = new ArrayList<>();
        List<Runnable> draws = new ArrayList<>();
        for (ItemGroup g : groups) {
            var it = g.lead;
            float[] s = design(g.at.add(0, it.getHeight() + 0.35 + ItemESP.bob(it, td), 0));
            if (s == null) continue;
            var stack = it.getStack();
            String name = stack.getName().getString();
            String extra = (g.count > 1 ? "x" + g.count : "") + (g.others > 0 ? (g.count > 1 ? "  " : "") + "+" + g.others : "");
            float size = Math.max(11f, Math.min(15f, 15f * 6f / Math.max(6f, s[2])));
            int h = Math.round(size + 12), icon = h - 6;
            float tw = UI.textWidth(name, size, false), ew = extra.isEmpty() ? 0 : UI.textWidth(extra, size, true) + 6;
            int w = Math.round(8 + icon + 6 + tw + ew + 11);
            float x = s[0] - w / 2f, y = s[1] - h / 2f;
            for (int pass = 0; pass < 8; pass++) {
                boolean moved = false;
                for (float[] r : placed)
                    if (x < r[0] + r[2] + 2 && x + w + 2 > r[0] && y < r[1] + r[3] + 2 && y + h + 2 > r[1]) { y = r[1] - h - 3; moved = true; }
                if (!moved) break;
            }
            placed.add(new float[]{x, y, w, h});
            int px = Math.round(x), py = Math.round(y), accent = ItemESP.color(stack);
            draws.add(() -> {
                UI.outlineRound(ctx, px, py, w, h, h / 2, Theme.withAlpha(accent, 0x55), Theme.surface(0xD0));
                if (UI.alpha >= 0.5f) { // items cannot be faded
                    var m = ctx.getMatrices();
                    m.pushMatrix();
                    m.translate(px + 7, py + 3);
                    m.scale(icon / 16f, icon / 16f);
                    ctx.drawItem(stack, 0, 0);
                    m.popMatrix();
                }
                float cx = UI.textCentered(ctx, name, px + 8 + icon + 6, py, h, size, 0xFFF0F0F0, false);
                if (!extra.isEmpty()) UI.textCentered(ctx, extra, cx + 6, py, h, size, accent, true);
            });
        }
        for (int k = draws.size() - 1; k >= 0; k--) draws.get(k).run(); // far first, so near labels sit on top
    }

    private static final class ItemGroup {
        final net.minecraft.entity.ItemEntity lead;
        final Vec3d at;
        int count, others;
        ItemGroup(net.minecraft.entity.ItemEntity lead, Vec3d at, int count) { this.lead = lead; this.at = at; this.count = count; }
    }

    private static void stashLabels(DrawContext ctx, StashFinder sf) {
        for (StashFinder.Stash st : sf.stashes().values()) {
            var b = st.bounds();
            float[] s = design(new Vec3d((b.minX + b.maxX) / 2, b.maxY + 0.6, (b.minZ + b.maxZ) / 2));
            if (s == null) continue;
            pill(ctx, "Stash  " + st.count() + " containers", s[0], s[1], 14f, 0xFFFFB13B);
        }
    }

    /**
     * HiddenESP labels: newest first, one per kind of thing in any 3-block area, nudged up so they never overlap.
     * "chest opened ×3 · 24m · 5s"
     */
    private static void hiddenLabels(DrawContext ctx, MinecraftClient mc, HiddenESP hx) {
        long now = System.currentTimeMillis(), life = hx.life();
        List<HiddenESP.Find> list = new ArrayList<>(hx.finds());
        list.sort((a, b) -> Long.compare(b.last, a.last));
        List<HiddenESP.Find> placed = new ArrayList<>();
        List<float[]> rects = new ArrayList<>();
        Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
        for (HiddenESP.Find f : list) {
            if (placed.size() >= 14) break;
            float k = f.fade(now, life);
            if (k <= 0.02f) continue;
            boolean near = false;
            for (HiddenESP.Find o : placed) if (o.kind == f.kind && o.point.squaredDistanceTo(f.point) < 9) { near = true; break; }
            if (near) continue;
            Vec3d at = f.area != null ? new Vec3d(f.point.x, f.area.maxY + 0.45, f.point.z)
                    : f.onBlock() ? f.pos.toCenterPos().add(0, 0.95, 0) : f.point.add(0, 0.85, 0);
            float[] s = design(at);
            if (s == null) continue;
            long age = (now - f.last) / 1000;
            String text = f.what + (f.progress >= 0 && now - f.last < 1500 ? " " + (f.progress + 1) * 10 + "%" : "")
                    + (f.count > 1 ? " ×" + f.count : "") + "  ·  " + Math.round(cam.distanceTo(at)) + "m" + (age >= 1 ? "  ·  " + age + "s" : "");
            float size = 13f;
            float w = UI.textWidth(text, size, false) + 30, h = size + 12;
            float x = s[0], y = s[1];
            for (int tries = 0; tries < 8; tries++) {
                boolean hit = false;
                for (float[] r : rects) if (Math.abs(r[0] - x) < (r[2] + w) / 2 && Math.abs(r[1] - y) < h + 2) { hit = true; break; }
                if (!hit) break;
                y -= h + 4;
            }
            rects.add(new float[]{x, y, w});
            placed.add(f);
            float prev = UI.alpha;
            UI.alpha = prev * k;
            pill(ctx, text, x, y, size, f.kind.color);
            UI.alpha = prev;
        }
    }

    /** Small rounded label centred on (x, y) with a coloured dot. */
    private static void pill(DrawContext ctx, String text, float x, float y, float size, int accent) {
        float tw = UI.textWidth(text, size, false);
        int h = Math.round(size + 12), w = Math.round(tw + 30);
        int px = Math.round(x - w / 2f), py = Math.round(y - h / 2f);
        UI.outlineRound(ctx, px, py, w, h, h / 2, Theme.withAlpha(accent, 0x55), Theme.surface(0xD0));
        UI.circle(ctx, px + 12, py + h / 2, 3, accent);
        UI.textCentered(ctx, text, px + 21, py, h, size, 0xFFF0F0F0, false);
    }

    // ---------------------------------------------------------------- hitmarker
    private static void hitmarker(DrawContext ctx) {
        long now = System.currentTimeMillis();
        // a kill gets a bigger, red marker that lingers a little longer, with a ring bursting out of it
        boolean kill = now - Effects.lastKillTime < 520 && Effects.lastKillTime >= Effects.lastHitTime - 50;
        long dt = now - (kill ? Effects.lastKillTime : Effects.lastHitTime);
        long life = kill ? 520 : 320;
        if (dt > life) return;
        float t = dt / (float) life;
        float fade = 1 - t * t * t;
        int cx = UI.width / 2, cy = UI.height / 2;
        int col = kill ? 0xFFFF4D57 : Theme.LIGHT;
        float pop = kill ? 1.35f : 1f;
        float inner = (6 + 7 * UI.easeOutCubic(t)) * pop, len = (10 - 2 * t) * pop;
        float prev = UI.alpha;
        UI.alpha = prev * fade;
        UI.shadow(ctx, cx - 18, cy - 18, 36, 36, 18, 14, Theme.withAlpha(kill ? col : Theme.MID, 0x60));
        if (kill) {
            // a ring of dots bursting outwards
            float r = 10 + 24 * UI.easeOutCubic(t);
            UI.alpha = prev * fade * (1 - t);
            for (int i = 0; i < 16; i++) {
                double a = Math.PI * 2 * i / 16 + t * 0.6;
                UI.circle(ctx, Math.round(cx + (float) Math.cos(a) * r), Math.round(cy + (float) Math.sin(a) * r), 2, col);
            }
            UI.alpha = prev * fade;
        }
        var m = ctx.getMatrices();
        for (int i = 0; i < 4; i++) {
            m.pushMatrix();
            m.translate(cx, cy);
            m.rotate((float) Math.toRadians(45 + 90 * i));
            UI.round(ctx, Math.round(inner), -2, Math.round(len), 4, 2, col);
            m.popMatrix();
        }
        UI.alpha = prev;
    }
}
