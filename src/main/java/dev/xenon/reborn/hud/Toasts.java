package dev.xenon.reborn.hud;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.Notifications;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.UI;
import net.minecraft.client.gui.DrawContext;

/** Bottom-right toggle toasts. Drawn inside UI.begin/end. */
public final class Toasts {
    private Toasts() {}
    private static final long LIFE = 2600, ANIM = 260;
    private static final java.util.Map<Notifications.Toast, Float> YS = new java.util.IdentityHashMap<>();

    public static void render(DrawContext ctx) {
        Notifications n = ModuleManager.get(Notifications.class);
        long now = System.currentTimeMillis();
        n.toasts.removeIf(t -> now - t.time() > LIFE);
        YS.keySet().retainAll(n.toasts);
        int w = 270, h = 58;
        float target = UI.height - 24 - h;
        for (int i = n.toasts.size() - 1; i >= 0; i--) {
            Notifications.Toast t = n.toasts.get(i);
            long age = now - t.time();
            float in = Math.min(1f, age / (float) ANIM), out = Math.min(1f, (LIFE - age) / (float) ANIM);
            float slide = easeOut(Math.min(in, out));
            // each toast glides to its slot when the stack above or below it changes
            Float cur = YS.get(t);
            float yy = cur == null ? target : UI.smooth(cur, target, 14f);
            YS.put(t, yy);
            int y = Math.round(yy);
            int x = (int) (UI.width - 20 - (w + 6) * slide);
            float prevA = UI.alpha;
            UI.alpha = prevA * Math.min(1f, slide * 1.3f);
            UI.shadow(ctx, x, y + 4, w, h, 12, 16, 0x70000000);
            UI.outlineRound(ctx, x, y, w, h, 12, Theme.PANEL_BORDER, Theme.PANEL_BG);
            UI.roundGradient(ctx, x + 12, y + 13, 32, 32, 8, Theme.LIGHT, Theme.DEEP);
            UI.icon(ctx, t.module().getCategory().icon, x + 18, y + 19, 20, Theme.ON_ACCENT);
            UI.text(ctx, t.module().getName(), x + 56, y + 12, 16, 0xFFFFFFFF, true);
            UI.text(ctx, t.text() != null ? t.text() : t.enabled() ? "Enabled" : "Disabled", x + 56, y + 33, 13, t.enabled() ? Theme.MID : Theme.SUB, false);
            float life = 1f - age / (float) LIFE;
            UI.round(ctx, x + 12, y + h - 5, (int) ((w - 24) * life), 2, 1, t.enabled() ? Theme.MID : 0xFF5A5B62);
            UI.alpha = prevA;
            target -= (h + 10) * Math.min(1f, out * 1.2f);
        }
    }

    private static float easeOut(float t) { return 1f - (1f - t) * (1f - t) * (1f - t); }
}
