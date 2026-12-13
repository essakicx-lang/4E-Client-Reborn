package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;
import net.minecraft.block.*;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Properties;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.WorldEvents;

import java.util.*;

/**
 * Marks things happening where you can't see them, worked out from what the server already tells your game:
 * the sounds it sends you, blocks breaking, someone else's mining progress, chests opening and pistons moving.
 * Each find gets a box, a tracer and a label, and fades out after a while. Where the block is known it is also drawn
 * see-through in place, so a hidden piston or furnace looks like one. Deep underground it also watches for blocks
 * changing behind solid rock and for mobs and items that sit inside it. Your own clicks are left out.
 */
public class HiddenESP extends Module {
    public final BooleanSetting mining = add(new BooleanSetting("Mining", true));
    public final BooleanSetting building = add(new BooleanSetting("Building", true));
    public final BooleanSetting storage = add(new BooleanSetting("Chests & Stations", true));
    public final BooleanSetting players = add(new BooleanSetting("Steps & Doors", true));
    public final BooleanSetting redstone = add(new BooleanSetting("Redstone", true));
    public final BooleanSetting explosions = add(new BooleanSetting("Explosions", true));
    public final BooleanSetting mobs = add(new BooleanSetting("Mobs", false));
    public final BooleanSetting hiddenBlocks = add(new BooleanSetting("Hidden Blocks", true));
    public final BooleanSetting inRock = add(new BooleanSetting("Inside Rock", true));
    public final BooleanSetting onlyHidden = add(new BooleanSetting("Only Hidden", true));
    public final NumberSetting range = add(new NumberSetting("Range", 96, 16, 160, 8));
    public final NumberSetting fadeAfter = add(new NumberSetting("Fade After", 30, 5, 300, 5));
    public final BooleanSetting models = add(new BooleanSetting("Block Models", true));
    public final BooleanSetting tracers = add(new BooleanSetting("Tracers", true));
    public final BooleanSetting labels = add(new BooleanSetting("Labels", true));
    public final BooleanSetting sound = add(new BooleanSetting("Sound", true));

    public HiddenESP() { super("HiddenESP", "Marks hidden mining, chests, redstone and buried blocks, drawn through walls.", Category.RENDER); }

    public enum Kind {
        MINING("Mining", 0xFFFF6A3D, true), BUILDING("Building", 0xFF4DD2FF, true), STORAGE("Chest", 0xFFF2A23A, true),
        PLAYER("Player", 0xFFB59CFF, false), REDSTONE("Redstone", 0xFF7CE07A, false), EXPLOSION("Explosion", 0xFFFF4D57, true),
        MOB("Mob", 0xFF9AA0A8, false), HIDDEN("Hidden Block", 0xFFE45CFF, true), IN_ROCK("Inside Rock", 0xFFFFD84D, true);

        public final String label;
        public final int color;
        final boolean alert; // worth a sound when it shows up
        Kind(String label, int color, boolean alert) { this.label = label; this.color = color; this.alert = alert; }
    }

    /** One spot with something going on. {@code point} is where it happened, for sounds that are not on a block. */
    public static final class Find {
        public final Kind kind;
        public BlockPos pos;
        public Vec3d point;
        public String what;
        public final long first;
        public long last;
        public long ping; // last real activity, for the flash; a mob still stuck in rock keeps the find alive without it
        public int count = 1;
        public int progress = -1; // someone else's mining, 0..9
        public BlockState ghost; // the block to draw see-through, when we know it
        public Box area; // the entity's box, for things inside rock

        Find(Kind kind, BlockPos pos, Vec3d point, String what, long now) {
            this.kind = kind; this.pos = pos; this.point = point; this.what = what; this.first = now; this.last = now; this.ping = now;
        }

        /** Marks a whole block, rather than a spot in the air. */
        public boolean onBlock() {
            return area == null && (ghost != null || kind != Kind.PLAYER && kind != Kind.MOB && kind != Kind.IN_ROCK);
        }

        /** The block model to draw, or null when it has none (chests and signs are drawn by their own renderers). */
        public BlockState model() {
            return ghost != null && ghost.getRenderType() == BlockRenderType.MODEL ? ghost : null;
        }

        /** 1 while fresh, easing to 0 over the last third of its life. */
        public float fade(long now, long life) {
            float age = (now - last) / (float) life;
            return age >= 1 ? 0 : age < 0.66f ? 1 : 1 - (age - 0.66f) / 0.34f;
        }
    }

    private final Map<Long, Find> finds = new LinkedHashMap<>();
    private final Map<Long, Integer> pending = new HashMap<>(); // block changes waiting a moment before they count
    private final ArrayDeque<long[]> clicks = new ArrayDeque<>(); // {pos, time} of your own clicks and digs
    private final Set<Integer> ownDrops = new HashSet<>(), checkedDrops = new HashSet<>();
    private long lastSound;
    private int ticks;
    private Object world;

    public Collection<Find> finds() { return finds.values(); }
    public long life() { return (long) (fadeAfter.get() * 1000); }

    @Override public void onDisable() { reset(); }

    private void reset() { finds.clear(); pending.clear(); clicks.clear(); ownDrops.clear(); checkedDrops.clear(); }

    @Override public void onTick() {
        if (mc.world != world) { reset(); world = mc.world; }
        if (mc.world == null || mc.player == null) return;
        ticks++;
        long now = System.currentTimeMillis(), life = life();
        finds.values().removeIf(f -> now - f.last > life);
        while (!clicks.isEmpty() && now - clicks.peekFirst()[1] > CLICK_MS) clicks.pollFirst();
        if (!pending.isEmpty()) settleChanges(now);
        if (inRock.get() && ticks % 5 == 0) scanInRock(now);
        if (ticks % 5 == 0) followChanges();
    }

    /** A changed block keeps showing what is there now: a piston head that pulled back is no longer drawn. */
    private void followChanges() {
        for (Find f : finds.values()) {
            if (f.kind != Kind.HIDDEN || !mc.world.isChunkLoaded(f.pos.getX() >> 4, f.pos.getZ() >> 4)) continue;
            BlockState st = mc.world.getBlockState(f.pos);
            f.ghost = built(st) ? st : null;
        }
    }

    private boolean on(Kind k) {
        return switch (k) {
            case MINING -> mining.get(); case BUILDING -> building.get(); case STORAGE -> storage.get();
            case PLAYER -> players.get(); case REDSTONE -> redstone.get(); case EXPLOSION -> explosions.get(); case MOB -> mobs.get();
            case HIDDEN -> hiddenBlocks.get(); case IN_ROCK -> inRock.get();
        };
    }

    /** Records something seen at {@code point} (on block {@code pos}). Main thread only. */
    public void report(Kind kind, BlockPos pos, Vec3d point, String what) { report(kind, pos, point, what, null, false); }

    /**
     * Same, with the block it is about when known. {@code sure} means the state came from the block itself (a block
     * event or update) and replaces a guess made from a sound.
     */
    public void report(Kind kind, BlockPos pos, Vec3d point, String what, BlockState ghost, boolean sure) {
        if (!isEnabled() || mc.player == null || mc.world == null || !on(kind)) return;
        Vec3d eye = mc.player.getEyePos();
        double d = eye.distanceTo(point);
        if (d > range.get() || d < 2.5) return; // too far, or just you
        long now = System.currentTimeMillis();
        // your own doing; block changes reach a little further (a lever, the block it powers, a piston, its head)
        if (clickedNear(pos, now, kind == Kind.HIDDEN ? 3 : 2)) return;
        if (onlyHidden.get() && visible(eye, pos, point)) return;
        // steps and mob noises move around: one marker per 2-block cell, so a walk leaves a trail and not a smear
        boolean moving = ghost == null && (kind == Kind.PLAYER || kind == Kind.MOB);
        BlockPos cell = moving ? new BlockPos(pos.getX() >> 1 << 1, pos.getY() >> 1 << 1, pos.getZ() >> 1 << 1) : pos;
        Find f = track(cell.asLong() * 31 + kind.ordinal(), kind, pos.toImmutable(), point, what, now, true);
        if (ghost != null && (f.ghost == null || sure)) f.ghost = ghost;
    }

    /** Adds or refreshes the find under {@code key}. {@code fresh} is new activity there, which bumps its count and flash. */
    private Find track(long key, Kind kind, BlockPos pos, Vec3d point, String what, long now, boolean fresh) {
        Find f = finds.get(key);
        if (f != null) {
            f.last = now; f.what = what; f.point = point;
            if (fresh) { f.count++; f.ping = now; }
            finds.remove(key); finds.put(key, f); // newest last
            return f;
        }
        f = new Find(kind, pos, point, what, now);
        finds.put(key, f);
        while (finds.size() > 400) finds.remove(finds.keySet().iterator().next());
        if (sound.get() && kind.alert && now - lastSound > 4000) {
            lastSound = now;
            mc.getSoundManager().play(PositionedSoundInstance.ui(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.5f, 0.35f));
        }
        return f;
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
        BlockState ghost = blockOfSound(p);
        if (k == null && ghost != null) { k = Kind.STORAGE; what = name(Registries.BLOCK.getId(ghost.getBlock()).getPath()); }
        if (k != null) report(k, pos, at, what, ghost, false);
    }

    /** Block events: chest lids, pistons, note blocks, bells. */
    public void onBlockEvent(BlockPos pos, Block block, int type, int data) {
        if (!isEnabled()) return;
        Vec3d c = pos.toCenterPos();
        BlockState st = block.getDefaultState();
        if ((block instanceof ChestBlock || block instanceof EnderChestBlock || block instanceof ShulkerBoxBlock) && type == 1)
            report(Kind.STORAGE, pos, c, name(Registries.BLOCK.getId(block).getPath()) + (data > 0 ? " open" : " closed"), st, true);
        else if (block instanceof PistonBlock) {
            if (data >= 0 && data < 6 && st.contains(Properties.FACING)) st = st.with(Properties.FACING, Direction.byIndex(data));
            report(Kind.REDSTONE, pos, c, "piston", st, true);
        }
        else if (block instanceof NoteBlock) report(Kind.REDSTONE, pos, c, "note block", st, true);
        else if (block instanceof BellBlock) report(Kind.PLAYER, pos, c, "bell rung", st, true);
    }

    /** World events: a block broken (with its particles), dispensers, anvils, grindstones. */
    public void onWorldEvent(int id, BlockPos pos, int data) {
        if (!isEnabled()) return;
        Vec3d c = pos.toCenterPos();
        if (id == WorldEvents.BLOCK_BROKEN) {
            BlockState st = Block.getStateFromRawId(data);
            report(Kind.MINING, pos, c, name(Registries.BLOCK.getId(st.getBlock()).getPath()) + " broken", st.isAir() ? null : st, true);
        } else if (id == WorldEvents.DISPENSER_DISPENSES || id == WorldEvents.DISPENSER_FAILS || id == WorldEvents.DISPENSER_LAUNCHES_PROJECTILE) {
            report(Kind.REDSTONE, pos, c, "dispenser", Blocks.DISPENSER.getDefaultState(), false);
        } else if (id == WorldEvents.ANVIL_USED || id == WorldEvents.GRINDSTONE_USED || id == WorldEvents.SMITHING_TABLE_USED) {
            Block b = id == WorldEvents.ANVIL_USED ? Blocks.ANVIL : id == WorldEvents.GRINDSTONE_USED ? Blocks.GRINDSTONE : Blocks.SMITHING_TABLE;
            report(Kind.STORAGE, pos, c, name(Registries.BLOCK.getId(b).getPath()) + " used", b.getDefaultState(), false);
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

    // ------------------------------------------------------------------ blocks changing behind rock

    /**
     * A block about to change, from a block update. Called before the change lands, so the world still has the old
     * state. Only deep down, and only for built blocks: rock, ore, air and liquids changing is the world, not a base.
     */
    public void onBlockChange(BlockPos pos, BlockState now) {
        if (!isEnabled() || !hiddenBlocks.get() || mc.world == null || pos.getY() >= 0 || pending.size() >= 50_000) return;
        BlockState was = mc.world.getBlockState(pos);
        if (was == now || was.isAir() || !built(now)) return;
        pending.putIfAbsent(pos.asLong(), ticks);
    }

    /** Half a second on, whatever is still a built block and walled in by solid blocks on all six sides counts. */
    private void settleChanges(long now) {
        List<BlockPos> ready = new ArrayList<>();
        for (Iterator<Map.Entry<Long, Integer>> it = pending.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, Integer> e = it.next();
            if (ticks - e.getValue() < 10) continue;
            it.remove();
            ready.add(BlockPos.fromLong(e.getKey()));
        }
        for (BlockPos pos : ready) {
            if (!mc.world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) continue;
            BlockState st = mc.world.getBlockState(pos);
            if (!built(st) || open(pos)) continue;
            report(Kind.HIDDEN, pos, pos.toCenterPos(), name(Registries.BLOCK.getId(st.getBlock()).getPath()), st, true);
        }
    }

    /** Touches air or liquid on any side. */
    private boolean open(BlockPos pos) {
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (Direction d : Direction.values()) {
            BlockState n = mc.world.getBlockState(m.set(pos, d));
            if (n.isAir() || !n.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ mobs and items inside rock

    private static final long ENTITY_KEY = 0x7EE0_0000_0000_0000L;

    /** Deep down, anything whose feet and middle are both inside plain rock is in a space your game is not shown. */
    private void scanInRock(long now) {
        if (checkedDrops.size() > 20_000) { checkedDrops.clear(); ownDrops.clear(); }
        for (Entity e : mc.world.getEntities()) {
            if (e == mc.player || e == mc.player.getVehicle() || e.isRemoved() || e.getY() >= 0) continue;
            if (e instanceof ItemEntity || e instanceof ExperienceOrbEntity) {
                // drops from your own digging are yours, not a find
                if (checkedDrops.add(e.getId()) && clickedNear(e.getBlockPos(), now, 3)) ownDrops.add(e.getId());
                if (ownDrops.contains(e.getId())) continue;
            }
            Box box = e.getBoundingBox();
            if (!rock(mc.world.getBlockState(e.getBlockPos())) || !rock(mc.world.getBlockState(BlockPos.ofFloored(box.getCenter())))) continue;
            Vec3d at = box.getCenter();
            if (mc.player.getEyePos().distanceTo(at) > range.get()) continue;
            Find f = track(ENTITY_KEY | e.getId(), Kind.IN_ROCK, e.getBlockPos(), at, e.getName().getString() + " in rock", now, false);
            f.pos = e.getBlockPos();
            f.area = box;
        }
    }

    // ------------------------------------------------------------------ your own clicks

    private static final long CLICK_MS = 3000;

    /** You clicked, used or started digging the block at {@code pos}. */
    public void onOwnClick(BlockPos pos) {
        if (!isEnabled() || pos == null) return;
        long now = System.currentTimeMillis(), key = pos.asLong();
        long[] last = clicks.peekLast();
        if (last != null && last[0] == key && now - last[1] < 250) { last[1] = now; return; } // digging repeats every tick
        clicks.addLast(new long[]{key, now});
        while (clicks.size() > 256) clicks.pollFirst();
    }

    private boolean clickedNear(BlockPos pos, long now, int r) {
        for (long[] c : clicks) {
            if (now - c[1] > CLICK_MS) continue;
            int x = BlockPos.unpackLongX(c[0]), y = BlockPos.unpackLongY(c[0]), z = BlockPos.unpackLongZ(c[0]);
            if (Math.abs(x - pos.getX()) <= r && Math.abs(y - pos.getY()) <= r && Math.abs(z - pos.getZ()) <= r) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ blocks

    /** Plain rock and ore: what the deep world is made of. */
    private static final Set<Block> ROCK = Set.of(
            Blocks.STONE, Blocks.DEEPSLATE, Blocks.TUFF, Blocks.GRAVEL, Blocks.BEDROCK, Blocks.ANDESITE, Blocks.DIORITE,
            Blocks.GRANITE, Blocks.DIRT, Blocks.CALCITE, Blocks.SMOOTH_BASALT,
            Blocks.COAL_ORE, Blocks.IRON_ORE, Blocks.COPPER_ORE, Blocks.GOLD_ORE, Blocks.REDSTONE_ORE, Blocks.EMERALD_ORE,
            Blocks.LAPIS_ORE, Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_COAL_ORE, Blocks.DEEPSLATE_IRON_ORE,
            Blocks.DEEPSLATE_COPPER_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.DEEPSLATE_REDSTONE_ORE,
            Blocks.DEEPSLATE_EMERALD_ORE, Blocks.DEEPSLATE_LAPIS_ORE, Blocks.DEEPSLATE_DIAMOND_ORE);

    private static boolean rock(BlockState s) { return ROCK.contains(s.getBlock()); }

    /** Something placed or made, rather than rock, air, liquid or fire. */
    private static boolean built(BlockState s) {
        if (s.isAir() || rock(s) || !s.getFluidState().isEmpty() && s.getBlock() instanceof FluidBlock) return false;
        Block b = s.getBlock();
        return b != Blocks.BUBBLE_COLUMN && b != Blocks.FIRE && b != Blocks.SOUL_FIRE;
    }

    /** Block sounds are named after the block ("block.piston.extend"), apart from the shared stone/wood/etc. sets. */
    private static final Map<String, Block> SOUND_BLOCKS = new HashMap<>();
    static {
        Object[] pairs = {
                "piston", Blocks.PISTON, "note_block", Blocks.NOTE_BLOCK, "composter", Blocks.COMPOSTER,
                "wooden_trapdoor", Blocks.OAK_TRAPDOOR, "iron_trapdoor", Blocks.IRON_TRAPDOOR, "copper_trapdoor", Blocks.COPPER_TRAPDOOR,
                "bamboo_wood_trapdoor", Blocks.BAMBOO_TRAPDOOR, "cherry_wood_trapdoor", Blocks.CHERRY_TRAPDOOR, "nether_wood_trapdoor", Blocks.CRIMSON_TRAPDOOR,
                "wooden_door", Blocks.OAK_DOOR, "iron_door", Blocks.IRON_DOOR, "copper_door", Blocks.COPPER_DOOR,
                "bamboo_wood_door", Blocks.BAMBOO_DOOR, "cherry_wood_door", Blocks.CHERRY_DOOR, "nether_wood_door", Blocks.CRIMSON_DOOR,
                "fence_gate", Blocks.OAK_FENCE_GATE, "bamboo_wood_fence_gate", Blocks.BAMBOO_FENCE_GATE,
                "cherry_wood_fence_gate", Blocks.CHERRY_FENCE_GATE, "nether_wood_fence_gate", Blocks.CRIMSON_FENCE_GATE,
                "lever", Blocks.LEVER, "stone_button", Blocks.STONE_BUTTON, "wooden_button", Blocks.OAK_BUTTON,
                "stone_pressure_plate", Blocks.STONE_PRESSURE_PLATE, "wooden_pressure_plate", Blocks.OAK_PRESSURE_PLATE,
                "metal_pressure_plate", Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE, "tripwire", Blocks.TRIPWIRE_HOOK, "comparator", Blocks.COMPARATOR,
                "chest", Blocks.CHEST, "ender_chest", Blocks.ENDER_CHEST, "barrel", Blocks.BARREL, "shulker_box", Blocks.SHULKER_BOX,
                "crafter", Blocks.CRAFTER, "dispenser", Blocks.DISPENSER, "furnace", Blocks.FURNACE, "blastfurnace", Blocks.BLAST_FURNACE,
                "smoker", Blocks.SMOKER, "campfire", Blocks.CAMPFIRE, "brewing_stand", Blocks.BREWING_STAND, "beehive", Blocks.BEEHIVE,
                "bell", Blocks.BELL, "beacon", Blocks.BEACON, "conduit", Blocks.CONDUIT, "respawn_anchor", Blocks.RESPAWN_ANCHOR,
                "portal", Blocks.NETHER_PORTAL, "sculk_sensor", Blocks.SCULK_SENSOR, "sculk_shrieker", Blocks.SCULK_SHRIEKER,
                "sculk_catalyst", Blocks.SCULK_CATALYST, "copper_bulb", Blocks.COPPER_BULB, "redstone_torch", Blocks.REDSTONE_TORCH,
                "anvil", Blocks.ANVIL, "grindstone", Blocks.GRINDSTONE, "smithing_table", Blocks.SMITHING_TABLE,
                "trial_spawner", Blocks.TRIAL_SPAWNER, "vault", Blocks.VAULT, "spawner", Blocks.SPAWNER,
                "end_portal_frame", Blocks.END_PORTAL_FRAME, "lodestone", Blocks.LODESTONE, "chiseled_bookshelf", Blocks.CHISELED_BOOKSHELF,
                "decorated_pot", Blocks.DECORATED_POT, "hopper", Blocks.HOPPER, "enchantment_table", Blocks.ENCHANTING_TABLE,
                "lectern", Blocks.LECTERN, "loom", Blocks.LOOM, "cartography_table", Blocks.CARTOGRAPHY_TABLE};
        for (int i = 0; i < pairs.length; i += 2) SOUND_BLOCKS.put((String) pairs[i], (Block) pairs[i + 1]);
    }

    /** The block a "block.<name>.<action>" sound is about, or null for the shared sets (stone, wood, ...). */
    private static BlockState blockOfSound(String path) {
        if (!path.startsWith("block.")) return null;
        int dot = path.lastIndexOf('.');
        if (dot <= 6) return null;
        String b = path.substring(6, dot);
        Block block = SOUND_BLOCKS.get(b);
        if (block == null) {
            if (b.endsWith("_trapdoor")) block = Blocks.OAK_TRAPDOOR;
            else if (b.endsWith("_door")) block = Blocks.OAK_DOOR;
            else if (b.endsWith("_fence_gate")) block = Blocks.OAK_FENCE_GATE;
            else if (b.endsWith("_button")) block = Blocks.STONE_BUTTON;
            else if (b.endsWith("_pressure_plate")) block = Blocks.STONE_PRESSURE_PLATE;
        }
        return block == null ? null : block.getDefaultState();
    }

    /** "deepslate_diamond_ore" -> "deepslate diamond ore". */
    private static String name(String path) { return path.replace('_', ' '); }
}
