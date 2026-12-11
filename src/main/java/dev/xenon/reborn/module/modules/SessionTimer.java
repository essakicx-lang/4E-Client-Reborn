package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;

public class SessionTimer extends Module {
    private long start = System.currentTimeMillis();
    public SessionTimer() { super("SessionTimer", "Shows how long you have been playing this session.", Category.DONUT); }
    @Override public void onEnable() { start = System.currentTimeMillis(); }
    public String elapsed() {
        long s = (System.currentTimeMillis() - start) / 1000;
        return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
    }
}
