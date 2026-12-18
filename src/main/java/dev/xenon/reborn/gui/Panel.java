package dev.xenon.reborn.gui;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.setting.*;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.UI;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.InputUtil;

import java.util.*;

/** One dropdown column of the ClickGUI. All coordinates are design pixels (see UI). */
public class Panel {
    public static final int W = 250, HEADER = 58, ROW = 38, ROW_H = 34, SET = 28, SLIDER = 38, PAD = 8;

    public final Category category;
    public int x, y;
    public boolean open = true;
    /** False until the panel has a position: from the saved layout, the first-run layout, or a free slot. */
    public boolean placed;
    private boolean dragging;
    private int dragX, dragY;
    private final List<Module> modules;
    final Set<Module> expanded = new HashSet<>();
    private final Map<Module, Float> anim = new HashMap<>();
    private final Map<Module, Float> expandAnim = new HashMap<>();
    private final Map<Module, Float> hoverAnim = new HashMap<>();
    private NumberSetting sliding;
    private final Set<ColorSetting> openColors = new HashSet<>();
    /** A colour picker under its row: quick picks, then hue, saturation and brightness. */
    private static final int PICK_SW = 15, PICK_STEP = 19, PICK_ROW = 26, PICK = PICK_ROW * 4 + 6;
    private float scroll, scrollTarget;
    private int slideX, slideW;

    public Panel(Category category) {
        this.category = category;
        this.modules = ModuleManager.byCategory(category);
    }

    List<Module> visible(String filter) {
        if (filter.isEmpty()) return modules;
        List<Module> out = new ArrayList<>();
        for (Module m : modules) if (m.getName().toLowerCase(Locale.ROOT).contains(filter)) out.add(m);
        return out;
    }

    private int rowHeight(Setting<?> s) {
        if (s instanceof ColorSetting c) return SET + (openColors.contains(c) ? PICK : 0);
        return s instanceof NumberSetting ? SLIDER : SET;
    }

    private int settingsHeight(Module m) {
        int h = 6;
        for (Setting<?> s : m.getSettings()) h += rowHeight(s);
        return h + SET + 4; // + keybind row
    }

    private int contentHeight(String filter) {
        int h = 0;
        for (Module m : visible(filter)) {
            h += ROW;
            h += Math.round(settingsHeight(m) * UI.easeOutCubic(expandAnim.getOrDefault(m, expanded.contains(m) ? 1f : 0f)));
        }
        return h;
    }

    private static int maxView() {
        return ModuleManager.get(dev.xenon.reborn.module.modules.ClickGui.class).maxHeight.get().intValue();
    }

    private int viewHeight(String filter) { return Math.min(contentHeight(filter), maxView()); }

    public int height(String filter) {
        return HEADER + (open ? viewHeight(filter) + PAD - 4 : 0);
    }

    /** Keeps the header on screen, so a panel can never be dragged or resized out of reach. */
    void clamp() {
        x = Math.max(0, Math.min(Math.max(0, UI.width - W), x));
        y = Math.max(0, Math.min(Math.max(0, UI.height - HEADER), y));
    }

    public boolean overHeader(double mx, double my) { return UI.hovered(mx, my, x, y, W, HEADER); }

    public boolean over(double mx, double my, String filter) { return UI.hovered(mx, my, x, y, W, height(filter)); }

    public void scroll(double amount, String filter) {
        int max = Math.max(0, contentHeight(filter) - viewHeight(filter));
        scrollTarget = (float) Math.max(0, Math.min(max, scrollTarget - amount * 40));
    }

    public void render(DrawContext ctx, int mx, int my, String filter, ClickGuiScreen screen) {
        if (dragging) { x = mx - dragX; y = my - dragY; }
        clamp();
        if (sliding != null) slide(mx);
        List<Module> list = visible(filter);
        for (Module m : list) expandAnim.put(m, UI.smooth(expandAnim.getOrDefault(m, expanded.contains(m) ? 1f : 0f), expanded.contains(m) ? 1f : 0f, 14f));
        int h = height(filter);

        // shadow, border, body
        UI.shadow(ctx, x, y + 6, W, h, 14, 22, 0x80000000);
        UI.shadow(ctx, x, y, W, h, 14, 30, Theme.withAlpha(Theme.MID, 0x1E));
        var gui = ModuleManager.get(dev.xenon.reborn.module.modules.ClickGui.class);
        dev.xenon.reborn.util.Blur.rounded(ctx, x, y, W, h, 14, gui.blur.get().floatValue());
        UI.outlineRound(ctx, x, y, W, h, 14, Theme.withAlpha(Theme.MID, 0x34), Theme.surface(gui.glass()));
        UI.roundGradient(ctx, x + 1, y + 1, W - 2, HEADER - 2, 13, Theme.withAlpha(Theme.MID, 0x16), 0x00000000);

        // header: icon tile, title, counter pill
        UI.shadow(ctx, x + 12, y + 15, 32, 32, 8, 10, Theme.withAlpha(Theme.DEEP, 0x55));
        UI.roundGradient(ctx, x + 12, y + 13, 32, 32, 8, Theme.LIGHT, Theme.DEEP);
        UI.icon(ctx, category.icon, x + 18, y + 19, 20, Theme.ON_ACCENT);
        UI.textCentered(ctx, category.display, x + 56, y + 13, 32, 18, 0xFFFFFFFF, true);
        int on = 0;
        for (Module m : modules) if (m.isEnabled()) on++;
        String count = on + "/" + modules.size();
        int pw = (int) UI.textWidth(count, 12.5f, false) + 14;
        int px = x + W - 14 - pw, py = y + 19;
        UI.round(ctx, px, py, pw, 21, 6, on > 0 ? Theme.withAlpha(Theme.MID, 0x33) : 0x14FFFFFF);
        UI.textCentered(ctx, count, px + 7, py, 21, 12.5f, on > 0 ? Theme.MID : Theme.SUB, false);

        if (!open) return;
        UI.rect(ctx, x + 14, y + HEADER - 4, W - 28, 1, 0x12FFFFFF);
        int view = viewHeight(filter), content = contentHeight(filter);
        scrollTarget = Math.max(0, Math.min(Math.max(0, content - view), scrollTarget));
        scroll = UI.smooth(scroll, scrollTarget, 22f);
        if (Math.abs(scroll - scrollTarget) < 0.5f) scroll = scrollTarget;
        int top = y + HEADER;
        ctx.enableScissor(x, top - 2, x + W, top + view);
        boolean inView = my >= top && my < top + view;
        int cy = top - Math.round(scroll);
        for (Module m : list) {
            if (cy > top + view) break;
            float a = anim.getOrDefault(m, m.isEnabled() ? 1f : 0f);
            a = UI.smooth(a, m.isEnabled() ? 1f : 0f, 16f);
            anim.put(m, a);

            boolean hov = inView && UI.hovered(mx, my, x + PAD, cy, W - PAD * 2, ROW_H);
            float hv = hoverAnim.getOrDefault(m, 0f);
            hv = UI.smooth(hv, hov ? 1f : 0f, 20f);
            hoverAnim.put(m, hv);
            UI.round(ctx, x + PAD, cy, W - PAD * 2, ROW_H, 7, UI.lerpColor(Theme.ROW_BG, Theme.ROW_HOVER, hv));
            if (a > 0.01f) {
                float prev = UI.alpha;
                UI.alpha = prev * a;
                UI.roundGradient(ctx, x + PAD, cy, W - PAD * 2, ROW_H, 7, Theme.withAlpha(Theme.LIGHT, 0x2A), Theme.withAlpha(Theme.DEEP, 0x12));
                UI.roundGradient(ctx, x + PAD, cy + 7, 3, ROW_H - 14, 1, Theme.LIGHT, Theme.DEEP);
                UI.alpha = prev;
            }
            UI.textCentered(ctx, m.getName(), x + PAD + 14 + 3 * hv, cy, ROW_H, 16, UI.lerpColor(Theme.LABEL, 0xFFFFFFFF, Math.max(a, hv * 0.6f)), m.isEnabled());
            int tx = x + W - PAD - 12 - 30;
            UI.toggle(ctx, tx, cy + (ROW_H - 16) / 2, a);
            if (!m.getSettings().isEmpty())
                UI.icon(ctx, "dots", tx - 26, cy + (ROW_H - 16) / 2, 16, expanded.contains(m) ? Theme.MID : Theme.SUB);
            if (hov) screen.hoverDescription = m.getDescription();
            cy += ROW;

            float ex = UI.easeOutCubic(expandAnim.getOrDefault(m, 0f));
            if (ex > 0.001f) {
                int sh = settingsHeight(m), shown = Math.round(sh * ex), end = cy + shown;
                ctx.enableScissor(x, cy, x + W, Math.min(end, top + view));
                float prevA = UI.alpha;
                UI.alpha = prevA * Math.min(1f, ex * 1.4f);
                UI.rect(ctx, x + PAD + 14, cy + 2, 1, sh - 10, 0x30FFFFFF);
                cy += 4;
                for (Setting<?> s : m.getSettings()) cy = renderSetting(ctx, s, cy, mx, my);
                String key = screen.bindingModule == m ? "Press a key..." : keyName(m.getKey());
                UI.textCentered(ctx, "Keybind", x + PAD + 26, cy, SET, 14.5f, Theme.SUB, false);
                int kw = (int) UI.textWidth(key, 12.5f, true) + 14;
                int kx = x + W - PAD - 12 - kw;
                UI.round(ctx, kx, cy + 4, kw, SET - 8, 5, screen.bindingModule == m ? Theme.withAlpha(Theme.MID, 0x33) : 0x1AFFFFFF);
                UI.textCentered(ctx, key, kx + 7, cy + 4, SET - 8, 12.5f, screen.bindingModule == m ? Theme.MID : Theme.LABEL, true);
                UI.alpha = prevA;
                ctx.disableScissor();
                cy = end;
            }
        }
        ctx.disableScissor();
        if (content > view) { // scrollbar
            int barH = Math.max(24, view * view / content);
            int barY = top + (int) ((view - barH) * (scroll / (content - view)));
            UI.round(ctx, x + W - 5, top, 3, view, 1, 0x14FFFFFF);
            UI.round(ctx, x + W - 5, barY, 3, barH, 1, Theme.withAlpha(Theme.MID, 0x90));
        }
    }

    private int renderSetting(DrawContext ctx, Setting<?> s, int cy, int mx, int my) {
        int lx = x + PAD + 26, right = x + W - PAD - 12;
        if (s instanceof BooleanSetting b) {
            UI.textCentered(ctx, s.getName(), lx, cy, SET, 14.5f, Theme.LABEL, false);
            UI.checkbox(ctx, right - 16, cy + (SET - 16) / 2, UI.anim(b, b.get() ? 1f : 0f, 18f));
            return cy + SET;
        } else if (s instanceof NumberSetting n) {
            UI.textCentered(ctx, s.getName(), lx, cy, 22, 14.5f, Theme.LABEL, false);
            String v = n.display();
            UI.textCentered(ctx, v, right - UI.textWidth(v, 14, true), cy, 22, 14, Theme.MID, true);
            double pct = UI.anim(n, (float) ((n.get() - n.getMin()) / (n.getMax() - n.getMin())), 24f);
            int tw = right - lx;
            UI.round(ctx, lx, cy + 27, tw, 3, 1, 0x30FFFFFF);
            UI.roundGradient(ctx, lx, cy + 27, Math.max(3, (int) (tw * pct)), 3, 1, Theme.LIGHT, Theme.DEEP);
            UI.shadow(ctx, lx + (int) (tw * pct) - 6, cy + 22, 12, 12, 6, 8, Theme.withAlpha(Theme.MID, 0x60));
            UI.circle(ctx, lx + (int) (tw * pct), cy + 28, 6, 0xFFF2F2F2);
            UI.circle(ctx, lx + (int) (tw * pct), cy + 28, 2, Theme.MID);
            return cy + SLIDER;
        } else if (s instanceof ModeSetting md) {
            UI.textCentered(ctx, s.getName(), lx, cy, SET, 14.5f, Theme.LABEL, false);
            String v = md.get();
            UI.textCentered(ctx, v, right - UI.textWidth(v, 14, true), cy, SET, 14, Theme.MID, true);
            return cy + SET;
        } else if (s instanceof ColorSetting c) {
            boolean open = openColors.contains(c);
            UI.textCentered(ctx, s.getName(), lx, cy, SET, 14.5f, Theme.LABEL, false);
            UI.round(ctx, right - 27, cy + 5, 27, SET - 10, 6, open ? Theme.withAlpha(Theme.MID, 0xC0) : 0x38FFFFFF);
            UI.round(ctx, right - 26, cy + 6, 25, SET - 12, 5, c.get());
            if (!open) return cy + SET;
            int sy = cy + SET + 2, px = lx;
            int[] picks = picks(c);
            for (int i = 0; i < picks.length; i++) {
                int col = picks[i];
                if ((c.get() & 0xFFFFFF) == (col & 0xFFFFFF)) UI.round(ctx, px - 2, sy - 2, PICK_SW + 4, PICK_SW + 4, 6, 0xFFF2F2F2);
                UI.round(ctx, px, sy, PICK_SW, PICK_SW, 5, col);
                px += PICK_STEP + (i == 0 ? 6 : 0);
            }
            double h = c.hue.get(), sat = c.saturation.get() / 100, bri = c.brightness.get() / 100;
            pickSlider(ctx, "H", c.hue, lx, right, sy + PICK_ROW, f -> ColorSetting.hueColor(360 * f), c.get());
            pickSlider(ctx, "S", c.saturation, lx, right, sy + PICK_ROW * 2, f -> ColorSetting.hsb(h, f, Math.max(0.35, bri)), c.get());
            pickSlider(ctx, "B", c.brightness, lx, right, sy + PICK_ROW * 3, f -> ColorSetting.hsb(h, sat, f), c.get());
            return cy + SET + PICK;
        }
        return cy;
    }

    private static int[] picks(ColorSetting c) {
        int[] picks = new int[ColorSetting.PRESETS.length + 1];
        picks[0] = c.defaultValue;
        System.arraycopy(ColorSetting.PRESETS, 0, picks, 1, ColorSetting.PRESETS.length);
        return picks;
    }

    private static int trackX(int lx) { return lx + 18; }
    private static int trackW(int lx, int right) { return right - 34 - trackX(lx); }

    private void pickSlider(DrawContext ctx, String label, ColorSetting.Channel ch, int lx, int right, int y, java.util.function.DoubleFunction<Integer> at, int now) {
        UI.textCentered(ctx, label, lx, y, PICK_ROW, 12.5f, Theme.SUB, true);
        String v = ch.display();
        UI.textCentered(ctx, v, right - UI.textWidth(v, 12, false), y, PICK_ROW, 12, Theme.LABEL, false);
        int tx = trackX(lx), tw = trackW(lx, right), th = 6, ty = y + (PICK_ROW - th) / 2, r = th / 2;
        UI.round(ctx, tx, ty, r * 2 + 2, th, r, at.apply(0));
        UI.round(ctx, tx + tw - r * 2 - 2, ty, r * 2 + 2, th, r, at.apply(1));
        int steps = 28;
        for (int i = 0; i < steps; i++) {
            int a0 = tx + r + (tw - 2 * r) * i / steps, a1 = tx + r + (tw - 2 * r) * (i + 1) / steps;
            UI.rect(ctx, a0, ty, Math.max(1, a1 - a0), th, at.apply((i + 0.5) / steps));
        }
        int kx = tx + Math.round(tw * (float) ((ch.get() - ch.getMin()) / (ch.getMax() - ch.getMin())));
        UI.circle(ctx, kx, ty + r, 6, 0xFFF2F2F2);
        UI.circle(ctx, kx, ty + r, 3, now);
    }

    static String keyName(int key) {
        if (key < 0) return "None";
        return InputUtil.Type.KEYSYM.createFromCode(key).getLocalizedText().getString();
    }

    private void slide(int mx) {
        double pct = Math.max(0, Math.min(1, (mx - slideX) / (double) slideW));
        sliding.set(sliding.getMin() + pct * (sliding.getMax() - sliding.getMin()));
    }

    public boolean mouseClicked(int mx, int my, int button, String filter, ClickGuiScreen screen) {
        if (UI.hovered(mx, my, x, y, W, HEADER)) {
            if (button == 0) { dragging = true; dragX = mx - x; dragY = my - y; }
            else if (button == 1) open = !open;
            return true;
        }
        if (!open || !UI.hovered(mx, my, x, y, W, height(filter))) return false;
        int top = y + HEADER;
        if (my < top || my >= top + viewHeight(filter)) return true;

        int cy = top - Math.round(scroll);
        for (Module m : visible(filter)) {
            if (UI.hovered(mx, my, x + PAD, cy, W - PAD * 2, ROW_H)) {
                if (button == 0) m.toggle();
                else if (button == 1) { if (!expanded.remove(m)) expanded.add(m); }
                else if (button == 2) screen.bindingModule = m;
                return true;
            }
            cy += ROW;
            // hit-test against what is actually on screen, including a settings list that is still sliding open
            float ex = UI.easeOutCubic(expandAnim.getOrDefault(m, 0f));
            if (ex <= 0.001f) continue;
            int shown = Math.round(settingsHeight(m) * ex), end = cy + shown;
            if (my >= cy && my < end && expanded.contains(m)) {
                int sy = cy + 4;
                for (Setting<?> s : m.getSettings()) {
                    int sh = rowHeight(s);
                    if (my >= sy && my < sy + sh) {
                        if (s instanceof ColorSetting c) { colorClick(c, mx, my, sy, button); return true; }
                        if (s instanceof BooleanSetting b) b.toggle();
                        else if (s instanceof ModeSetting md) md.cycle(button == 0);
                        else if (s instanceof NumberSetting n && button == 0) {
                            sliding = n; slideX = x + PAD + 26; slideW = W - PAD * 2 - 38; slide(mx);
                        }
                        return true;
                    }
                    sy += sh;
                }
                if (my >= sy && my < sy + SET) {
                    if (button == 1) m.setKey(-1); else screen.bindingModule = m;
                }
                return true;
            }
            cy = end;
        }
        return true;
    }

    /** A click on a colour row ({@code sy} is its top): open or close it, reset it, or use the picker under it. */
    private void colorClick(ColorSetting c, int mx, int my, int sy, int button) {
        if (my < sy + SET) {
            if (button == 1) c.reset();
            else if (button == 0 && !openColors.remove(c)) openColors.add(c);
            return;
        }
        if (button != 0) return;
        int lx = x + PAD + 26, right = x + W - PAD - 12, top = sy + SET + 2;
        if (my < top + PICK_ROW) {
            int px = lx;
            int[] picks = picks(c);
            for (int i = 0; i < picks.length; i++) {
                if (mx >= px - 2 && mx < px + PICK_SW + 2) { c.set(picks[i]); return; }
                px += PICK_STEP + (i == 0 ? 6 : 0);
            }
            return;
        }
        int row = (my - top - PICK_ROW) / PICK_ROW;
        ColorSetting.Channel ch = row <= 0 ? c.hue : row == 1 ? c.saturation : c.brightness;
        sliding = ch; slideX = trackX(lx); slideW = trackW(lx, right); slide(mx);
    }

    public void mouseReleased() { dragging = false; sliding = null; }
}
