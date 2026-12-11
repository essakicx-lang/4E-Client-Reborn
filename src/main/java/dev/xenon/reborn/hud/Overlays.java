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
        // nearest last, so the closest label is drawn on top; cap the count so piles of drops stay readable
        items.sort((a, b) -> Double.compare(b.squaredDistanceTo(mc.player), a.squaredDistanceTo(mc.player)));
        int from = Math.max(0, items.size() - 40);
        for (int i = from; i < items.size(); i++) {
            var it = items.get(i);
            float[] s = design(it.getLerpedPos(td).add(0, it.getHeight() + 0.35 + ItemESP.bob(it, td), 0));
            if (s == null) continue;
            var stack = it.getStack();
            String label = stack.getName().getString() + (stack.getCount() > 1 ? "  x" + stack.getCount() : "");
            float size = Math.max(11f, Math.min(15f, 15f * 6f / Math.max(6f, s[2])));
            pill(ctx, label, s[0], s[1], size, ItemESP.color(stack));
        }
    }

    /** Small rounded label centred on (x, y) with a coloured dot. */
    private static void pill(DrawContext ctx, String text, float x, float y, float size, int accent) {
        float tw = UI.textWidth(text, size, false);
        int h = Math.round(size + 12), w = Math.round(tw + 30);
        int px = Math.round(x - w / 2f), py = Math.round(y - h / 2f);
        UI.round(ctx, px, py, w, h, h / 2, 0xC8101115);
        UI.circle(ctx, px + 12, py + h / 2, 3, accent);
        UI.textCentered(ctx, text, px + 21, py, h, size, 0xFFF0F0F0, false);
    }

    // ---------------------------------------------------------------- hitmarker
    private static void hitmarker(DrawContext ctx) {
        long dt = System.currentTimeMillis() - Effects.lastHitTime;
        if (dt > 320) return;
        float t = dt / 320f;
        float fade = 1 - t * t * t;
        int cx = UI.width / 2, cy = UI.height / 2;
        float inner = 6 + 7 * UI.easeOutCubic(t), len = 10 - 2 * t;
        float prev = UI.alpha;
        UI.alpha = prev * fade;
        UI.shadow(ctx, cx - 18, cy - 18, 36, 36, 18, 14, Theme.withAlpha(Theme.MID, 0x60));
        var m = ctx.getMatrices();
        for (int i = 0; i < 4; i++) {
            m.pushMatrix();
            m.translate(cx, cy);
            m.rotate((float) Math.toRadians(45 + 90 * i));
            UI.round(ctx, Math.round(inner), -2, Math.round(len), 4, 2, Theme.LIGHT);
            m.popMatrix();
        }
        UI.alpha = prev;
    }
}
