package dev.xenon.reborn.hud;

import dev.xenon.reborn.XenonClient;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.*;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.UI;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class XenonHud {
    private XenonHud() {}

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final ItemStack TOTEM = new ItemStack(Items.TOTEM_OF_UNDYING);
    private static final int H = 38, GAP = 14;

    /** One segment of the top info bar. */
    private record Segment(String icon, String value, String unit, boolean item) {}

    public static void render(DrawContext ctx, RenderTickCounter tick) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden) return;
        ModuleManager.get(ClickGui.class).syncTheme();
        Hud hud = ModuleManager.get(Hud.class);
        UI.safe(ctx, "ambience tint", () -> Ambience.renderTint(ctx));

        // world-anchored labels (items, stashes, damage numbers) go first, so HUD panels always sit on top of them
        UI.safe(ctx, "world labels", () -> {
            UI.begin(ctx, 1f);
            Overlays.render(ctx, mc);
            UI.end(ctx);
        });
        UI.safe(ctx, "HUD", () -> {
            UI.begin(ctx, hud.scale.get().floatValue());
            // the dropdown menu's search bar sits where the info bar is: fade the bar out while the menu is open
            float bar = UI.anim(INFO_BAR_KEY, mc.currentScreen instanceof dev.xenon.reborn.gui.ClickGuiScreen ? 0f : 1f, 14f);
            if (hud.isEnabled() && bar > 0.01f) {
                float prev = UI.alpha;
                UI.alpha = prev * bar;
                infoBar(ctx, mc, hud);
                UI.alpha = prev;
            }
            if (ModuleManager.get(AdminList.class).isEnabled()) { adminList(ctx, hud); staffWarning(ctx); }
            if (ModuleManager.get(ArrayListModule.class).isEnabled()) arrayList(ctx);
            if (ModuleManager.get(TargetHud.class).isEnabled()) targetHud(ctx, mc);
            // bottom corners: keystrokes lowest, effects stacked above them on the same side
            int left = UI.height - 14, right = UI.height - 14;
            Keystrokes ks = ModuleManager.get(Keystrokes.class);
            if (ks.isEnabled()) {
                boolean r = ks.side.is("Right");
                int top = keystrokes(ctx, mc, ks, r, r ? right : left);
                if (r) right = top - 12; else left = top - 12;
            }
            PotionHud ph = ModuleManager.get(PotionHud.class);
            if (ph.isEnabled()) { boolean r = ph.side.is("Right"); potions(ctx, mc, r, r ? right : left); }
            UI.end(ctx);
        });
        // toasts use the menu scale so they match the ClickGUI
        UI.safe(ctx, "toasts", () -> {
            UI.begin(ctx, ModuleManager.get(ClickGui.class).scale.get().floatValue());
            Toasts.render(ctx);
            UI.end(ctx);
        });
    }

    private static final Object INFO_BAR_KEY = new Object();

    private static void infoBar(DrawContext ctx, MinecraftClient mc, Hud hud) {
        boolean streamer = ModuleManager.get(StreamerMode.class).isEnabled();
        List<Segment> segs = new ArrayList<>();
        if (hud.fps.get()) segs.add(new Segment("fps", String.valueOf(mc.getCurrentFps()), " fps", false));
        if (hud.ping.get()) {
            PlayerListEntry e = mc.getNetworkHandler() == null ? null : mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
            segs.add(new Segment("ping", String.valueOf(e == null ? 0 : e.getLatency()), " ms", false));
        }
        if (hud.server.get()) {
            String srv = mc.getCurrentServerEntry() == null ? "Singleplayer" : streamer ? "Hidden" : mc.getCurrentServerEntry().address;
            segs.add(new Segment("server", srv, "", false));
        }
        if (hud.coords.get()) {
            String c = streamer ? "Hidden" : String.format(java.util.Locale.ROOT, "%d  %d  %d", mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ());
            segs.add(new Segment("coords", c, "", false));
        }
        Speedometer sp = ModuleManager.get(Speedometer.class);
        if (sp.isEnabled()) { String[] r = sp.reading(); segs.add(new Segment("speed", r[0], r[1], false)); }
        SessionTimer st = ModuleManager.get(SessionTimer.class);
        if (st.isEnabled()) segs.add(new Segment("clock", st.elapsed(), " session", false));
        if (hud.totems.get()) {
            int totems = 0;
            for (int s = 0; s < mc.player.getInventory().size(); s++) {
                ItemStack stack = mc.player.getInventory().getStack(s);
                if (stack.isOf(Items.TOTEM_OF_UNDYING)) totems += stack.getCount();
            }
            segs.add(new Segment("totem", String.valueOf(totems), totems == 1 ? " totem" : " totems", true));
        }
        if (hud.time.get()) segs.add(new Segment("clock", LocalTime.now().format(CLOCK), "", false));

        // measure
        float w = 12;
        if (hud.watermark.get()) w += 34 + 8 + UI.textWidth("Client", 18, true) + GAP;
        for (Segment s : segs) w += 1 + GAP + 18 + 6 + UI.textWidth(s.value, 16, false) + UI.textWidth(s.unit, 14, false) + GAP;
        if (!hud.watermark.get() && !segs.isEmpty()) w -= 1 + GAP;
        int x = 14, y = 14, width = (int) w;

        UI.round(ctx, x - 1, y + 2, width + 2, H + 2, H / 2 + 1, 0x30000000);
        UI.outlineRound(ctx, x, y, width, H, H / 2, Theme.PANEL_BORDER, Theme.surface(0xD9));

        float cx = x + 12;
        boolean first = true;
        if (hud.watermark.get()) {
            dev.xenon.reborn.util.Logo.draw(ctx, (int) cx, y + 9, 35, 20.1f);
            cx += 34 + 8;
            cx = UI.textCentered(ctx, "Client", cx, y, H, 18, 0xFFFFFFFF, true) + GAP;
            first = false;
        }
        for (Segment s : segs) {
            if (!first) { UI.rect(ctx, (int) cx, y + 11, 1, H - 22, 0x2EFFFFFF); cx += 1 + GAP; }
            first = false;
            if (s.item) {
                if (UI.alpha >= 0.5f) { // items cannot be faded, so the icon steps out halfway through a fade
                    ctx.getMatrices().pushMatrix();
                    ctx.getMatrices().translate(cx - 1, y + 9);
                    ctx.getMatrices().scale(1.25f, 1.25f);
                    ctx.drawItem(TOTEM, 0, 0);
                    ctx.getMatrices().popMatrix();
                }
            } else {
                UI.icon(ctx, s.icon, (int) cx, y + 11, 17, Theme.MID);
            }
            cx += 18 + 6;
            cx = UI.textCentered(ctx, s.value, cx, y, H, 16, 0xFFF2F2F2, false);
            if (!s.unit.isEmpty()) cx = UI.textCentered(ctx, s.unit, cx, y + 1, H, 14, Theme.SUB, false);
            cx += GAP;
        }
    }

    // ------------------------------------------------------------------ keystrokes

    private static final java.util.ArrayDeque<Long> LMB = new java.util.ArrayDeque<>(), RMB = new java.util.ArrayDeque<>();
    private static boolean lmbDown, rmbDown;

    /** Clicks in the last second; {@code down} is the button now, so each press counts once. */
    private static int cps(java.util.ArrayDeque<Long> q, boolean down, boolean was, long now) {
        if (down && !was) q.addLast(now);
        while (!q.isEmpty() && now - q.peekFirst() > 1000) q.pollFirst();
        return q.size();
    }

    /** Draws the keys with their bottom edge at {@code bottom}; returns their top. */
    private static int keystrokes(DrawContext ctx, MinecraftClient mc, Keystrokes ks, boolean right, int bottom) {
        long now = System.currentTimeMillis();
        boolean l = mc.options.attackKey.isPressed(), r = mc.options.useKey.isPressed();
        int lc = cps(LMB, l, lmbDown, now), rc = cps(RMB, r, rmbDown, now);
        lmbDown = l; rmbDown = r;
        int k = 40, g = 5, w = k * 3 + g * 2;
        int h = k * 2 + g + (ks.mouse.get() ? g + 34 : 0) + (ks.space.get() ? g + 22 : 0);
        int x = right ? UI.width - 14 - w : 14, y = bottom - h;
        int cy = y;
        key(ctx, mc.options.forwardKey, x + k + g, cy, k, k, null);
        cy += k + g;
        key(ctx, mc.options.leftKey, x, cy, k, k, null);
        key(ctx, mc.options.backKey, x + k + g, cy, k, k, null);
        key(ctx, mc.options.rightKey, x + (k + g) * 2, cy, k, k, null);
        cy += k;
        if (ks.mouse.get()) {
            cy += g;
            int mw = (w - g) / 2;
            key(ctx, mc.options.attackKey, x, cy, mw, 34, ks.cps.get() ? lc + " CPS" : null);
            key(ctx, mc.options.useKey, x + mw + g, cy, w - mw - g, 34, ks.cps.get() ? rc + " CPS" : null);
            cy += 34;
        }
        if (ks.space.get()) {
            cy += g;
            key(ctx, mc.options.jumpKey, x, cy, w, 22, "");
        }
        return y;
    }

    /** One key: lights up in the theme colours while held. {@code sub} = a second line, or "" for the space bar's bar. */
    private static void key(DrawContext ctx, net.minecraft.client.option.KeyBinding kb, int x, int y, int w, int h, String sub) {
        float p = UI.anim(kb, kb.isPressed() ? 1f : 0f, 22f);
        UI.outlineRound(ctx, x, y, w, h, 9, Theme.PANEL_BORDER, Theme.surface(0xC8));
        if (p > 0.01f) {
            float prev = UI.alpha;
            UI.alpha = prev * p;
            int in = Math.round((1 - p) * 4); // the light grows out from the middle as you press
            UI.roundGradient(ctx, x + in, y + in, w - in * 2, h - in * 2, 9, Theme.LIGHT, Theme.DEEP);
            UI.alpha = prev;
        }
        int col = UI.lerpColor(0xFFE6E6E6, Theme.ON_ACCENT, p);
        if ("".equals(sub)) { UI.round(ctx, x + w / 2 - 18, y + h / 2 - 2, 36, 4, 2, col); return; }
        String name = keyLabel(kb);
        if (sub == null) {
            UI.textCentered(ctx, name, x + w / 2f - UI.textWidth(name, 15, true) / 2, y, h, 15, col, true);
        } else {
            UI.textCentered(ctx, name, x + w / 2f - UI.textWidth(name, 13, true) / 2, y + 2, h / 2f + 2, 13, col, true);
            UI.textCentered(ctx, sub, x + w / 2f - UI.textWidth(sub, 10.5f, false) / 2, y + h / 2f - 3, h / 2f, 10.5f, UI.lerpColor(Theme.SUB, Theme.ON_ACCENT, p), false);
        }
    }

    private static String keyLabel(net.minecraft.client.option.KeyBinding kb) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (kb == mc.options.attackKey) return "LMB";
        if (kb == mc.options.useKey) return "RMB";
        String s = kb.getBoundKeyLocalizedText().getString();
        return s.length() > 4 ? s.substring(0, 3) : s.toUpperCase(java.util.Locale.ROOT);
    }

    // ------------------------------------------------------------------ effects

    /** Longest time seen for each effect, so its bar can run down. */
    private static final java.util.Map<Object, Integer> EFFECT_MAX = new java.util.HashMap<>();

    private static void potions(DrawContext ctx, MinecraftClient mc, boolean right, int bottom) {
        List<net.minecraft.entity.effect.StatusEffectInstance> list = new ArrayList<>(mc.player.getStatusEffects());
        list.removeIf(e -> !e.shouldShowIcon());
        if (list.isEmpty()) { EFFECT_MAX.clear(); return; }
        list.sort((a, b) -> a.isInfinite() != b.isInfinite() ? (a.isInfinite() ? -1 : 1) : Integer.compare(b.getDuration(), a.getDuration()));
        java.util.Set<Object> seen = new java.util.HashSet<>();
        int w = 216, rowH = 38, pad = 6, h = pad * 2 + list.size() * rowH;
        int x = right ? UI.width - 14 - w : 14, y = bottom - h;
        UI.shadow(ctx, x, y + 5, w, h, 14, 18, 0x60000000);
        UI.outlineRound(ctx, x, y, w, h, 14, Theme.PANEL_BORDER, Theme.surface(0xD9));
        int ry = y + pad;
        long now = System.currentTimeMillis();
        for (var e : list) {
            var type = e.getEffectType();
            seen.add(type);
            int max = EFFECT_MAX.merge(type, e.getDuration(), Math::max);
            int tint = Theme.lerp(0xFF000000 | type.value().getColor(), 0xFFFFFFFF, 0.25f);
            ctx.drawGuiTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, net.minecraft.client.gui.hud.InGameHud.getEffectTexture(type),
                    x + 12, ry + 9, 18, 18, UI.a(0xFFFFFFFF));
            int lvl = e.getAmplifier() + 1;
            String name = type.value().getName().getString() + (lvl > 1 ? " " + roman(lvl) : "");
            String time = e.isInfinite() ? "Infinite" : clock(e.getDuration());
            float tw = UI.textWidth(time, 12.5f, false);
            float room = w - 40 - 14 - tw - 10;
            String shown = name;
            while (shown.length() > 3 && UI.textWidth(shown, 13.5f, true) > room) shown = shown.substring(0, shown.length() - 1);
            if (!shown.equals(name)) shown = shown.stripTrailing() + "...";
            UI.textCentered(ctx, shown, x + 38, ry, rowH - 6, 13.5f, 0xFFF2F2F2, true);
            // under ten seconds the time pulses, so you notice it running out
            boolean low = !e.isInfinite() && e.getDuration() < 200;
            int tc = low ? Theme.lerp(0xFFFF8A90, Theme.SUB, (float) (0.5 + 0.5 * Math.sin(now / 160.0))) : Theme.SUB;
            UI.textCentered(ctx, time, x + w - 14 - tw, ry, rowH - 6, 12.5f, tc, false);
            float frac = e.isInfinite() || max <= 0 ? 1f : Math.min(1f, e.getDuration() / (float) max);
            int bw = w - 38 - 14;
            UI.round(ctx, x + 38, ry + rowH - 10, bw, 3, 1, 0x22FFFFFF);
            UI.round(ctx, x + 38, ry + rowH - 10, Math.max(3, Math.round(bw * UI.anim(type, frac, 10f))), 3, 1, tint);
            ry += rowH;
        }
        EFFECT_MAX.keySet().retainAll(seen);
    }

    private static String clock(int ticks) {
        int s = ticks / 20;
        return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private static String roman(int n) {
        String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return n > 0 && n < r.length ? r[n] : String.valueOf(n);
    }

    /** Per-module ArrayList state: [0] = show animation 0..1, [1] = current y. */
    private static final java.util.Map<Module, float[]> AL = new java.util.HashMap<>();

    private static String alLabel(Module m) { return m.getSuffix() == null ? m.getName() : m.getName() + " " + m.getSuffix(); }

    private static void arrayList(DrawContext ctx) {
        ArrayListModule al = ModuleManager.get(ArrayListModule.class);
        List<Module> list = new ArrayList<>();
        for (Module m : ModuleManager.all()) {
            boolean on = m.isEnabled() && m.isVisible();
            if (on || AL.containsKey(m)) list.add(m);
        }
        if (al.sort.is("Length")) list.sort(Comparator.comparingDouble((Module m) -> -UI.textWidth(alLabel(m), 15, false)));
        else list.sort(Comparator.comparing(Module::getName));
        double time = System.nanoTime() / 1e9;
        float target = 14;
        int idx = 0;
        for (Module m : list) {
            boolean on = m.isEnabled() && m.isVisible();
            final float ty = target;
            float[] st = AL.computeIfAbsent(m, k -> new float[]{0f, ty});
            st[0] = UI.smooth(st[0], on ? 1f : 0f, on ? 11f : 15f);
            st[1] = UI.smooth(st[1], target, 16f);
            if (!on && st[0] <= 0.01f) { AL.remove(m); continue; }
            float e = UI.easeOutCubic(st[0]);
            String suffix = m.getSuffix();
            int w = (int) (UI.textWidth(m.getName(), 15, false) + (suffix == null ? 0 : UI.textWidth(" " + suffix, 15, false))) + 24;
            int x = UI.width - 14 - w + Math.round((1 - e) * (w + 30));
            int y = Math.round(st[1]);
            // accent colour drifts down the list like a slow wave through the theme gradient
            float wave = (float) (0.5 + 0.5 * Math.sin(time * 2.2 - idx * 0.55));
            int accent = Theme.lerp(Theme.LIGHT, Theme.DEEP, wave);
            float prev = UI.alpha;
            UI.alpha = prev * e;
            UI.shadow(ctx, x, y + 3, w, 26, 8, 10, 0x55000000);
            UI.round(ctx, x, y, w, 26, 8, Theme.surface(0xD9));
            UI.roundGradient(ctx, x, y, w, 26, 8, Theme.withAlpha(accent, 0x14), 0x00000000);
            UI.shadow(ctx, x + w - 6, y + 5, 4, 16, 2, 6, Theme.withAlpha(accent, 0x70));
            UI.round(ctx, x + w - 6, y + 6, 3, 14, 1, accent);
            float end = UI.textCentered(ctx, m.getName(), x + 10, y, 26, 15, 0xFFF0F0F0, false);
            if (suffix != null) UI.textCentered(ctx, " " + suffix, end, y, 26, 15, Theme.SUB, false);
            UI.alpha = prev;
            // the gap a module leaves closes smoothly as it slides out
            target += 30 * (on ? 1f : e);
            idx++;
        }
    }

    // AdminList: per-row fade (keyed by name + online, so a status change fades in again) and the card's height
    private static final java.util.Map<String, Float> STAFF_FADE = new java.util.HashMap<>();
    private static float staffH = -1;

    /** Warn On Screen: a banner that drops in at the top when staff join or go into spectator. */
    private static void staffWarning(DrawContext ctx) {
        AdminList al = ModuleManager.get(AdminList.class);
        AdminList.Change ch = al.latest();
        if (!al.warnOnScreen.get() || ch == null || !ch.danger()) return;
        long age = System.currentTimeMillis() - ch.time();
        if (age > 4500) return;
        float in = UI.easeOutBack(Math.min(1f, age / 350f)), out = Math.min(1f, (4500 - age) / 400f);
        String title = "Staff " + (ch.what().equals("joined") ? "joined" : "in spectator");
        String sub = ch.name() + "  \u00b7  " + ch.rank();
        float tw = Math.max(UI.textWidth(title, 16, true), UI.textWidth(sub, 13, false));
        int w = Math.round(tw + 86), h = 56, x = UI.width / 2 - w / 2;
        int y = Math.round(-h + (h + 64) * in);
        float prev = UI.alpha;
        UI.alpha = prev * out;
        int hot = 0xFFFF4D57;
        UI.shadow(ctx, x, y + 6, w, h, 16, 22, 0x80000000);
        UI.shadow(ctx, x, y, w, h, 16, 18, Theme.withAlpha(hot, Math.round(0x50 * (0.6f + 0.4f * (float) Math.sin(age / 160.0)))));
        UI.outlineRound(ctx, x, y, w, h, 16, Theme.withAlpha(hot, 0x90), Theme.surface(0xF0));
        UI.roundGradient(ctx, x, y, w, h, 16, Theme.withAlpha(hot, 0x22), 0x00000000);
        UI.round(ctx, x + 12, y + 12, 32, 32, 10, Theme.withAlpha(hot, 0x30));
        UI.icon(ctx, "staff", x + 18, y + 18, 20, 0xFFFF7A80);
        UI.text(ctx, title, x + 56, y + 11, 16, 0xFFFFFFFF, true);
        UI.text(ctx, sub, x + 56, y + 31, 13, 0xFFFF9AA0, false);
        UI.alpha = prev;
    }

    /** Staff card under the info bar: who is online first (with their head and rank), then the rest dimmed. */
    private static void adminList(DrawContext ctx, Hud hud) {
        AdminList al = ModuleManager.get(AdminList.class);
        List<AdminList.Staff> rows = new ArrayList<>();
        int online = 0;
        for (AdminList.Staff s : al.rows()) {
            if (s.online()) online++;
            if (s.online() || al.showOffline.get()) rows.add(s);
        }
        int more = Math.max(0, rows.size() - 10);
        if (more > 0) rows = rows.subList(0, 10);
        int w = 236, x = 14, y = hud.isEnabled() ? 14 + H + 12 : 14, head = 40, rowH = 28;
        long nowMs = System.currentTimeMillis();
        AdminList.Change ch = al.latest();
        boolean footer = ch != null && nowMs - ch.time() < 10 * 60_000;
        float target = head + 6 + (rows.isEmpty() ? 30 : rows.size() * rowH + (more > 0 ? 20 : 0)) + 6 + (footer ? 26 : 0);
        staffH = staffH < 0 ? target : UI.smooth(staffH, target, 14f);
        int h = Math.round(staffH);

        UI.shadow(ctx, x, y + 5, w, h, 14, 18, 0x60000000);
        UI.outlineRound(ctx, x, y, w, h, 14, Theme.PANEL_BORDER, Theme.surface(0xD9));
        UI.roundGradient(ctx, x, y, w, Math.min(h, 60), 14, Theme.withAlpha(Theme.MID, 0x16), 0x00000000);
        UI.icon(ctx, "staff", x + 14, y + 11, 18, Theme.MID);
        UI.textCentered(ctx, "Staff", x + 40, y, head, 16, 0xFFFFFFFF, true);
        String cnt = online == 0 ? "None online" : online + " online";
        int hot = 0xFFFF4D57;
        int cw = Math.round(UI.textWidth(cnt, 11.5f, true) + 18);
        int cx = x + w - 12 - cw;
        UI.round(ctx, cx, y + 11, cw, 19, 9, online > 0 ? Theme.withAlpha(hot, 0x2E) : Theme.surface(0xFF, 0.06f));
        if (online > 0) UI.circle(ctx, cx + 9, y + 20, 3, hot);
        UI.textCentered(ctx, cnt, cx + (online > 0 ? 15 : 9), y + 11, 19, 11.5f, online > 0 ? 0xFFFF8A90 : Theme.SUB, true);
        UI.rect(ctx, x + 14, y + head, w - 28, 1, 0x16FFFFFF);

        int ry = y + head + 6;
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (rows.isEmpty()) {
            String msg = al.rows().isEmpty() && al.listed().isEmpty() ? "Add staff:  .admin add <name>" : "No staff online";
            if (ry + 26 <= y + h) UI.textCentered(ctx, msg, x + 16, ry, 26, 12.5f, Theme.SUB, false);
        }
        for (AdminList.Staff s : rows) {
            if (ry + rowH > y + h + 2) break; // the card is still growing
            String key = s.name() + (s.online() ? "+" : "-");
            seen.add(key);
            float fade = STAFF_FADE.merge(key, 0f, (o, n) -> o);
            fade = UI.smooth(fade, 1f, 9f);
            STAFF_FADE.put(key, fade);
            float prev = UI.alpha;
            // someone who just joined, left or went into spectator pulses for a few seconds
            long since = nowMs - al.changedAt(s.name());
            if (since < 3000) {
                float pulse = (float) (0.5 + 0.5 * Math.sin(since / 1000.0 * Math.PI * 3)) * (1 - since / 3000f);
                UI.alpha = prev * fade;
                UI.round(ctx, x + 6, ry + 1, w - 12, rowH - 2, 8, Theme.withAlpha(s.online() ? 0xFFFF4D57 : 0xFF8B8C94, Math.round(0x40 * pulse)));
            }
            UI.alpha = prev * fade * (s.online() ? 1f : 0.62f);
            int fx = x + 14, fy = ry + 5, fs = 18;
            if (s.online()) {
                net.minecraft.client.gui.PlayerSkinDrawer.draw(ctx, s.entry().getSkinTextures(), fx, fy, fs, UI.a(0xFFFFFFFF));
            } else {
                UI.round(ctx, fx, fy, fs, fs, 5, Theme.surface(0xFF, 0.16f));
                String ini = s.name().replaceAll("^[.*]", "").substring(0, 1).toUpperCase(java.util.Locale.ROOT);
                UI.textCentered(ctx, ini, fx + fs / 2f - UI.textWidth(ini, 11, true) / 2f, fy, fs, 11, 0xFFB8B9C2, true);
            }
            // status dot on the corner of the head
            UI.circle(ctx, fx + fs, fy + fs, 5, Theme.surface(0xFF));
            UI.circle(ctx, fx + fs, fy + fs, 3, s.online() ? (s.spectator() ? 0xFFFFC94D : 0xFF3BE07A) : 0xFF6A6B73);
            float nx = UI.textCentered(ctx, s.name(), fx + fs + 12, ry, rowH, 13.5f, s.online() ? 0xFFF2F2F2 : Theme.SUB, false);
            if (s.spectator()) UI.textCentered(ctx, " spec", nx, ry + 1, rowH, 10.5f, 0xFFFFC94D, false);
            int rc = s.online() ? AdminList.rankColor(s.rank()) : 0xFF8B8C94;
            int tw = Math.round(UI.textWidth(s.rank(), 10.5f, true) + 14);
            int tx = x + w - 14 - tw;
            UI.round(ctx, tx, ry + 6, tw, 16, 8, Theme.withAlpha(rc, 0x2E));
            UI.textCentered(ctx, s.rank(), tx + 7, ry + 6, 16, 10.5f, Theme.lerp(rc, 0xFFFFFFFF, 0.3f), true);
            UI.alpha = prev;
            ry += rowH;
        }
        if (more > 0 && ry + 20 <= y + h + 2) { UI.textCentered(ctx, "+" + more + " more", x + 16, ry, 18, 11.5f, Theme.SUB, false); ry += 20; }
        if (footer && y + h - 26 >= ry - 2) { // the latest change, at the bottom of the card
            int fy = y + h - 30;
            UI.rect(ctx, x + 14, fy, w - 28, 1, 0x12FFFFFF);
            UI.circle(ctx, x + 18, fy + 14, 3, ch.danger() ? 0xFFFF4D57 : 0xFF8B8C94);
            long ago = (nowMs - ch.time()) / 1000;
            String when = ago < 5 ? "just now" : ago < 60 ? ago + "s ago" : (ago / 60) + "m ago";
            String what = switch (ch.what()) { case "went into spectator" -> "in spectator"; case "left spectator" -> "out of spectator"; default -> ch.what(); };
            String tail = " " + what + "  \u00b7  " + when;
            float room = w - 27 - 14;
            if (UI.textWidth(ch.name(), 11.5f, true) + UI.textWidth(tail, 11.5f, false) > room) tail = " " + what; // drop the time first
            String nm = ch.name();
            float tw = UI.textWidth(tail, 11.5f, false);
            if (UI.textWidth(nm, 11.5f, true) + tw > room) { // only shorten a name that really doesn't fit
                while (nm.length() > 3 && UI.textWidth(nm + "...", 11.5f, true) + tw > room) nm = nm.substring(0, nm.length() - 1);
                nm += "...";
            }
            float ex = UI.textCentered(ctx, nm, x + 27, fy + 2, 24, 11.5f, 0xFFE6E6EA, true);
            UI.textCentered(ctx, tail, ex, fy + 2, 24, 11.5f, Theme.SUB, false);
        }
        STAFF_FADE.keySet().retainAll(seen);
    }

    // TargetHUD state: last target is kept for a moment so the card fades out instead of vanishing
    private static LivingEntity thTarget;
    private static float thAnim, thHp, thTrail;
    private static final java.util.Map<net.minecraft.entity.EntityType<?>, net.minecraft.item.ItemStack> EGGS = new java.util.HashMap<>();
    private static long thSeen;

    private static void targetHud(DrawContext ctx, MinecraftClient mc) {
        TargetHud cfg = ModuleManager.get(TargetHud.class);
        long now = System.currentTimeMillis();
        LivingEntity cur = mc.targetedEntity instanceof LivingEntity t && t.isAlive() && mc.player.distanceTo(t) <= cfg.range.get() ? t : null;
        if (cur != null) {
            if (cur != thTarget) { thTarget = cur; thHp = thTrail = frac(cur); }
            thSeen = now;
        }
        boolean show = thTarget != null && now - thSeen < 700;
        thAnim = UI.smooth(thAnim, show ? 1f : 0f, show ? 12f : 10f);
        if (thTarget == null || thAnim < 0.01f) { if (!show) thTarget = null; return; }
        LivingEntity t = thTarget;
        float f = frac(t);
        thHp = UI.smooth(thHp, f, 14f);
        thTrail = thTrail < thHp ? thHp : UI.smooth(thTrail, thHp, 3f);

        int w = 250, h = 74, x = UI.width / 2 + 30, y = UI.height / 2 + 24;
        float e = UI.easeOutBack(thAnim);
        var mat = ctx.getMatrices();
        mat.pushMatrix();
        mat.translate(x + w / 2f, y + h / 2f);
        mat.scale(0.88f + 0.12f * e, 0.88f + 0.12f * e);
        mat.translate(-(x + w / 2f), -(y + h / 2f));
        float prev = UI.alpha;
        UI.alpha = prev * Math.min(1f, thAnim);

        UI.shadow(ctx, x, y + 6, w, h, 14, 22, 0x70000000);
        UI.outlineRound(ctx, x, y, w, h, 14, Theme.PANEL_BORDER, Theme.surface(0xE6));
        UI.roundGradient(ctx, x, y, w, h, 14, Theme.withAlpha(Theme.MID, 0x14), 0x00000000);
        // portrait: player face, or a theme tile with the mob's initial
        int px = x + 12, py = y + 12, ps = 50;
        if (t instanceof net.minecraft.client.network.AbstractClientPlayerEntity pl) {
            UI.round(ctx, px - 2, py - 2, ps + 4, ps + 4, 10, Theme.withAlpha(Theme.MID, 0x55));
            float hurt = Math.min(1f, t.hurtTime / 10f);
            int tint = Theme.lerp(0xFFFFFFFF, 0xFFFF6060, hurt);
            net.minecraft.client.gui.PlayerSkinDrawer.draw(ctx, pl.getSkin(), px, py, ps, UI.a(tint));
        } else {
            // mobs: their spawn egg (each mob has its own look) on a theme tile, or the initial if there is none
            net.minecraft.item.ItemStack egg = EGGS.computeIfAbsent(t.getType(), ty -> {
                var item = net.minecraft.item.SpawnEggItem.forEntity(ty);
                return item == null ? net.minecraft.item.ItemStack.EMPTY : new net.minecraft.item.ItemStack(item);
            });
            float hurt = Math.min(1f, t.hurtTime / 10f);
            if (egg.isEmpty()) {
                UI.roundGradient(ctx, px, py, ps, ps, 10, Theme.LIGHT, Theme.DEEP);
                String n = t.getName().getString();
                String ini = n.isEmpty() ? "?" : n.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
                UI.textCentered(ctx, ini, px + ps / 2f - UI.textWidth(ini, 22, true) / 2f, py, ps, 22, Theme.ON_ACCENT, true);
            } else {
                UI.round(ctx, px, py, ps, ps, 10, Theme.lerp(Theme.surface(0xFF, 0.05f), 0xFF5A1E24, hurt));
                UI.roundGradient(ctx, px, py, ps, ps, 10, Theme.withAlpha(Theme.LIGHT, 0x40), Theme.withAlpha(Theme.DEEP, 0x18));
                if (UI.alpha >= 0.5f) { // items cannot be faded, so the egg steps out halfway through the fade
                    mat.pushMatrix();
                    mat.translate(px + 7, py + 7);
                    mat.scale(36 / 16f, 36 / 16f);
                    ctx.drawItem(egg, 0, 0);
                    mat.popMatrix();
                }
            }
        }
        int tx = px + ps + 14, right = x + w - 14;
        UI.text(ctx, t.getName().getString(), tx, y + 14, 16, 0xFFFFFFFF, true);
        String dist = String.format(java.util.Locale.ROOT, "%.1fm", mc.player.distanceTo(t));
        UI.text(ctx, dist, right - UI.textWidth(dist, 12.5f, false), y + 16, 12.5f, Theme.SUB, false);
        float hp = t.getHealth() + t.getAbsorptionAmount();
        String hs = String.format(java.util.Locale.ROOT, "%.1f HP", hp);
        UI.text(ctx, hs, tx, y + 35, 13, Theme.MID, true);
        int bw = right - tx, by = y + 54;
        UI.round(ctx, tx, by, bw, 8, 4, 0xFF2C2D33);
        if (thTrail > thHp + 0.002f) UI.round(ctx, tx, by, Math.max(8, Math.round(bw * thTrail)), 8, 4, 0xB0F2F2F2);
        UI.shadow(ctx, tx, by, Math.max(8, Math.round(bw * thHp)), 8, 4, 8, Theme.withAlpha(Theme.MID, 0x50));
        UI.roundGradient(ctx, tx, by, Math.max(8, Math.round(bw * thHp)), 8, 4, Theme.LIGHT, Theme.DEEP);

        UI.alpha = prev;
        mat.popMatrix();
    }

    private static float frac(LivingEntity t) {
        return Math.max(0f, Math.min(1f, t.getHealth() / Math.max(1f, t.getMaxHealth())));
    }
}
