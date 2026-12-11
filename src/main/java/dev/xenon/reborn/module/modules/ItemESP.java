package dev.xenon.reborn.module.modules;

import dev.xenon.reborn.module.Category;
import dev.xenon.reborn.module.Module;
import dev.xenon.reborn.setting.BooleanSetting;
import dev.xenon.reborn.setting.NumberSetting;

/** Highlights dropped items and labels them with their name and count. */
public class ItemESP extends Module {
    public final NumberSetting range = add(new NumberSetting("Range", 24, 4, 64, 2));
    public final BooleanSetting boxes = add(new BooleanSetting("Boxes", true));
    public final BooleanSetting labels = add(new BooleanSetting("Labels", true));
    public final BooleanSetting rareOnly = add(new BooleanSetting("Valuables Only", false));

    public ItemESP() { super("ItemESP", "Outlines dropped items and shows what and how many they are.", Category.RENDER); }

    private static final java.util.Set<net.minecraft.item.Item> VALUABLE = java.util.Set.of(
            net.minecraft.item.Items.DIAMOND, net.minecraft.item.Items.DIAMOND_BLOCK, net.minecraft.item.Items.NETHERITE_INGOT,
            net.minecraft.item.Items.NETHERITE_SCRAP, net.minecraft.item.Items.NETHERITE_BLOCK, net.minecraft.item.Items.ANCIENT_DEBRIS,
            net.minecraft.item.Items.TOTEM_OF_UNDYING, net.minecraft.item.Items.ELYTRA, net.minecraft.item.Items.GOLDEN_APPLE,
            net.minecraft.item.Items.ENCHANTED_GOLDEN_APPLE, net.minecraft.item.Items.END_CRYSTAL, net.minecraft.item.Items.ENDER_PEARL,
            net.minecraft.item.Items.EMERALD, net.minecraft.item.Items.EMERALD_BLOCK, net.minecraft.item.Items.BEACON,
            net.minecraft.item.Items.NETHER_STAR, net.minecraft.item.Items.TRIDENT, net.minecraft.item.Items.MACE, net.minecraft.item.Items.SPAWNER);

    /** Items worth pointing out when "Valuables Only" is on. */
    public static boolean valuable(net.minecraft.item.ItemStack s) {
        return VALUABLE.contains(s.getItem()) || s.hasEnchantments() || s.getRarity() != net.minecraft.util.Rarity.COMMON
                || s.isIn(net.minecraft.registry.tag.ItemTags.SHULKER_BOXES);
    }

    /** Theme colour for normal items, the rarity colour for rare ones. */
    public static int color(net.minecraft.item.ItemStack s) {
        return switch (s.getRarity()) {
            case UNCOMMON -> 0xFFFFE066;
            case RARE -> 0xFF5CE1FF;
            case EPIC -> 0xFFD07CFF;
            default -> dev.xenon.reborn.util.Theme.LIGHT;
        };
    }

    /** The height the item is drawn at as it bobs (same formula as the vanilla item renderer), so boxes and labels move with it. */
    public static double bob(net.minecraft.entity.ItemEntity e, float td) {
        return net.minecraft.util.math.MathHelper.sin((e.age + td) / 10f + e.uniqueOffset) * 0.1f + 0.1f;
    }

    public boolean shows(net.minecraft.entity.ItemEntity e) {
        return !rareOnly.get() || valuable(e.getStack());
    }
}
