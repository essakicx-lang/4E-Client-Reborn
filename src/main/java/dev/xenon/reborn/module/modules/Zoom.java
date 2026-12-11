package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class Zoom extends Module {
    public final NumberSetting factor = add(new NumberSetting("Factor", 4, 2, 10, 0.5));
    private float current = 1f;

    public Zoom() { super("Zoom", "Hold C to zoom in, like a spyglass.", Category.RENDER); }

    public boolean holding() {
        return isEnabled() && mc.currentScreen == null && InputUtil.isKeyPressed(mc.getWindow(), GLFW.GLFW_KEY_C);
    }

    /** Smoothly eased zoom multiplier, called every frame from the FOV mixin. */
    private long lastFrame = -1;

    public float apply(float fov) {
        float target = holding() ? factor.get().floatValue() : 1f;
        // getFov runs several times a frame, so only step the animation once per frame
        if (lastFrame != dev.xenon.reborn.util.UI.frameId) {
            lastFrame = dev.xenon.reborn.util.UI.frameId;
            current = dev.xenon.reborn.util.UI.smooth(current, target, 16f);
        }
        return fov / current;
    }
}
