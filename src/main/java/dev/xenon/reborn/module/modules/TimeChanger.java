package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;

/** Sets the time of day on your screen only: the sky, sun, moon and light change, the server's clock doesn't. */
public class TimeChanger extends Module {
    public final NumberSetting time = add(new NumberSetting("Time", 18000, 0, 24000, 250));
    public final BooleanSetting cycle = add(new BooleanSetting("Keep Moving", false));
    public final NumberSetting speed = add(new NumberSetting("Speed", 1, 0.25, 20, 0.25));

    /** Read by the world while drawing: the time to show, or -1 to leave it alone. */
    public static volatile long override = -1;
    private double moving;

    public TimeChanger() { super("TimeChanger", "Sets the time of day on your screen only.", Category.WORLD); }

    @Override public void onEnable() { moving = time.get(); override = (long) moving; }
    @Override public void onDisable() { override = -1; }

    @Override public void onTick() {
        if (cycle.get()) moving = (moving + speed.get()) % 24000;
        else moving = time.get();
        override = (long) moving;
    }

    @Override public String getSuffix() {
        if (cycle.get()) return "Cycle"; // a ticking clock would keep moving this line around the arraylist
        long t = time.get().longValue() % 24000;
        int h = (int) ((t / 1000 + 6) % 24), m = (int) (t % 1000 * 60 / 1000);
        return String.format(java.util.Locale.ROOT, "%02d:%02d", h, m);
    }
}
