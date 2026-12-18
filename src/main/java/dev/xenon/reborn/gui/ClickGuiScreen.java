package dev.xenon.reborn.gui;

import com.google.gson.JsonObject;
import dev.xenon.reborn.config.Config;
import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.ClickGui;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.UI;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ClickGuiScreen extends Screen {
    private static ClickGuiScreen instance;
    private final List<Panel> panels = new ArrayList<>();
    Module bindingModule;
    String hoverDescription;
    private String search = "";
    private boolean skipChar;
    private long openedAt;
    private boolean positioned;
    private long closingAt = -1;

    private ClickGuiScreen() {
        super(Text.literal("Love Macros"));
        for (Category c : Category.values()) panels.add(new Panel(c));
    }

    public static ClickGuiScreen get() {
        if (instance == null) instance = new ClickGuiScreen();
        return instance;
    }

    @Override protected void init() { openedAt = System.currentTimeMillis(); closingAt = -1; skipChar = false; skipCharsUntil = openedAt + 120; }

    /** The key press that opened or closed the menu also arrives as a typed character: ignore it. */
    private long skipCharsUntil;

    private static double easeOut(double t) { t = Math.max(0, Math.min(1, t)); return 1 - Math.pow(1 - t, 4); }

    /** 0..1 open progress for an element delayed by {@code delay} ms (staggered intro, quick fade on close). */
    private float progress(long delay) {
        long now = System.currentTimeMillis();
        double open = easeOut((now - openedAt - delay) / 320.0);
        if (closingAt < 0) return (float) open;
        double close = 1 - Math.max(0, Math.min(1, (now - closingAt) / 140.0));
        return (float) Math.min(open, close * close);
    }

    @Override
    public void close() {
        if (closingAt < 0) closingAt = System.currentTimeMillis();
    }

    @Override public boolean shouldPause() { return false; }

    private float scale() { return ModuleManager.get(ClickGui.class).scale.get().floatValue(); }

    private int dx(double guiX) { return (int) UI.toDesign(guiX); }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (!ModuleManager.get(ClickGui.class).dim.get()) return;
        float p = progress(0);
        ctx.fillGradient(0, 0, width, height, Theme.withAlpha(0, (int) (0x50 * p)), Theme.withAlpha(0, (int) (0x78 * p)));
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (closingAt >= 0 && System.currentTimeMillis() - closingAt > 150) {
            closingAt = -1;
            super.close();
            return;
        }
        dev.xenon.reborn.util.Blur.capture();
        super.render(ctx, mouseX, mouseY, delta);
        ctx.createNewRootLayer(); // keep HUD text from drawing over the blurred panels
        UI.safe(ctx, "ClickGUI", () -> draw(ctx, mouseX, mouseY));
    }

    private void draw(DrawContext ctx, int mouseX, int mouseY) {
        UI.begin(ctx, scale());
        int mx = dx(mouseX), my = dx(mouseY);
        hoverDescription = null;

        // first open, or several new categories since the layout was saved: lay everything out afresh
        int unplaced = 0;
        for (Panel p : panels) if (!p.placed) unplaced++;
        if (!positioned || unplaced > 1) { defaultLayout(); positioned = true; }
        for (Panel p : panels) if (!p.placed) place(p); // e.g. a category added since the layout was saved
        for (Panel p : panels) p.clamp();               // the window may have shrunk since last time

        var m = ctx.getMatrices();
        float sp = progress(0);
        UI.alpha = sp;
        m.pushMatrix();
        m.translate(0, Math.round(-(1 - sp) * 18f));
        renderSearch(ctx);
        m.popMatrix();
        // one row under the search bar: key hints, swapped for the hovered module's description. It sits up here,
        // away from the hotbar, hearts and chat; the hints go behind the panels, the description in front.
        float hintA = progress(150);
        if (tipAnim < 0.999f) { UI.alpha = hintA * (1 - tipAnim); renderHints(ctx, 96); }
        String filter = search.toLowerCase(Locale.ROOT).trim();
        for (Panel p : panels) {
            if (!filter.isEmpty() && p.visible(filter).isEmpty()) continue;
            float pp = progress(40 + p.category.ordinal() * 45L);
            if (pp <= 0.01f) continue;
            UI.alpha = pp;
            m.pushMatrix();
            m.translate(0, Math.round((1 - pp) * 40f)); // panels rise into place one after another
            p.render(ctx, mx, my, filter, this);
            m.popMatrix();
        }
        String tip = bindingModule != null ? "Press a key to bind " + bindingModule.getName() + "  (Esc clears)" : hoverDescription;
        if (tip != null) lastTip = tip;
        tipAnim = UI.smooth(tipAnim, tip != null ? 1f : 0f, 18f);
        if (tipAnim > 0.001f && lastTip != null) {
            UI.alpha = hintA * tipAnim;
            int w = (int) UI.textWidth(lastTip, 14, false) + 28;
            int tx = (UI.width - w) / 2, ty = 93;
            UI.shadow(ctx, tx, ty + 2, w, 28, 8, 12, 0x60000000);
            UI.outlineRound(ctx, tx, ty, w, 28, 8, Theme.withAlpha(Theme.MID, 0x2A), Theme.surface(0xF0));
            UI.textCentered(ctx, lastTip, tx + 14, ty, 28, 14, Theme.LABEL, false);
        }
        UI.alpha = 1f;
        UI.end(ctx);
    }

    private float tipAnim;
    private String lastTip;

    /** First-run layout: one centred row, with the gaps tightened. Panels that don't fit go under the shortest column. */
    private void defaultLayout() {
        int n = panels.size(), gap = 24, avail = UI.width - 20;
        if (n * Panel.W + (n - 1) * gap > avail) gap = Math.max(8, (avail - n * Panel.W) / Math.max(1, n - 1));
        int cols = Math.max(1, Math.min(n, (avail + gap) / (Panel.W + gap)));
        int rowW = cols * Panel.W + (cols - 1) * gap, left = (UI.width - rowW) / 2;
        int[] bottom = new int[cols];
        java.util.Arrays.fill(bottom, 124);
        for (int i = 0; i < n; i++) {
            Panel p = panels.get(i);
            int col = i;
            if (i >= cols) { // the next panel goes wherever the columns end highest
                col = 0;
                for (int c = 1; c < cols; c++) if (bottom[c] < bottom[col]) col = c;
            }
            p.x = left + col * (Panel.W + gap);
            p.y = bottom[col];
            bottom[col] = p.y + p.height("") + 16;
            p.placed = true;
        }
    }

    /** Puts a panel that has no saved position into the first free column, next to the others. */
    private void place(Panel p) {
        List<Panel> others = new ArrayList<>();
        for (Panel o : panels) if (o != p && o.placed) others.add(o);
        List<Integer> spots = new ArrayList<>();
        spots.add(10);
        for (Panel o : others) { spots.add(o.x + Panel.W + 24); spots.add(o.x - Panel.W - 24); }
        spots.sort(null);
        for (int sx : spots) {
            if (sx < 0 || sx + Panel.W > UI.width) continue;
            boolean free = true;
            for (Panel o : others) if (sx < o.x + Panel.W + 8 && sx + Panel.W + 8 > o.x) { free = false; break; }
            if (!free) continue;
            Panel near = null;
            for (Panel o : others) if (near == null || Math.abs(o.x - sx) < Math.abs(near.x - sx)) near = o;
            p.x = sx;
            p.y = near != null ? near.y : 124;
            p.placed = true;
            return;
        }
        // no free column: put it in the middle, just under the search bar
        p.x = (UI.width - Panel.W) / 2;
        p.y = 124;
        p.placed = true;
    }

    private void renderSearch(DrawContext ctx) {
        int w = 494, h = 46, x = (UI.width - w) / 2, y = 40;
        UI.round(ctx, x - 2, y + 3, w + 4, h + 4, 14, 0x30000000);
        boolean active = !search.isEmpty();
        UI.shadow(ctx, x, y, w, h, 12, 24, Theme.withAlpha(Theme.MID, active ? 0x40 : 0x1C));
        ClickGui gui = ModuleManager.get(ClickGui.class);
        dev.xenon.reborn.util.Blur.rounded(ctx, x, y, w, h, 12, gui.blur.get().floatValue());
        UI.outlineRound(ctx, x, y, w, h, 12, active ? Theme.withAlpha(Theme.MID, 0x90) : Theme.withAlpha(Theme.MID, 0x34), Theme.surface(gui.glass()));
        UI.icon(ctx, "search", x + 16, y + 13, 20, active ? Theme.MID : 0xFFB5B6BD);
        boolean empty = search.isEmpty();
        float end = UI.textCentered(ctx, empty ? "Search modules..." : search, x + 46, y, h, 17,
                empty ? 0xFF7C7D85 : 0xFFF0F0F0, false);
        if ((System.currentTimeMillis() / 500) % 2 == 0) UI.rect(ctx, empty ? x + 46 : (int) end + 1, y + 13, 1, 20, 0xFFE0E0E0);
        dev.xenon.reborn.util.Logo.draw(ctx, x + w - 42, y + 12, 24 * dev.xenon.reborn.util.Logo.ASPECT, 24);
    }

    private void renderHints(DrawContext ctx, int y) {
        String[][] hints = {{"LMB", "toggle"}, {"RMB", "settings"}, {"MMB", "bind"}, {"Drag", "move panel"}, {"Scroll", "scroll"}, {"Esc", "close"}};
        float total = 0;
        for (String[] h : hints) total += UI.textWidth(h[0], 13, true) + 12 + 7 + UI.textWidth(h[1], 13, false) + 26;
        float x = (UI.width - total + 26) / 2f;
        // one glass pill behind the hints so they stay readable over a bright sky as well as dark caves
        ClickGui gui = ModuleManager.get(ClickGui.class);
        int px = Math.round(x) - 10, pw = Math.round(total - 26) + 20;
        dev.xenon.reborn.util.Blur.rounded(ctx, px, y - 4, pw, 30, 10, gui.blur.get().floatValue());
        UI.outlineRound(ctx, px, y - 4, pw, 30, 10, Theme.withAlpha(Theme.MID, 0x22), Theme.surface(gui.glass()));
        for (String[] h : hints) {
            int kw = (int) UI.textWidth(h[0], 13, true) + 12;
            UI.round(ctx, (int) x, y, kw, 22, 4, 0x2EFFFFFF);
            UI.textCentered(ctx, h[0], x + 6, y, 22, 13, 0xFFEDEDED, true);
            x += kw + 7;
            x = UI.textCentered(ctx, h[1], x, y, 22, 13, Theme.SUB, false) + 26;
        }
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (bindingModule != null) bindingModule = null;
        int mx = dx(click.x()), my = dx(click.y());
        String filter = search.toLowerCase(Locale.ROOT).trim();
        for (int i = panels.size() - 1; i >= 0; i--) {
            Panel p = panels.get(i);
            if (!filter.isEmpty() && p.visible(filter).isEmpty()) continue;
            if (p.mouseClicked(mx, my, click.button(), filter, this)) {
                panels.remove(i); panels.add(p); // bring to front
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseReleased(Click click) {
        for (Panel p : panels) p.mouseReleased();
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        int x = dx(mx), y = dx(my);
        String filter = search.toLowerCase(Locale.ROOT).trim();
        for (int i = panels.size() - 1; i >= 0; i--) {
            Panel p = panels.get(i);
            if (p.open && p.over(x, y, filter) && !p.overHeader(x, y)) { p.scroll(v, filter); return true; }
        }
        // over empty space: move the whole layout, as far as every header stays on screen
        int d = (int) (v * 30), lo = Integer.MIN_VALUE, hi = Integer.MAX_VALUE;
        for (Panel p : panels) { lo = Math.max(lo, -p.y); hi = Math.min(hi, UI.height - Panel.HEADER - p.y); }
        if (lo <= hi) d = Math.max(lo, Math.min(hi, d));
        for (Panel p : panels) p.y += d;
        return true;
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (skipChar || System.currentTimeMillis() < skipCharsUntil) { skipChar = false; return true; }
        if (bindingModule == null && input.isValidChar() && search.length() < 32) { search += input.asString(); return true; }
        return super.charTyped(input);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int k = input.key();
        if (bindingModule != null) {
            bindingModule.setKey(k == GLFW.GLFW_KEY_ESCAPE || k == GLFW.GLFW_KEY_DELETE || k == GLFW.GLFW_KEY_BACKSPACE ? -1 : k);
            bindingModule = null;
            skipChar = true; // the same key press also arrives as a typed character
            return true;
        }
        skipChar = false;
        if (k == GLFW.GLFW_KEY_BACKSPACE && !search.isEmpty()) { search = search.substring(0, search.length() - 1); return true; }
        if (k == GLFW.GLFW_KEY_ESCAPE && !search.isEmpty()) { search = ""; return true; }
        // the press that opened the menu is also delivered to it, so ignore the toggle key for a moment
        if (k == ModuleManager.get(ClickGui.class).getKey()) {
            if (System.currentTimeMillis() - openedAt > 150) close();
            skipCharsUntil = System.currentTimeMillis() + 120;
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void removed() { Config.save(); }

    public JsonObject saveLayout() {
        JsonObject o = new JsonObject();
        if (!positioned) return o;
        for (Panel p : panels) {
            if (!p.placed) continue; // never laid out yet (the menu wasn't opened since it was added): place it on open
            JsonObject j = new JsonObject();
            j.addProperty("x", p.x); j.addProperty("y", p.y); j.addProperty("open", p.open);
            o.add(p.category.name(), j);
        }
        return o;
    }

    public void loadLayout(JsonObject o) {
        for (Panel p : panels) {
            if (!o.has(p.category.name())) continue;
            JsonObject j = o.getAsJsonObject(p.category.name());
            p.x = j.get("x").getAsInt(); p.y = j.get("y").getAsInt(); p.open = !j.has("open") || j.get("open").getAsBoolean();
            p.placed = true;
            positioned = true;
        }
    }
}
