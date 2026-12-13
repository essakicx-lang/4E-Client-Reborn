package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.block.*;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.WorldEvents;

import java.util.*;

/**
 * Marks things happening where you can't see them, worked out from what the server already tells your game:
 * the sounds it sends you, blocks breaking, someone else's mining progress, chests opening and pistons moving.
 * Each find gets a box, a tracer and a label, and fades out after a while.
 */
public class HiddenESP extends Module {
    public final BooleanSetting mining = add(new BooleanSetting("Mining", true));
    public final BooleanSetting building = add(new BooleanSetting("Building", true));
    public final BooleanSetting storage = add(new BooleanSetting("Chests & Stations", true));
    public final BooleanSetting players = add(new BooleanSetting("Steps & Doors", true));
    public final BooleanSetting redstone = add(new BooleanSetting("Redstone", true));
    public final BooleanSetting explosions = add(new BooleanSetting("Explosions", true));
    public final BooleanSetting mobs = add(new BooleanSetting("Mobs", false));
    public final BooleanSetting onlyHidden = add(new BooleanSetting("Only Hidden", true));
    public final NumberSetting range = add(new NumberSetting("Range", 96, 16, 160, 8));
    public final NumberSetting fadeAfter = add(new NumberSetting("Fade After", 30, 5, 120, 5));
    public final BooleanSetting tracers = add(new BooleanSetting("Tracers", true));
    public final BooleanSetting labels = add(new BooleanSetting("Labels", true));
    public final BooleanSetting sound = add(new BooleanSetting("Sound", true));

    public HiddenESP() { super("HiddenESP", "Marks hidden mining, building, chests, doors and footsteps from what the server sends.", Category.RENDER); }

    public enum Kind {
        MINING("Mining", 0xFFFF6A3D, true), BUILDING("Building", 0xFF4DD2FF, true), STORAGE("Chest", 0xFFF2A23A, true),
        PLAYER("Player", 0xFFB59CFF, false), REDSTONE("Redstone", 0xFF7CE07A, false), EXPLOSION("Explosion", 0xFFFF4D57, true),
        MOB("Mob", 0xFF9AA0A8, false);

        public final String label;
        public final int color;
        final boolean alert; // worth a sound when it shows up
        Kind(String label, int color, boolean alert) { this.label = label; this.color = color; this.alert = alert; }
    }

    /** One spot with something going on. {@code point} is where it happened, for sounds that are not on a block. */
    public static final class Find {
        public final Kind kind;
        public final BlockPos pos;
        public Vec3d point;
        public String what;
        public final long first;
        public long last;
        public int count = 1;
        public int progress = -1; // someone else's mining, 0..9

        Find(Kind kind, BlockPos pos, Vec3d point, String what, long now) {
            this.kind = kind; this.pos = pos; this.point = point; this.what = what; this.first = now; this.last = now;
        }

        /** 1 while fresh, easing to 0 over the last third of its life. */
        public float fade(long now, long life) {
            float age = (now - last) / (float) life;
            return age >= 1 ? 0 : age < 0.66f ? 1 : 1 - (age - 0.66f) / 0.34f;
        }
    }

    private final Map<Long, Find> finds = new LinkedHashMap<>();
    private long lastSound;
    private Object world;

    public Collection<Find> finds() { return finds.values(); }
    public long life() { return (long) (fadeAfter.get() * 1000); }

    @Override public void onDisable() { finds.clear(); }

    @Override public void onTick() {
        if (mc.world != world) { finds.clear(); world = mc.world; }
        long now = System.currentTimeMillis(), life = life();
        finds.values().removeIf(f -> now - f.last > life);
    }

    private boolean on(Kind k) {
        return switch (k) {
            case MINING -> mining.get(); case BUILDING -> building.get(); case STORAGE -> storage.get();
            case PLAYER -> players.get(); case REDSTONE -> redstone.get(); case EXPLOSION -> explosions.get(); case MOB -> mobs.get();
        };
    }

    /** Records something seen at {@code point} (on block {@code pos}). Main thread only. */
    public void report(Kind kind, BlockPos pos, Vec3d point, String what) {
        if (!isEnabled() || mc.player == null || mc.world == null || !on(kind)) return;
        Vec3d eye = mc.player.getEyePos();
        double d = eye.distanceTo(point);
        if (d > range.get() || d < 2.5) return; // too far, or just you
        if (onlyHidden.get() && visible(eye, pos, point)) return;
        long now = System.currentTimeMillis();
        // steps and mob noises move around: one marker per 2-block cell, so a walk leaves a trail and not a smear
        BlockPos cell = kind == Kind.PLAYER || kind == Kind.MOB ? new BlockPos(pos.getX() >> 1 << 1, pos.getY() >> 1 << 1, pos.getZ() >> 1 << 1) : pos;
        long key = cell.asLong() * 31 + kind.ordinal();
        Find f = finds.get(key);
        if (f != null) {
            f.last = now; f.count++; f.what = what; f.point = point;
            finds.remove(key); finds.put(key, f); // newest last
            return;
        }
        finds.put(key, new Find(kind, pos, point, what, now));
        while (finds.size() > 400) finds.remove(finds.keySet().iterator().next());
        if (sound.get() && kind.alert && now - lastSound > 4000) {
            lastSound = now;
            mc.getSoundManager().play(PositionedSoundInstance.ui(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.5f, 0.35f));
        }
    }

    /** Can you see it from where you are? The first block in the way decides. */
    private boolean visible(Vec3d eye, BlockPos pos, Vec3d point) {
        BlockHitResult hit = mc.world.raycast(new RaycastContext(eye, point, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    // ------------------------------------------------------------------ what the server sends

    /** A sound played somewhere in the world. */
    public void onSound(Identifier id, SoundCategory cat, double x, double y, double z) {
        if (!isEnabled()) return;
        String p = id.getPath();
        Vec3d at = new Vec3d(x, y, z);
        BlockPos pos = BlockPos.ofFloored(at);
        Kind k = null;
        String what = null;
        if (p.startsWith("block.")) {
            String b = name(p.substring(6, p.lastIndexOf('.') > 6 ? p.lastIndexOf('.') : p.length()));
            if (p.endsWith(".break")) { k = Kind.MINING; what = b + " broken"; }
            else if (p.endsWith(".place")) { k = Kind.BUILDING; what = b + " placed"; }
            else if (p.endsWith(".step") || p.endsWith(".fall")) { k = Kind.PLAYER; what = "footsteps"; }
            else if (p.contains("chest") || p.contains("barrel") || p.contains("shulker_box")) { k = Kind.STORAGE; what = b + (p.endsWith("close") ? " closed" : " opened"); }
            else if (p.contains("door") || p.contains("fence_gate")) { k = Kind.PLAYER; what = b + (p.endsWith("close") ? " closed" : " opened"); }
            else if (p.contains("anvil") || p.contains("smithing") || p.contains("grindstone") || p.contains("enchantment_table")
                    || p.contains("brewing_stand") || p.contains("crafter") || p.contains("loom") || p.contains("cartography")) { k = Kind.STORAGE; what = b + " used"; }
            else if (p.contains("piston") || p.contains("dispenser") || p.contains("lever") || p.contains("button")
                    || p.contains("pressure_plate") || p.contains("note_block") || p.contains("comparator") || p.contains("tripwire")) { k = Kind.REDSTONE; what = b; }
        } else if (p.startsWith("entity.generic.explode") || p.equals("entity.tnt.primed") || p.startsWith("entity.wind_charge")) {
            k = Kind.EXPLOSION; what = p.contains("primed") ? "TNT lit" : "explosion";
        } else if (p.startsWith("entity.player.") || p.startsWith("item.") || p.equals("entity.item.pickup") || p.equals("entity.experience_orb.pickup")
                || p.startsWith("entity.firework_rocket") || p.startsWith("entity.ender_pearl")) {
            k = Kind.PLAYER; what = "player";
        } else if (p.startsWith("entity.") && (cat == SoundCategory.HOSTILE || cat == SoundCategory.NEUTRAL)) {
            String[] parts = p.split("\\.");
            k = Kind.MOB; what = parts.length > 1 ? name(parts[1]) : "mob";
        }
        if (k != null) report(k, pos, at, what);
    }

    /** Block events: chest lids, pistons, note blocks, bells. */
    public void onBlockEvent(BlockPos pos, Block block, int type, int data) {
        if (!isEnabled()) return;
        Vec3d c = pos.toCenterPos();
        if ((block instanceof ChestBlock || block instanceof EnderChestBlock || block instanceof ShulkerBoxBlock) && type == 1)
            report(Kind.STORAGE, pos, c, name(Registries.BLOCK.getId(block).getPath()) + (data > 0 ? " open" : " closed"));
        else if (block instanceof PistonBlock) report(Kind.REDSTONE, pos, c, "piston");
        else if (block instanceof NoteBlock) report(Kind.REDSTONE, pos, c, "note block");
        else if (block instanceof BellBlock) report(Kind.PLAYER, pos, c, "bell rung");
    }

    /** World events: a block broken (with its particles), dispensers, anvils, grindstones. */
    public void onWorldEvent(int id, BlockPos pos, int data) {
        if (!isEnabled()) return;
        Vec3d c = pos.toCenterPos();
        if (id == WorldEvents.BLOCK_BROKEN) {
            BlockState st = Block.getStateFromRawId(data);
            report(Kind.MINING, pos, c, name(Registries.BLOCK.getId(st.getBlock()).getPath()) + " broken");
        } else if (id == WorldEvents.DISPENSER_DISPENSES || id == WorldEvents.DISPENSER_FAILS || id == WorldEvents.DISPENSER_LAUNCHES_PROJECTILE) {
            report(Kind.REDSTONE, pos, c, "dispenser");
        } else if (id == WorldEvents.ANVIL_USED || id == WorldEvents.GRINDSTONE_USED || id == WorldEvents.SMITHING_TABLE_USED) {
            report(Kind.STORAGE, pos, c, id == WorldEvents.ANVIL_USED ? "anvil used" : id == WorldEvents.GRINDSTONE_USED ? "grindstone used" : "smithing table used");
        }
    }

    /** Someone else's block-breaking progress. */
    public void onBreaking(int entityId, BlockPos pos, int progress) {
        if (!isEnabled() || mc.player == null || entityId == mc.player.getId() || mc.world == null) return;
        if (progress < 0 || progress > 9) return;
        report(Kind.MINING, pos, pos.toCenterPos(), "mining " + name(Registries.BLOCK.getId(mc.world.getBlockState(pos).getBlock()).getPath()));
        Find f = finds.get(pos.asLong() * 31 + Kind.MINING.ordinal());
        if (f != null) f.progress = progress;
    }

    /** "deepslate_diamond_ore" -> "deepslate diamond ore". */
    private static String name(String path) { return path.replace('_', ' '); }
}
