package dev.xenon.reborn.gui;

import dev.xenon.reborn.XenonClient;
import dev.xenon.reborn.config.Config;
import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.ClickGui;
import dev.xenon.reborn.setting.*;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.UI;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * Single-window "panel" ClickGUI: sidebar with categories, Themes and Configs pages, module cards with inline
 * settings. All coordinates are design pixels (see UI). Clickable areas are recorded while drawing and
 * checked on click, so layout and hit-testing can never disagree.
 */
public class PanelGuiScreen extends Screen {
    private static PanelGuiScreen instance;
    public static PanelGuiScreen get() { if (instance == null) instance = new PanelGuiScreen(); return instance; }

    private static final int W = 960, H = 600, SIDE = 214;
    private static final String THEMES = "Themes", CONFIGS = "Configs";

    private String page = Category.COMBAT.name();
    private String search = "", newConfig = "";
    private boolean typingConfig;
    private Module binding;
    private final Set<Module> expanded = new HashSet<>();
    private final Map<Module, Float> expandAnim = new HashMap<>();
    private final Map<Module, Float> anim = new HashMap<>();
    private final Map<Module, Float> hoverAnim = new HashMap<>();
    private float scroll, scrollTarget;
    private int contentHeight, viewHeight;
    private long openedAt, closingAt = -1;
    private NumberSetting sliding;
    private int slideX, slideW;
    private final Set<ColorSetting> openColors = new HashSet<>();
    private final Map<ColorSetting, Float> colorAnim = new HashMap<>();
    private static final int COLOR_OPEN = 130;
    private String hoverTip;
    /** A key that was just used for something else (binding, opening) must not also type its character. */
    private long skipCharsUntil;

    private record Hit(float x, float y, float w, float h, int button, Runnable action) {}
    private final List<Hit> hits = new ArrayList<>();

    private PanelGuiScreen() { super(Text.literal("Love Macros")); }

    private ClickGui gui() { return ModuleManager.get(ClickGui.class); }

    @Override protected void init() { openedAt = System.currentTimeMillis(); closingAt = -1; skipCharsUntil = openedAt + 120; }
    @Override public boolean shouldPause() { return false; }
    @Override public void removed() { Config.save(); }

    @Override public void close() { if (closingAt < 0) closingAt = System.currentTimeMillis(); }

    private float progress() {
        long now = System.currentTimeMillis();
        double open = Math.min(1, (now - openedAt) / 300.0);
        open = 1 - Math.pow(1 - open, 4);
        if (closingAt < 0) return (float) open;
        double c = 1 - Math.min(1, (now - closingAt) / 140.0);
        return (float) Math.min(open, c * c);
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (!gui().dim.get()) return;
        float p = progress();
        ctx.fillGradient(0, 0, width, height, Theme.withAlpha(0, (int) (0x50 * p)), Theme.withAlpha(0, (int) (0x78 * p)));
    }

    private void hit(float x, float y, float w, float h, Runnable action) { hits.add(new Hit(x, y, w, h, -1, action)); }
    private void hit(float x, float y, float w, float h, int button, Runnable action) { hits.add(new Hit(x, y, w, h, button, action)); }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (closingAt >= 0 && System.currentTimeMillis() - closingAt > 150) { closingAt = -1; super.close(); return; }
        gui().syncTheme();
        dev.xenon.reborn.util.Blur.capture();
        super.render(ctx, mouseX, mouseY, delta);
        ctx.createNewRootLayer(); // keep HUD text from drawing over the blurred panels
        UI.safe(ctx, "ClickGUI panel", () -> draw(ctx, mouseX, mouseY));
    }

    private void draw(DrawContext ctx, int mouseX, int mouseY) {
        UI.begin(ctx, gui().scale.get().floatValue());
        int mx = (int) UI.toDesign(mouseX), my = (int) UI.toDesign(mouseY);
        if (sliding != null) slide(mx);
        hits.clear();
        hoverTip = null;

        float p = progress();
        UI.alpha = p;
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(0, Math.round((1 - p) * 30));
        int x = (UI.width - W) / 2, y = Math.max(20, (UI.height - H) / 2);

        // window
        UI.shadow(ctx, x, y + 10, W, H, 18, 36, 0x90000000);
        UI.shadow(ctx, x, y, W, H, 18, 46, Theme.withAlpha(Theme.MID, 0x26));
        dev.xenon.reborn.util.Blur.rounded(ctx, x, y, W, H, 18, gui().blur.get().floatValue());
        UI.outlineRound(ctx, x, y, W, H, 18, Theme.withAlpha(Theme.MID, 0x38), Theme.well(gui().glass()));
        // sidebar: a touch darker than the content side, still see-through
        int side = Theme.withAlpha(0xFF0B0C10, gui().glass(0x5A));
        // rounded on the left only: clip the rounded part short of the square right edge so nothing is drawn twice
        ctx.enableScissor(x, y, x + SIDE - 16, y + H);
        UI.round(ctx, x + 1, y + 1, SIDE, H - 2, 17, side);
        ctx.disableScissor();
        UI.rect(ctx, x + SIDE - 16, y + 1, 17, H - 2, side);
        UI.rect(ctx, x + SIDE, y + 18, 1, H - 36, 0x14FFFFFF);
        sidebar(ctx, x, y, mx, my);
        content(ctx, x + SIDE + 28, y, W - SIDE - 56, mx, my);

        m.popMatrix();
        if (hoverTip != null) {
            int tw = (int) UI.textWidth(hoverTip, 13.5f, false) + 26;
            int tx = (UI.width - tw) / 2, ty = y + H + 16;
            UI.outlineRound(ctx, tx, ty, tw, 30, 8, 0x1FFFFFFF, Theme.surface(0xF0, 0.02f));
            UI.textCentered(ctx, hoverTip, tx + 13, ty, 30, 13.5f, Theme.LABEL, false);
        }
        UI.alpha = 1f;
        UI.end(ctx);
    }

    // ------------------------------------------------------------------ sidebar

    private void sidebar(DrawContext ctx, int x, int y, int mx, int my) {
        UI.shadow(ctx, x + 22, y + 26, 34, 30, 15, 24, Theme.withAlpha(Theme.MID, 0x48));
        dev.xenon.reborn.util.Logo.draw(ctx, x + 22, y + 25, 32 * dev.xenon.reborn.util.Logo.ASPECT, 32);
        UI.text(ctx, "Love Macros", x + 66, y + 22, 18, 0xFFFFFFFF, true);
        String ver = "v" + XenonClient.VERSION;
        UI.round(ctx, x + 66, y + 44, (int) UI.textWidth(ver, 11, true) + 12, 17, 5, Theme.withAlpha(Theme.MID, 0x30));
        UI.textCentered(ctx, ver, x + 72, y + 44, 17, 11, Theme.MID, true);

        int iy = y + 86;
        UI.text(ctx, "MAIN", x + 24, iy, 11, 0xFF6A6C75, true);
        iy += 22;
        for (Category c : Category.values()) { item(ctx, x, iy, c.display, c.icon, c.name(), mx, my); iy += 35; }
        iy += 12;
        UI.text(ctx, "SYSTEM", x + 24, iy, 11, 0xFF6A6C75, true);
        iy += 20;
        item(ctx, x, iy, "Themes", "palette", THEMES, mx, my); iy += 35;
        item(ctx, x, iy, "Configs", "folder", CONFIGS, mx, my);

        // profile
        int py = y + H - 66;
        UI.round(ctx, x + 14, py, SIDE - 28, 50, 12, 0x0FFFFFFF);
        // your Discord name and picture when Discord is running (hidden in StreamerMode), else your Minecraft name
        boolean streamer = dev.xenon.reborn.module.ModuleManager.get(dev.xenon.reborn.module.modules.StreamerMode.class).isEnabled();
        if (!streamer) dev.xenon.reborn.util.DiscordProfile.request();
        var du = streamer ? null : dev.xenon.reborn.util.DiscordProfile.user();
        String mcName = client != null ? client.getSession().getUsername() : "Player";
        String name = du != null ? du.displayName() : mcName;
        String sub = du != null ? "@" + du.username() : "Local profile";
        if (du != null) {
            UI.roundGradient(ctx, x + 22, py + 8, 34, 34, 17, Theme.LIGHT, Theme.DEEP); // theme ring round the picture
            UI.round(ctx, x + 23, py + 9, 32, 32, 16, Theme.surface(0xFF));
        }
        if (du == null || !dev.xenon.reborn.util.DiscordProfile.drawAvatar(ctx, x + 24, py + 10, 30)) {
            UI.roundGradient(ctx, x + 24, py + 10, 30, 30, 15, Theme.LIGHT, Theme.DEEP);
            String ini = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
            UI.textCentered(ctx, ini, x + 39 - UI.textWidth(ini, 14, true) / 2f, py + 10, 30, 14, Theme.ON_ACCENT, true);
        }
        int maxW = SIDE - 28 - 60;
        UI.text(ctx, fit(name, maxW, 14, true), x + 64, py + 10, 14, 0xFFFFFFFF, true);
        UI.text(ctx, fit(sub, maxW, 11.5f, false), x + 64, py + 28, 11.5f, Theme.SUB, false);
    }

    /** Cuts text down with an ellipsis so it fits in {@code max} design pixels. */
    private static String fit(String s, float max, float size, boolean bold) {
        if (UI.textWidth(s, size, bold) <= max) return s;
        int n = s.length();
        while (n > 1 && UI.textWidth(s.substring(0, n) + "...", size, bold) > max) n--;
        return s.substring(0, n).stripTrailing() + "...";
    }

    private void item(DrawContext ctx, int x, int y, String label, String icon, String id, int mx, int my) {
        final int ih = 31;
        boolean sel = page.equals(id), hov = UI.hovered(mx, my, x + 12, y, SIDE - 24, ih);
        if (sel) {
            UI.roundGradient(ctx, x + 12, y, SIDE - 24, ih, 9, Theme.withAlpha(Theme.LIGHT, 0x2C), Theme.withAlpha(Theme.DEEP, 0x16));
            UI.roundGradient(ctx, x + 12, y + 8, 3, ih - 16, 1, Theme.LIGHT, Theme.DEEP);
        } else if (hov) UI.round(ctx, x + 12, y, SIDE - 24, ih, 9, 0x0CFFFFFF);
        UI.icon(ctx, icon, x + 26, y + 7, 16, sel ? Theme.MID : 0xFF9A9CA5);
        UI.textCentered(ctx, label, x + 52, y, ih, 14.5f, sel ? 0xFFFFFFFF : 0xFFB9BBC3, sel);
        Category cat = categoryOf(id);
        if (cat != null) {
            int on = 0;
            for (Module m : ModuleManager.byCategory(cat)) if (m.isEnabled()) on++;
            if (on > 0) {
                String cnt = String.valueOf(on);
                int cw = (int) UI.textWidth(cnt, 11, true) + 12;
                UI.round(ctx, x + SIDE - 24 - cw, y + 7, cw, 16, 5, Theme.withAlpha(Theme.MID, 0x30));
                UI.textCentered(ctx, cnt, x + SIDE - 18 - cw, y + 7, 16, 11, Theme.MID, true);
            }
        }
        hit(x + 12, y, SIDE - 24, ih, () -> { if (!page.equals(id)) { page = id; scroll = scrollTarget = 0; } });
    }

    private static Category categoryOf(String id) {
        for (Category c : Category.values()) if (c.name().equals(id)) return c;
        return null;
    }

    // ------------------------------------------------------------------ content

    private void content(DrawContext ctx, int x, int y, int w, int mx, int my) {
        Category cat = categoryOf(page);
        String title = cat != null ? cat.display : page;
        String sub = cat != null ? ModuleManager.byCategory(cat).size() + " modules. Left click toggles, right click opens settings."
                : page.equals(THEMES) ? "Colours for the whole client. Changes apply instantly."
                : "Saved setups of modules, settings and theme.";
        UI.text(ctx, title, x, y + 22, 24, 0xFFFFFFFF, true);
        UI.roundGradient(ctx, x, y + 54, 30, 3, 1, Theme.LIGHT, Theme.DEEP);
        UI.text(ctx, sub, x, y + 64, 13.5f, Theme.SUB, false);

        if (cat != null) { // search
            int sw = 250, sx = x + w - sw, sy = y + 26;
            boolean active = !search.isEmpty();
            if (active) UI.shadow(ctx, sx, sy, sw, 36, 10, 16, Theme.withAlpha(Theme.MID, 0x30));
            UI.outlineRound(ctx, sx, sy, sw, 36, 10, active ? Theme.withAlpha(Theme.MID, 0x90) : 0x1AFFFFFF, Theme.well(gui().glass(0xD0)));
            UI.icon(ctx, "search", sx + 12, sy + 10, 16, active ? Theme.MID : 0xFF8B8C94);
            boolean empty = search.isEmpty();
            float end = UI.textCentered(ctx, empty ? "Search..." : search, sx + 36, sy, 36, 14, empty ? 0xFF6A6C75 : 0xFFF0F0F0, false);
            if (!typingConfig && (System.currentTimeMillis() / 500) % 2 == 0) UI.rect(ctx, empty ? sx + 36 : (int) end + 1, sy + 10, 1, 16, 0xFFE0E0E0);
        }

        int top = y + 100, bottom = y + H - 22;
        viewHeight = bottom - top;
        scrollTarget = Math.max(0, Math.min(Math.max(0, contentHeight - viewHeight), scrollTarget));
        scroll = UI.smooth(scroll, scrollTarget, 22f);
        if (Math.abs(scroll - scrollTarget) < 0.5f) scroll = scrollTarget;

        ctx.enableScissor(x - 8, top, x + w + 8, bottom);
        int start = hits.size();
        int cy = top - Math.round(scroll);
        if (cat != null) cy = modules(ctx, cat, x, cy, w, mx, my, top, bottom);
        else if (page.equals(THEMES)) cy = themes(ctx, x, cy, w, mx, my);
        else cy = configs(ctx, x, cy, w, mx, my);
        contentHeight = cy + Math.round(scroll) - top;
        ctx.disableScissor();
        // anything recorded outside the visible list area must not be clickable
        for (int i = hits.size() - 1; i >= start; i--) {
            Hit h = hits.get(i);
            if (h.y + h.h < top || h.y > bottom) hits.remove(i);
        }
        if (contentHeight > viewHeight) {
            int barH = Math.max(30, viewHeight * viewHeight / contentHeight);
            int barY = top + (int) ((viewHeight - barH) * (scroll / (contentHeight - viewHeight)));
            UI.round(ctx, x + w + 14, barY, 3, barH, 1, Theme.withAlpha(Theme.MID, 0x90));
        }
    }

    private int modules(DrawContext ctx, Category cat, int x, int cy, int w, int mx, int my, int top, int bottom) {
        String f = search.toLowerCase(Locale.ROOT).trim();
        for (Module m : ModuleManager.byCategory(cat)) {
            if (!f.isEmpty() && !m.getName().toLowerCase(Locale.ROOT).contains(f)) continue;
            boolean open = expanded.contains(m);
            float ex = expandAnim.getOrDefault(m, open ? 1f : 0f);
            ex = UI.smooth(ex, open ? 1f : 0f, 14f);
            expandAnim.put(m, ex);
            int sh = Math.round(settingsHeight(m) * UI.easeOutCubic(ex));
            int h = 62 + sh;
            boolean hov = my >= top && my < bottom && UI.hovered(mx, my, x, cy, w, 62);
            float a = anim.getOrDefault(m, m.isEnabled() ? 1f : 0f);
            a = UI.smooth(a, m.isEnabled() ? 1f : 0f, 16f);
            anim.put(m, a);

            float hv = hoverAnim.getOrDefault(m, 0f);
            hv = UI.smooth(hv, hov ? 1f : 0f, 20f);
            hoverAnim.put(m, hv);
            int base = UI.lerpColor(0x09FFFFFF, 0x12FFFFFF, hv);
            if (a > 0.01f) {
                UI.round(ctx, x, cy, w, h, 12, base);
                float prev = UI.alpha;
                UI.alpha = prev * a;
                UI.roundGradient(ctx, x, cy, w, Math.min(h, 62), 12, Theme.withAlpha(Theme.LIGHT, 0x1E), Theme.withAlpha(Theme.DEEP, 0x08));
                UI.roundGradient(ctx, x, cy + 14, 3, 34, 1, Theme.LIGHT, Theme.DEEP);
                UI.alpha = prev;
            } else UI.round(ctx, x, cy, w, h, 12, base);
            float nx = x + 20 + 3 * hv;
            UI.text(ctx, m.getName(), nx, cy + 13, 16, 0xFFFFFFFF, true);
            int tx = x + w - 20 - 30;
            // long descriptions stop short of the settings dots instead of running under the switch
            String desc = m.getDescription();
            float room = tx - 44 - nx;
            if (UI.textWidth(desc, 12.5f, false) > room) {
                while (desc.length() > 4 && UI.textWidth(desc + "...", 12.5f, false) > room) desc = desc.substring(0, desc.length() - 1);
                desc = desc.stripTrailing() + "...";
            }
            UI.text(ctx, desc, nx, cy + 36, 12.5f, UI.lerpColor(Theme.SUB, 0xFFB9BBC3, hv), false);
            UI.toggle(ctx, tx, cy + 23, a);
            if (!m.getSettings().isEmpty()) UI.icon(ctx, "dots", tx - 30, cy + 23, 16, open ? Theme.MID : Theme.SUB);
            if (m.getKey() >= 0) {
                String k = Panel.keyName(m.getKey());
                int kw = (int) UI.textWidth(k, 11, true) + 12;
                int kx = tx - 40 - kw;
                UI.round(ctx, kx, cy + 23, kw, 17, 5, 0x1AFFFFFF);
                UI.textCentered(ctx, k, kx + 6, cy + 23, 17, 11, Theme.LABEL, true);
            }
            if (hov) hoverTip = "LMB toggle  ·  RMB settings  ·  MMB bind key";
            hit(x, cy, w, 62, 0, m::toggle);
            hit(x, cy, w, 62, 1, () -> { if (!expanded.remove(m)) expanded.add(m); });
            hit(x, cy, w, 62, 2, () -> binding = m);
            if (sh > 0) {
                // settings slide open: clip them to the animated height and drop clicks on the hidden part
                int clipBottom = cy + h;
                ctx.enableScissor(x, cy + 62, x + w, Math.min(clipBottom, bottom));
                int before = hits.size();
                float prev = UI.alpha;
                UI.alpha = prev * Math.min(1f, ex * 1.4f);
                settings(ctx, m, x + 20, cy + 62, w - 40, mx, my);
                UI.alpha = prev;
                ctx.disableScissor();
                for (int i = hits.size() - 1; i >= before; i--) if (hits.get(i).y >= clipBottom - 4) hits.remove(i);
            }
            cy += h + 10;
        }
        return cy;
    }

    /** Called once a frame for each module: also moves the colour pickers' open animation along. */
    private int settingsHeight(Module m) {
        int h = 8;
        for (Setting<?> s : m.getSettings()) {
            if (s instanceof ColorSetting c) {
                float target = openColors.contains(c) ? 1f : 0f;
                float a = UI.smooth(colorAnim.getOrDefault(c, target), target, 16f);
                if (Math.abs(a - target) < 0.002f) a = target;
                colorAnim.put(c, a);
                h += 32 + Math.round(COLOR_OPEN * UI.easeOutCubic(a));
            } else h += s instanceof NumberSetting ? 42 : 32;
        }
        return h + 32 + 10;
    }

    private void settings(DrawContext ctx, Module m, int x, int cy, int w, int mx, int my) {
        UI.rect(ctx, x, cy, w, 1, 0x12FFFFFF);
        cy += 8;
        for (Setting<?> s : m.getSettings()) {
            if (s instanceof BooleanSetting b) {
                UI.textCentered(ctx, s.getName(), x, cy, 32, 14, Theme.LABEL, false);
                UI.checkbox(ctx, x + w - 16, cy + 8, UI.anim(b, b.get() ? 1f : 0f, 18f));
                hit(x, cy, w, 32, b::toggle);
                cy += 32;
            } else if (s instanceof NumberSetting n) {
                UI.textCentered(ctx, s.getName(), x, cy, 24, 14, Theme.LABEL, false);
                String v = n.display();
                UI.textCentered(ctx, v, x + w - UI.textWidth(v, 13.5f, true), cy, 24, 13.5f, Theme.MID, true);
                double pct = UI.anim(n, (float) ((n.get() - n.getMin()) / (n.getMax() - n.getMin())), 24f);
                UI.round(ctx, x, cy + 30, w, 4, 2, 0x30FFFFFF);
                UI.roundGradient(ctx, x, cy + 30, Math.max(4, (int) (w * pct)), 4, 2, Theme.LIGHT, Theme.DEEP);
                UI.shadow(ctx, x + (int) (w * pct) - 7, cy + 25, 14, 14, 7, 8, Theme.withAlpha(Theme.MID, 0x60));
                UI.circle(ctx, x + (int) (w * pct), cy + 32, 7, 0xFFF2F2F2);
                UI.circle(ctx, x + (int) (w * pct), cy + 32, 3, Theme.MID);
                int sx = x;
                hit(x - 6, cy, w + 12, 42, 0, () -> { sliding = n; slideX = sx; slideW = w; });
                cy += 42;
            } else if (s instanceof ColorSetting c) {
                boolean open = openColors.contains(c);
                UI.textCentered(ctx, s.getName(), x, cy, 32, 14, Theme.LABEL, false);
                int sw = 28;
                UI.round(ctx, x + w - sw - 1, cy + 6, sw + 2, 20, 7, open ? Theme.withAlpha(Theme.MID, 0xC0) : 0x38FFFFFF);
                UI.round(ctx, x + w - sw, cy + 7, sw, 18, 6, c.get());
                String hx = c.hex();
                UI.textCentered(ctx, hx, x + w - sw - 10 - UI.textWidth(hx, 12, false), cy, 32, 12, Theme.SUB, false);
                hit(x, cy, w, 32, 0, () -> { if (!openColors.remove(c)) openColors.add(c); });
                hit(x, cy, w, 32, 1, c::reset);
                cy += 32;
                int oh = Math.round(COLOR_OPEN * UI.easeOutCubic(colorAnim.getOrDefault(c, 0f)));
                if (oh > 0) {
                    ctx.enableScissor(x - 6, cy, x + w + 6, cy + oh);
                    int before = hits.size();
                    colorPicker(ctx, c, x, cy, w);
                    ctx.disableScissor();
                    for (int i = hits.size() - 1; i >= before; i--) if (hits.get(i).y >= cy + oh - 4) hits.remove(i);
                    cy += oh;
                }
            } else if (s instanceof ModeSetting md) {
                UI.textCentered(ctx, s.getName(), x, cy, 32, 14, Theme.LABEL, false);
                String v = md.get();
                int pw = (int) UI.textWidth(v, 12.5f, true) + 22;
                UI.round(ctx, x + w - pw, cy + 5, pw, 22, 7, Theme.withAlpha(Theme.MID, 0x26));
                UI.textCentered(ctx, v, x + w - pw + 11, cy + 5, 22, 12.5f, Theme.MID, true);
                hit(x, cy, w, 32, 0, () -> md.cycle(true));
                hit(x, cy, w, 32, 1, () -> md.cycle(false));
                cy += 32;
            }
        }
        String key = binding == m ? "Press a key..." : Panel.keyName(m.getKey());
        UI.textCentered(ctx, "Keybind", x, cy, 32, 14, Theme.SUB, false);
        int kw = (int) UI.textWidth(key, 12, true) + 16;
        UI.round(ctx, x + w - kw, cy + 6, kw, 20, 6, binding == m ? Theme.withAlpha(Theme.MID, 0x33) : 0x1AFFFFFF);
        UI.textCentered(ctx, key, x + w - kw + 8, cy + 6, 20, 12, binding == m ? Theme.MID : Theme.LABEL, true);
        hit(x, cy, w, 32, 0, () -> binding = m);
        hit(x, cy, w, 32, 1, () -> m.setKey(-1));
    }

    /** Quick picks (the setting's own default first), then hue, saturation and brightness sliders. */
    private void colorPicker(DrawContext ctx, ColorSetting c, int x, int y, int w) {
        int sy = y + 6, px = x;
        int[] picks = new int[ColorSetting.PRESETS.length + 1];
        picks[0] = c.defaultValue;
        System.arraycopy(ColorSetting.PRESETS, 0, picks, 1, ColorSetting.PRESETS.length);
        for (int i = 0; i < picks.length; i++) {
            int col = picks[i];
            boolean sel = (c.get() & 0xFFFFFF) == (col & 0xFFFFFF);
            if (sel) UI.round(ctx, px - 3, sy - 3, 28, 28, 9, 0xFFF2F2F2);
            UI.round(ctx, px, sy, 22, 22, 7, col);
            if (i == 0) { // "default": a little dot, and a gap before the presets
                UI.circle(ctx, px + 11, sy + 11, 3, Theme.lerp(col, (col & 0xFFFFFF) > 0x808080 ? 0xFF000000 : 0xFFFFFFFF, 0.6f));
                px += 10;
            }
            hit(px - (i == 0 ? 10 : 0), sy, 22, 22, 0, () -> c.set(col));
            px += 32;
        }
        sy += 36;
        double h = c.hue.get(), sat = c.saturation.get() / 100, bri = c.brightness.get() / 100;
        colorSlider(ctx, c.hue, x, sy, w, f -> ColorSetting.hueColor(360 * f), c.get());
        colorSlider(ctx, c.saturation, x, sy + 30, w, f -> ColorSetting.hsb(h, f, Math.max(0.35, bri)), c.get());
        colorSlider(ctx, c.brightness, x, sy + 60, w, f -> ColorSetting.hsb(h, sat, f), c.get());
    }

    private void colorSlider(DrawContext ctx, ColorSetting.Channel ch, int x, int y, int w, java.util.function.DoubleFunction<Integer> at, int now) {
        UI.textCentered(ctx, ch.getName(), x, y, 26, 12.5f, Theme.SUB, false);
        String v = ch.display();
        UI.textCentered(ctx, v, x + w - UI.textWidth(v, 12.5f, true), y, 26, 12.5f, Theme.LABEL, true);
        int tx = x + 92, tw = w - 92 - 46, th = 8, ty = y + 9, r = th / 2;
        // rounded ends in the end colours, the middle in short steps
        UI.round(ctx, tx, ty, r * 2 + 2, th, r, at.apply(0));
        UI.round(ctx, tx + tw - r * 2 - 2, ty, r * 2 + 2, th, r, at.apply(1));
        int steps = 40;
        for (int i = 0; i < steps; i++) {
            int a0 = tx + r + (tw - 2 * r) * i / steps, a1 = tx + r + (tw - 2 * r) * (i + 1) / steps;
            UI.rect(ctx, a0, ty, Math.max(1, a1 - a0), th, at.apply((i + 0.5) / steps));
        }
        float pct = (float) ((ch.get() - ch.getMin()) / (ch.getMax() - ch.getMin()));
        int kx = tx + Math.round(tw * pct);
        UI.shadow(ctx, kx - 8, ty - 4, 16, 16, 8, 8, 0x60000000);
        UI.circle(ctx, kx, ty + r, 8, 0xFFF2F2F2);
        UI.circle(ctx, kx, ty + r, 5, now);
        hit(x, y, w, 26, 0, () -> { sliding = ch; slideX = tx; slideW = tw; });
    }

    private void slide(int mx) {
        double pct = Math.max(0, Math.min(1, (mx - slideX) / (double) slideW));
        sliding.set(sliding.getMin() + pct * (sliding.getMax() - sliding.getMin()));
    }

    // ------------------------------------------------------------------ themes

    private int themes(DrawContext ctx, int x, int cy, int w, int mx, int my) {
        int cols = 3, gap = 16, cw = (w - gap * (cols - 1)) / cols, ch = 132;
        Theme.Preset[] ps = Theme.PRESETS;
        for (int i = 0; i < ps.length; i++) {
            Theme.Preset p = ps[i];
            int px = x + (i % cols) * (cw + gap), py = cy + (i / cols) * (ch + gap);
            boolean sel = Theme.current.equals(p.name()), hov = UI.hovered(mx, my, px, py, cw, ch);
            // the preview is drawn in the preset's own colours, surfaces included
            int base = Theme.lerp(0xFF111216, p.deep(), p.tint());
            UI.outlineRound(ctx, px, py, cw, ch, 12, sel ? p.mid() : hov ? 0x33FFFFFF : 0x16FFFFFF, Theme.lerp(base, 0xFF000000, 0.35));
            // mini window preview
            int vx = px + 12, vy = py + 12, vw = cw - 24, vh = 78;
            UI.roundGradient(ctx, vx, vy, vw, vh, 8, Theme.lerp(base, 0xFFFFFFFF, 0.03), Theme.lerp(base, p.deep(), 0.08));
            UI.round(ctx, vx + 6, vy + 6, 36, vh - 12, 5, Theme.lerp(base, 0xFF000000, 0.2));
            for (int r = 0; r < 4; r++) UI.round(ctx, vx + 10, vy + 12 + r * 14, 28, 6, 3, r == 0 ? p.mid() : 0x22FFFFFF);
            for (int r = 0; r < 3; r++) {
                int ry = vy + 10 + r * 21;
                UI.round(ctx, vx + 50, ry, vw - 58, 16, 4, r == 0 ? Theme.withAlpha(p.mid(), 0x30) : 0x10FFFFFF);
                UI.round(ctx, vx + vw - 30, ry + 4, 16, 8, 4, r == 0 ? p.mid() : 0xFF3A3B42);
            }
            int sw = (vw - 58) / 3; // the three accent stops
            UI.round(ctx, vx + 50, vy + vh - 10, sw - 2, 4, 2, p.light());
            UI.round(ctx, vx + 50 + sw, vy + vh - 10, sw - 2, 4, 2, p.mid());
            UI.round(ctx, vx + 50 + sw * 2, vy + vh - 10, sw - 2, 4, 2, p.deep());
            UI.text(ctx, p.name(), px + 14, py + ch - 34, 14.5f, 0xFFFFFFFF, true);
            if (sel) {
                UI.circle(ctx, px + cw - 22, py + ch - 26, 9, p.mid());
                UI.circle(ctx, px + cw - 22, py + ch - 26, 3, 0xFF111111);
            }
            hit(px, py, cw, ch, () -> { gui().theme.set(p.name()); Theme.apply(p.name()); });
        }
        return cy + ((ps.length + cols - 1) / cols) * (ch + gap);
    }

    // ------------------------------------------------------------------ configs

    private int configs(DrawContext ctx, int x, int cy, int w, int mx, int my) {
        int bw = 120;
        UI.outlineRound(ctx, x, cy, w - bw - 12, 40, 10, typingConfig ? Theme.withAlpha(Theme.MID, 0x80) : 0x1AFFFFFF, Theme.well(gui().glass(0xD0)));
        boolean empty = newConfig.isEmpty();
        float end = UI.textCentered(ctx, empty ? "New config name" : newConfig, x + 14, cy, 40, 14, empty ? 0xFF6A6C75 : 0xFFF0F0F0, false);
        if (typingConfig && (System.currentTimeMillis() / 500) % 2 == 0) UI.rect(ctx, empty ? x + 14 : (int) end + 1, cy + 11, 1, 18, 0xFFE0E0E0);
        hit(x, cy, w - bw - 12, 40, () -> typingConfig = true);
        UI.roundGradient(ctx, x + w - bw, cy, bw, 40, 10, Theme.LIGHT, Theme.DEEP);
        UI.textCentered(ctx, "Save", x + w - bw / 2f - UI.textWidth("Save", 14, true) / 2, cy, 40, 14, Theme.ON_ACCENT, true);
        hit(x + w - bw, cy, bw, 40, this::saveNewConfig);
        cy += 58;
        UI.text(ctx, "SAVED", x, cy, 11, 0xFF6A6C75, true);
        cy += 22;
        List<String> list = Config.profiles();
        if (list.isEmpty()) { UI.text(ctx, "No saved configs yet.", x, cy + 6, 13.5f, Theme.SUB, false); return cy + 40; }
        for (String name : list) {
            boolean hov = UI.hovered(mx, my, x, cy, w, 48);
            UI.round(ctx, x, cy, w, 48, 10, hov ? 0x10FFFFFF : 0x09FFFFFF);
            UI.textCentered(ctx, name, x + 18, cy, 48, 15, 0xFFFFFFFF, true);
            int lx = x + w - 170;
            UI.round(ctx, lx, cy + 11, 74, 26, 7, Theme.withAlpha(Theme.MID, 0x30));
            UI.textCentered(ctx, "Load", lx + 37 - UI.textWidth("Load", 12.5f, true) / 2, cy + 11, 26, 12.5f, Theme.MID, true);
            hit(lx, cy + 11, 74, 26, () -> Config.loadProfile(name));
            int dx = x + w - 88;
            UI.round(ctx, dx, cy + 11, 74, 26, 7, 0x14FFFFFF);
            UI.textCentered(ctx, "Delete", dx + 37 - UI.textWidth("Delete", 12.5f, false) / 2, cy + 11, 26, 12.5f, Theme.LABEL, false);
            hit(dx, cy + 11, 74, 26, () -> Config.deleteProfile(name));
            cy += 56;
        }
        return cy;
    }

    private void saveNewConfig() {
        Config.saveProfile(newConfig); // an empty or unusable name becomes config-N
        newConfig = "";
        typingConfig = false;
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        int mx = (int) UI.toDesign(click.x()), my = (int) UI.toDesign(click.y());
        if (binding != null) { binding = null; return true; }
        boolean wasTyping = typingConfig;
        typingConfig = false;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if ((h.button == -1 ? click.button() == 0 : h.button == click.button()) && UI.hovered(mx, my, h.x, h.y, h.w, h.h)) {
                h.action.run();
                return true;
            }
        }
        if (wasTyping) return true;
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseReleased(Click click) { sliding = null; return super.mouseReleased(click); }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scrollTarget = (float) Math.max(0, Math.min(Math.max(0, contentHeight - viewHeight), scrollTarget - v * 46));
        return true;
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (binding != null || System.currentTimeMillis() < skipCharsUntil) return true;
        if (!input.isValidChar()) return super.charTyped(input);
        if (typingConfig) { if (newConfig.length() < 24) newConfig += input.asString(); return true; }
        if (categoryOf(page) != null && search.length() < 24) { search += input.asString(); return true; }
        return super.charTyped(input);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int k = input.key();
        if (binding != null) {
            binding.setKey(k == GLFW.GLFW_KEY_ESCAPE || k == GLFW.GLFW_KEY_DELETE || k == GLFW.GLFW_KEY_BACKSPACE ? -1 : k);
            binding = null;
            skipCharsUntil = System.currentTimeMillis() + 120;
            return true;
        }
        if (k == GLFW.GLFW_KEY_BACKSPACE) {
            if (typingConfig && !newConfig.isEmpty()) newConfig = newConfig.substring(0, newConfig.length() - 1);
            else if (!typingConfig && !search.isEmpty()) search = search.substring(0, search.length() - 1);
            return true;
        }
        if (k == GLFW.GLFW_KEY_ESCAPE && typingConfig) { typingConfig = false; return true; }
        if (k == GLFW.GLFW_KEY_ESCAPE && !search.isEmpty()) { search = ""; return true; }
        if ((k == GLFW.GLFW_KEY_ENTER || k == GLFW.GLFW_KEY_KP_ENTER) && typingConfig) { saveNewConfig(); return true; }
        if (k == gui().getKey() && !typingConfig) {
            if (System.currentTimeMillis() - openedAt > 150) close();
            skipCharsUntil = System.currentTimeMillis() + 120;
            return true;
        }
        return super.keyPressed(input);
    }
}
