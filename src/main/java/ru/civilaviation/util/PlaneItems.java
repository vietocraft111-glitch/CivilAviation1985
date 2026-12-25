package ru.civilaviation.util;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import ru.civilaviation.model.PlaneModel;
import ru.civilaviation.model.PlaneSpec;

import java.util.List;

/** Предметы спавна самолётов для выдачи игрокам или покупки. */
public final class PlaneItems {
    public static final String KEY_PLANE_ID = "plane_item_id";

    private PlaneItems() {}

    public static NamespacedKey key(Plugin plugin, String name) {
        return new NamespacedKey(plugin, name);
    }

    @SuppressWarnings("deprecation")
    public static ItemStack createSpawnItem(Plugin plugin, PlaneSpec spec, PlaneModel model) {
        Material icon = spec.isProp() ? Material.IRON_SHOVEL : Material.ELYTRA;
        ItemStack stack = new ItemStack(icon);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            int seats = 1 + (model == null ? 0 : model.passengerSeats().size());
            meta.setDisplayName("§b" + spec.displayName() + " §7[" + spec.faction() + "]");
            meta.setLore(List.of(
                    "§7" + spec.description(),
                    "§eМест: §f1 пилот + " + (seats - 1) + " пасс.",
                    "§eКрейсерская скорость: §f" + (int) Math.round(spec.cruiseSpeed() * 20 * 3.6 * 4.5) + " км/ч (игр.)",
                    "§eПрочность: §a" + (int) spec.maxHp() + " HP",
                    "",
                    "§aПКМ по ВПП / земле — разместить самолёт"
            ));
            meta.getPersistentDataContainer().set(key(plugin, KEY_PLANE_ID), PersistentDataType.STRING, spec.id());
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public static String getPlaneItemId(Plugin plugin, ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        return meta.getPersistentDataContainer().get(key(plugin, KEY_PLANE_ID), PersistentDataType.STRING);
    }
}
