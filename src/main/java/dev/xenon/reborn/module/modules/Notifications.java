package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;

import java.util.ArrayList;
import java.util.List;

public class Notifications extends Module {
    public final BooleanSetting chat = add(new BooleanSetting("Also In Chat", false));

    public record Toast(Module module, boolean enabled, long time, String text) {}
    public final List<Toast> toasts = new ArrayList<>();

    public Notifications() { super("Notifications", "Pops up a toast when you toggle a module with its key.", Category.XENON_PLUS); }

    /** A toast with custom text under the module's name (used for alerts like ChunkFinder). */
    public void alert(Module m, String text) {
        toasts.add(new Toast(m, true, System.currentTimeMillis(), text));
        while (toasts.size() > 5) toasts.remove(0);
    }

    public void push(Module m) {
        toasts.add(new Toast(m, m.isEnabled(), System.currentTimeMillis(), null));
        while (toasts.size() > 5) toasts.remove(0);
    }
}
