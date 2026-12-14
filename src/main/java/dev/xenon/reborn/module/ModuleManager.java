package dev.xenon.reborn.module;

import dev.xenon.reborn.module.modules.*;

import java.util.ArrayList;
import java.util.List;

public final class ModuleManager {
    private static final List<Module> MODULES = new ArrayList<>();

    private ModuleManager() {}

    public static void init() {
        // Combat
        MODULES.add(new AutoCrystal());
        MODULES.add(new AnchorMacro());
        MODULES.add(new AutoTotem());
        MODULES.add(new TriggerBot());
        MODULES.add(new ShieldBreaker());
        MODULES.add(new PopCounter());
        MODULES.add(new AutoDoubleHand());
        // Utilities
        MODULES.add(new AutoSprint());
        MODULES.add(new AutoTool());
        MODULES.add(new AutoEat());
        MODULES.add(new FastPlace());
        MODULES.add(new ChestStealer());
        MODULES.add(new GuiMove());
        MODULES.add(new FreeLook());
        MODULES.add(new Freecam());
        MODULES.add(new AutoRespawn());
        MODULES.add(new HoleESP());
        // Render: seeing things through walls
        MODULES.add(new PlayerESP());
        MODULES.add(new ItemESP());
        MODULES.add(new StorageESP());
        MODULES.add(new BlockESP());
        MODULES.add(new Xray());
        MODULES.add(new StashFinder());
        MODULES.add(new HiddenESP());
        MODULES.add(new Zoom());
        MODULES.add(new NoRender());
        // Visuals: effects and looks
        MODULES.add(new Shockwave());
        MODULES.add(new JumpCircles());
        MODULES.add(new Trails());
        MODULES.add(new TargetESP());
        MODULES.add(new HitParticles());
        MODULES.add(new KillEffects());
        MODULES.add(new DamageNumbers());
        MODULES.add(new Hitmarker());
        MODULES.add(new Halo());
        MODULES.add(new Fireflies());
        MODULES.add(new BlockOverlay());
        MODULES.add(new Crosshair());
        MODULES.add(new ViewModel());
        // World: sky, light, weather and your path
        MODULES.add(new TimeChanger());
        MODULES.add(new Weather());
        MODULES.add(new Fullbright());
        MODULES.add(new Fog());
        MODULES.add(new Ambience());
        MODULES.add(new Breadcrumbs());
        // HUD
        MODULES.add(new Hud());
        MODULES.add(new ArrayListModule());
        MODULES.add(new TargetHud());
        MODULES.add(new Keystrokes());
        MODULES.add(new PotionHud());
        MODULES.add(new Speedometer());
        MODULES.add(new SessionTimer());
        MODULES.add(new Notifications());
        // Basefinding
        MODULES.add(new ChunkFinder());
        MODULES.add(new CaveAnalyzer());
        MODULES.add(new OreSim());
        // Donut
        MODULES.add(new StreamerMode());
        MODULES.add(new AntiAFK());
        MODULES.add(new AdminList());
        // 4E+
        MODULES.add(new ClickGui());
        MODULES.add(new DiscordRPC());
    }

    public static List<Module> all() { return MODULES; }

    public static List<Module> byCategory(Category c) {
        List<Module> out = new ArrayList<>();
        for (Module m : MODULES) if (m.getCategory() == c) out.add(m);
        return out;
    }

    @SuppressWarnings("unchecked")
    public static <T extends Module> T get(Class<T> type) {
        for (Module m : MODULES) if (type.isInstance(m)) return (T) m;
        throw new IllegalArgumentException(type.getName());
    }

    public static Module byName(String name) {
        for (Module m : MODULES) if (m.getName().equalsIgnoreCase(name)) return m;
        return null;
    }
}
