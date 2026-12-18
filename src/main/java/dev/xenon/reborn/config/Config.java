package dev.xenon.reborn.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.xenon.reborn.XenonClient;
import dev.xenon.reborn.gui.ClickGuiScreen;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.setting.*;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path DIR = FabricLoader.getInstance().getConfigDir();
    private static final Path FILE = DIR.resolve("love-macros.json");
    /** Settings files of the versions before the Love Macros rename, newest first. */
    private static final Path[] OLD_FILES = { DIR.resolve("4e-client-reborn.json"), DIR.resolve("xenon-client-reborn.json") };

    private Config() {}

    public static final Path PROFILES = DIR.resolve("love-macros-configs");
    private static final Path[] OLD_PROFILES = { DIR.resolve("4e-configs"), DIR.resolve("xenon-configs") };

    /** Set when this launch carried settings over from a pre-rename file: a few defaults changed with the rename. */
    private static boolean fromOldName;

    /**
     * A file of the client's in the config folder. If it doesn't exist yet but one of {@code oldNames} (its name in
     * older versions) does, that one is copied over first, so nothing is lost across the rename.
     */
    public static Path dataFile(String name, String... oldNames) {
        Path p = DIR.resolve(name);
        if (!Files.exists(p)) for (String o : oldNames) {
            Path old = DIR.resolve(o);
            if (!Files.exists(old)) continue;
            try { Files.copy(old, p); } catch (Exception e) { XenonClient.LOGGER.warn("Could not copy {} to {}", o, name, e); }
            break;
        }
        return p;
    }

    public static void save() { write(FILE); }

    /** Saves the current setup as a named profile. */
    public static void saveProfile(String name) {
        String n = cleanName(name);
        if (n.isEmpty()) {
            int i = profiles().size() + 1;
            while (Files.exists(PROFILES.resolve("config-" + i + ".json"))) i++;
            n = "config-" + i;
        }
        write(PROFILES.resolve(n + ".json"));
        cache = null;
    }

    /** Profile names become file names: keep them to safe characters and away from names Windows reserves. */
    public static String cleanName(String name) {
        String n = name == null ? "" : name.replaceAll("[^A-Za-z0-9_\\- ]", "").trim();
        if (n.length() > 32) n = n.substring(0, 32).trim();
        if (n.matches("(?i)(con|prn|aux|nul|com[0-9]|lpt[0-9])")) n = n + "_";
        return n;
    }

    public static void loadProfile(String name) {
        Path p = PROFILES.resolve(cleanName(name) + ".json");
        if (!Files.exists(p)) return;
        for (Module m : ModuleManager.all()) if (m.isEnabled() && !(m instanceof dev.xenon.reborn.module.modules.ClickGui)) m.setEnabled(false);
        read(p);
        save();
    }

    public static void deleteProfile(String name) {
        try { Files.deleteIfExists(PROFILES.resolve(cleanName(name) + ".json")); } catch (Exception ignored) {}
        cache = null;
    }

    private static java.util.List<String> cache;
    private static long cacheTime;

    /** Saved profile names. Cached for a second so the GUI can ask every frame without touching the disk. */
    public static java.util.List<String> profiles() {
        long now = System.currentTimeMillis();
        if (cache != null && now - cacheTime < 1000) return cache;
        java.util.List<String> out = new java.util.ArrayList<>();
        if (Files.isDirectory(PROFILES)) try (var st = Files.list(PROFILES)) {
            st.filter(f -> f.getFileName().toString().endsWith(".json")).sorted()
                    .forEach(f -> { String n = f.getFileName().toString(); out.add(n.substring(0, n.length() - 5)); });
        } catch (Exception ignored) {}
        cache = java.util.Collections.unmodifiableList(out);
        cacheTime = now;
        return cache;
    }

    private static void write(Path file) {
        try {
            JsonObject root = new JsonObject();
            JsonObject mods = new JsonObject();
            for (Module m : ModuleManager.all()) {
                JsonObject o = new JsonObject();
                o.addProperty("enabled", m.isEnabled());
                o.addProperty("key", m.getKey());
                JsonObject s = new JsonObject();
                for (Setting<?> set : m.getSettings()) {
                    if (set instanceof BooleanSetting b) s.addProperty(set.getName(), b.get());
                    else if (set instanceof NumberSetting n) s.addProperty(set.getName(), n.get());
                    else if (set instanceof ModeSetting md) s.addProperty(set.getName(), md.get());
                    else if (set instanceof ColorSetting cs) s.addProperty(set.getName(), cs.hex());
                }
                o.add("settings", s);
                mods.add(m.getName(), o);
            }
            root.add("modules", mods);
            root.add("layout_v2", ClickGuiScreen.get().saveLayout());
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root));
        } catch (Exception e) {
            XenonClient.LOGGER.error("Failed to save the Love Macros config", e);
        }
    }

    /** Carries settings and saved profiles over from the 4E / Xenon named files of older versions. */
    private static void migrate() {
        try {
            if (!Files.exists(FILE)) for (Path old : OLD_FILES) {
                if (!Files.exists(old)) continue;
                Files.copy(old, FILE);
                fromOldName = true;
                break;
            }
            if (!Files.exists(PROFILES)) for (Path old : OLD_PROFILES) {
                if (!Files.isDirectory(old)) continue;
                Files.createDirectories(PROFILES);
                try (var files = Files.list(old)) {
                    for (Path f : (Iterable<Path>) files::iterator) Files.copy(f, PROFILES.resolve(f.getFileName().toString()));
                }
                break;
            }
        } catch (Exception e) {
            XenonClient.LOGGER.warn("Could not migrate old config", e);
        }
    }

    public static void load() {
        migrate();
        if (!Files.exists(FILE)) {
            // sensible first-launch defaults
            ModuleManager.byName("HUD").setEnabled(true);
            ModuleManager.byName("Notifications").setEnabled(true);
            return;
        }
        read(FILE);
        if (fromOldName) {
            // the Panel menu became the default with the rename: switch carried-over settings to it once
            // (the old "4E" theme no longer exists, so those settings already fall back to the Love theme)
            ModuleManager.get(dev.xenon.reborn.module.modules.ClickGui.class).style.set("Panel");
            save();
        }
    }

    private static void read(Path file) {
        try {
            JsonObject root = GSON.fromJson(Files.readString(file), JsonObject.class);
            JsonObject mods = root.getAsJsonObject("modules");
            if (mods != null) for (Map.Entry<String, JsonElement> e : mods.entrySet()) {
                Module m = ModuleManager.byName(e.getKey());
                if (m == null || !e.getValue().isJsonObject()) continue; // a module that no longer exists
                // one damaged entry only loses that module's settings, never the whole config
                try {
                    JsonObject o = e.getValue().getAsJsonObject();
                    if (o.has("key")) m.setKey(o.get("key").getAsInt());
                    JsonObject s = o.has("settings") && o.get("settings").isJsonObject() ? o.getAsJsonObject("settings") : null;
                    if (s != null) for (Setting<?> set : m.getSettings()) {
                        if (!s.has(set.getName())) continue;
                        try {
                            JsonElement v = s.get(set.getName());
                            if (set instanceof BooleanSetting b) b.set(v.getAsBoolean());
                            else if (set instanceof NumberSetting n) n.set(v.getAsDouble());
                            else if (set instanceof ModeSetting md) md.set(v.getAsString());
                            else if (set instanceof ColorSetting cs) { Integer c = ColorSetting.parse(v.getAsString()); if (c != null) cs.set(c); }
                        } catch (Exception bad) {
                            XenonClient.LOGGER.warn("Skipped bad value for {} > {}", m.getName(), set.getName());
                        }
                    }
                    if (o.has("enabled") && o.get("enabled").getAsBoolean()) m.setEnabled(true);
                } catch (Exception bad) {
                    XenonClient.LOGGER.warn("Skipped damaged config entry for {}", m.getName());
                }
            }
            if (root.has("layout_v2") && root.get("layout_v2").isJsonObject()) {
                try { ClickGuiScreen.get().loadLayout(root.getAsJsonObject("layout_v2")); }
                catch (Exception bad) { XenonClient.LOGGER.warn("Reset the ClickGUI layout, the saved one was damaged"); }
            }
        } catch (Exception e) {
            XenonClient.LOGGER.error("Failed to load the Love Macros config", e);
            // keep a copy of the unreadable file so the next save does not silently destroy it
            try { Files.copy(file, file.resolveSibling(file.getFileName() + ".broken"), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            catch (Exception ignored) {}
        }
    }
}
