package dev.xenon.reborn.module;

import dev.xenon.reborn.setting.Setting;
import net.minecraft.client.MinecraftClient;

import java.util.ArrayList;
import java.util.List;

public abstract class Module {
    protected static final MinecraftClient mc = MinecraftClient.getInstance();

    private final String name;
    private final String description;
    private final Category category;
    private final List<Setting<?>> settings = new ArrayList<>();
    private boolean enabled;
    private boolean visible = true; // shown in the arraylist
    private int key = -1;           // GLFW key code, -1 = none

    protected Module(String name, String description, Category category) {
        this.name = name; this.description = description; this.category = category;
    }

    protected <S extends Setting<?>> S add(S s) { settings.add(s); return s; }

    public void toggle() { setEnabled(!enabled); }

    public void setEnabled(boolean e) {
        if (e == enabled) return;
        enabled = e;
        try {
            if (e) onEnable(); else onDisable();
        } catch (Throwable t) {
            dev.xenon.reborn.XenonClient.LOGGER.error("{} failed to {}", name, e ? "enable" : "disable", t);
        }
    }

    private boolean tickFailed;

    /** Runs onTick, so one broken module can never take the game or the other modules down with it. */
    public final void safeTick() {
        try {
            onTick();
        } catch (Throwable t) {
            if (!tickFailed) dev.xenon.reborn.XenonClient.LOGGER.error("{} threw while ticking", name, t);
            tickFailed = true;
        }
    }

    public void onEnable() {}
    public void onDisable() {}
    public void onTick() {}

    /** Short info shown next to the name in the arraylist (e.g. the mode). */
    public String getSuffix() { return null; }

    public String getName() { return name; }
    public String getDescription() { return description; }
    public Category getCategory() { return category; }
    public List<Setting<?>> getSettings() { return settings; }
    public boolean isEnabled() { return enabled; }
    public boolean isVisible() { return visible; }
    public void setVisible(boolean v) { visible = v; }
    public int getKey() { return key; }
    public void setKey(int key) { this.key = key; }
}
