package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.gui.ClickGuiScreen;
import dev.xenon.reborn.gui.PanelGuiScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.ingame.*;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

/** Keeps you moving while inventories and menus are open. */
public class GuiMove extends Module {
    public GuiMove() { super("GuiMove", "Lets you walk and jump with menus open.", Category.UTILITIES); }

    @Override public void onTick() {
        var s = mc.currentScreen;
        if (s == null || s instanceof ChatScreen || s instanceof AbstractSignEditScreen || s instanceof AnvilScreen
                || s instanceof BookEditScreen || s instanceof CreativeInventoryScreen || s instanceof ClickGuiScreen || s instanceof PanelGuiScreen
                || s.getFocused() instanceof TextFieldWidget) return;
        KeyBinding[] keys = {mc.options.forwardKey, mc.options.backKey, mc.options.leftKey, mc.options.rightKey,
                mc.options.jumpKey, mc.options.sprintKey};
        for (KeyBinding k : keys) {
            if (k.boundKey.getCategory() != InputUtil.Type.KEYSYM) continue;
            k.setPressed(InputUtil.isKeyPressed(mc.getWindow(), k.boundKey.getCode()));
        }
    }
}
