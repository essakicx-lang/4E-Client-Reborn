package dev.xenon.reborn;

import dev.xenon.reborn.config.Config;
import dev.xenon.reborn.gui.ClickGuiScreen;
import dev.xenon.reborn.hud.XenonHud;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.module.modules.Notifications;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


public class XenonClient implements ClientModInitializer {
    public static final String MOD_ID = "lovemacros";
    public static final Logger LOGGER = LoggerFactory.getLogger("Love Macros");
    public static final Identifier LOGO = Identifier.of(MOD_ID, "textures/logo.png");
    public static String VERSION = "1.0.0";

    @Override
    public void onInitializeClient() {
        FabricLoader.getInstance().getModContainer(MOD_ID).ifPresent(c ->
                VERSION = c.getMetadata().getVersion().getFriendlyString().split("\\+")[0]);
        ModuleManager.init();
        ClickGuiScreen.get();
        Config.load();

        HudElementRegistry.addLast(Identifier.of(MOD_ID, "hud"), (ctx, tick) -> dev.xenon.reborn.util.UI.safe(ctx, "HUD", () -> XenonHud.render(ctx, tick)));
        HudElementRegistry.replaceElement(net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.CROSSHAIR,
                dev.xenon.reborn.hud.CrosshairRenderer::wrap);
        // PotionHUD can stand in for the vanilla effect icons in the top right
        HudElementRegistry.replaceElement(net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.STATUS_EFFECTS, vanilla -> (ctx, tick) -> {
            var ph = dev.xenon.reborn.module.ModuleManager.get(dev.xenon.reborn.module.modules.PotionHud.class);
            if (!(ph.isEnabled() && ph.hideVanilla.get())) vanilla.render(ctx, tick);
        });
        net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.AFTER_ENTITIES.register(ctx -> guard("world rendering", () -> dev.xenon.reborn.hud.WorldOverlay.render(ctx)));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        // ".admin ..." and ".oresim ..." chat commands stay on this side: never sent to the server
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.ALLOW_CHAT.register(msg -> {
            String low = msg.trim().toLowerCase(java.util.Locale.ROOT);
            try { if (dev.xenon.reborn.module.modules.AdminList.command(msg)) return false; }
            catch (Throwable t) { failed("staff list command", t); if (low.startsWith(".admin")) return false; }
            try { if (dev.xenon.reborn.module.modules.OreSim.command(msg)) return false; }
            catch (Throwable t) { failed("OreSim command", t); if (low.startsWith(".oresim")) return false; }
            return true;
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> Config.save());
        LOGGER.info("Love Macros {} loaded", VERSION);
    }

    /** "[Love Macros] " in the client's pink, put in front of every chat message the client writes. */
    public static net.minecraft.text.MutableText prefix() {
        return Text.literal("[").formatted(Formatting.DARK_GRAY)
                .append(Text.literal("\u2764 Love Macros").formatted(Formatting.LIGHT_PURPLE))
                .append(Text.literal("] ").formatted(Formatting.DARK_GRAY));
    }

    /** Called from KeyboardMixin for every key press while no screen is open. */
    public static void onKeyPress(int key) {
        MinecraftClient mc = MinecraftClient.getInstance();
        for (Module m : ModuleManager.all()) {
            if (m.getKey() != key) continue;
            m.toggle();
            Notifications n = ModuleManager.get(Notifications.class);
            if (n.isEnabled() && m != ModuleManager.get(dev.xenon.reborn.module.modules.ClickGui.class)) n.push(m);
            if (mc.player != null && n.isEnabled() && n.chat.get() && m.isVisible()) {
                mc.inGameHud.getChatHud().addMessage(dev.xenon.reborn.XenonClient.prefix()
                        .append(Text.literal(m.getName() + " ").formatted(Formatting.WHITE))
                        .append(m.isEnabled() ? Text.literal("enabled").formatted(Formatting.GREEN)
                                : Text.literal("disabled").formatted(Formatting.GRAY)));
            }
        }
    }

    private void tick(MinecraftClient mc) {
        guard("effects", () -> dev.xenon.reborn.hud.Effects.tick(mc));
        guard("chunk scanner", () -> dev.xenon.reborn.util.ChunkScanner.tick(mc));
        guard("chunk alerts", () -> ModuleManager.get(dev.xenon.reborn.module.modules.ChunkFinder.class).checkAlerts());
        if (mc.player != null) for (Module m : ModuleManager.all()) if (m.isEnabled()) m.safeTick();
    }

    private static final java.util.Set<String> FAILED = new java.util.HashSet<>();

    /** Runs a piece of client work, logging the first failure of each kind instead of crashing the game. */
    public static void guard(String what, Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            failed(what, t);
        }
    }

    public static void failed(String what, Throwable t) {
        if (FAILED.add(what)) LOGGER.error("Love Macros: {} failed (further errors from it are not logged)", what, t);
    }
}
