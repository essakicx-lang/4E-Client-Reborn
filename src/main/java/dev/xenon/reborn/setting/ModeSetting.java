package dev.xenon.reborn.setting;

import java.util.List;

public class ModeSetting extends Setting<String> {
    private final List<String> modes;

    public ModeSetting(String name, String value, String... modes) { super(name, value); this.modes = List.of(modes); }

    public List<String> getModes() { return modes; }
    public boolean is(String m) { return value.equalsIgnoreCase(m); }

    public void cycle(boolean forward) {
        int i = modes.indexOf(value);
        i = forward ? (i + 1) % modes.size() : (i - 1 + modes.size()) % modes.size();
        value = modes.get(i);
    }

    @Override
    public void set(String v) { if (modes.contains(v)) value = v; }
}
