package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.module.ModuleManager;
import dev.xenon.reborn.setting.BooleanSetting;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Counts totem pops per player and announces them. */
public class PopCounter extends Module {
    public final BooleanSetting chat = add(new BooleanSetting("Chat", true));
    public final BooleanSetting toast = add(new BooleanSetting("Toast", true));
    public final BooleanSetting visual = add(new BooleanSetting("Pop Burst", true));
    private final Map<UUID, Integer> pops = new HashMap<>();
    private Object lastWorld;

    public PopCounter() { super("PopCounter", "Counts how many totems each player has popped.", Category.COMBAT); }

    public int pops(PlayerEntity p) { return pops.getOrDefault(p.getUuid(), 0); }

    public void onPop(PlayerEntity p) {
        int n = pops.merge(p.getUuid(), 1, Integer::sum);
        String name = p.getName().getString();
        String msg = name + " popped " + n + (n == 1 ? " totem" : " totems");
        if (chat.get() && mc.inGameHud != null)
            mc.inGameHud.getChatHud().addMessage(Text.literal("[4E] ").formatted(Formatting.GOLD).append(Text.literal(msg).formatted(Formatting.WHITE)));
        if (toast.get()) ModuleManager.get(Notifications.class).alert(this, msg);
        if (visual.get()) dev.xenon.reborn.hud.Effects.popBurst(p);
    }

    /** Counts start again on a new server or world. */
    @Override public void onTick() {
        if (mc.world != lastWorld) { pops.clear(); lastWorld = mc.world; }
    }

    /** A player who died starts again from zero. */
    public void onDeath(PlayerEntity p) { pops.remove(p.getUuid()); }
}
