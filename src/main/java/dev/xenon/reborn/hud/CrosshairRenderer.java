package dev.xenon.reborn.hud;

import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.Crosshair;
import dev.xenon.reborn.util.Theme;
import dev.xenon.reborn.util.UI;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

public final class CrosshairRenderer {
    private CrosshairRenderer() {}

    public static HudElement wrap(HudElement vanilla) {
        return (ctx, tick) -> {
            Crosshair c = ModuleManager.get(Crosshair.class);
            MinecraftClient mc = MinecraftClient.getInstance();
            if (!c.isEnabled() || !mc.options.getPerspective().isFirstPerson()) { vanilla.render(ctx, tick); return; }
            UI.safe(ctx, "crosshair", () -> draw(ctx, c));
        };
    }

    private static void draw(DrawContext ctx, Crosshair c) {
        UI.begin(ctx, 1f);
        int cx = UI.width / 2, cy = UI.height / 2;
        int s = c.size.get().intValue() * 2, g = c.gap.get().intValue() * 2, t = 3;
        int col = Theme.MID, out = 0xB0000000;
        switch (c.style.get()) {
            case "Plus" -> {
                bar(ctx, cx - t / 2, cy - g - s, t, s, col, out);
                bar(ctx, cx - t / 2, cy + g + 1, t, s, col, out);
                bar(ctx, cx - g - s, cy - t / 2, s, t, col, out);
                bar(ctx, cx + g + 1, cy - t / 2, s, t, col, out);
            }
            case "Circle" -> {
                UI.circle(ctx, cx, cy, s + 2, out);
                UI.circle(ctx, cx, cy, s, col);
                UI.circle(ctx, cx, cy, s - 3, out);
                UI.circle(ctx, cx, cy, s - 4, 0x00000000);
            }
            default -> {}
        }
        if (c.dot.get() || c.style.is("Dot")) { UI.circle(ctx, cx, cy, 4, out); UI.circle(ctx, cx, cy, 3, col); }
        UI.end(ctx);
    }

    private static void bar(DrawContext ctx, int x, int y, int w, int h, int col, int out) {
        UI.rect(ctx, x - 1, y - 1, w + 2, h + 2, out);
        UI.rect(ctx, x, y, w, h, col);
    }
}
