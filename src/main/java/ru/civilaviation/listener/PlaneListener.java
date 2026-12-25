package ru.civilaviation.listener;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import ru.civilaviation.CivilAviationPlugin;
import ru.civilaviation.entity.PlaneInstance;
import ru.civilaviation.util.PlaneItems;

/** Посадка, спавн предметом, переключение шасси (F), заправка углём/лавой и чанки. */
public final class PlaneListener implements Listener {
    private final CivilAviationPlugin plugin;

    public PlaneListener(CivilAviationPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        PlaneInstance plane = plugin.manager().findByEntity(event.getRightClicked());
        if (plane == null) return;
        event.setCancelled(true);

        Player p = event.getPlayer();
        if (!p.hasPermission("civilaviation.use")) {
            p.sendMessage("§cНет прав на использование авиации.");
            return;
        }
        if (plugin.manager().findByPlayer(p) != null) return;

        ItemStack item = p.getInventory().getItemInMainHand();
        Material type = item.getType();
        if (p.isSneaking() && (type == Material.COAL || type == Material.CHARCOAL || type == Material.COAL_BLOCK || type == Material.LAVA_BUCKET)) {
            if (plane.fuel >= plane.spec.maxFuel()) {
                p.sendMessage("§7Баки уже полные (100%).");
                return;
            }
            boolean lava = type == Material.LAVA_BUCKET;
            double amt = lava ? plugin.getConfig().getDouble("settings.fuel-amount-lava", 100)
                    : (type == Material.COAL_BLOCK ? plugin.getConfig().getDouble("settings.fuel-amount-coal-block", 50)
                    : plugin.getConfig().getDouble("settings.fuel-amount-coal", 15));
            plugin.manager().refuel(plane, amt, lava);
            if (p.getGameMode() != GameMode.CREATIVE) {
                if (lava) p.getInventory().setItemInMainHand(new ItemStack(Material.BUCKET));
                else if (item.getAmount() <= 1) p.getInventory().setItemInMainHand(null);
                else item.setAmount(item.getAmount() - 1);
            }
            p.sendMessage("§6Заправлено: §f" + (int) Math.round(plane.fuel) + "%");
            return;
        }

        plugin.manager().board(p, plane);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        ItemStack item = event.getItem();
        String planeId = PlaneItems.getPlaneItemId(plugin, item);
        if (planeId == null) return;
        event.setCancelled(true);

        Player p = event.getPlayer();
        Location spawnLoc = event.getClickedBlock().getLocation().add(0.5, 1.0, 0.5);
        PlaneInstance created = plugin.manager().spawnPlane(planeId, spawnLoc, p.getLocation().getYaw(), p.getUniqueId(), p.getName());
        if (created == null) {
            p.sendMessage("§cНе удалось разместить самолёт (проверьте лимит или id модели).");
            return;
        }
        if (p.getGameMode() != GameMode.CREATIVE) {
            if (item.getAmount() <= 1) p.getInventory().setItemInMainHand(null);
            else item.setAmount(item.getAmount() - 1);
        }
        p.sendMessage("§aСамолёт подан на стоянку: §b" + created.spec.displayName());
    }

    @EventHandler
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        Player p = event.getPlayer();
        PlaneInstance plane = plugin.manager().findByPlayer(p);
        if (plane == null || !p.getUniqueId().equals(plane.pilotUuid)) return;
        event.setCancelled(true);
        plugin.manager().toggleGear(plane, p);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (plugin.manager().findByEntity(event.getEntity()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) { plugin.manager().disembark(event.getPlayer()); }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) { plugin.manager().disembark(event.getEntity()); }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        plugin.manager().handleChunkLoad(event.getWorld(), event.getChunk().getX(), event.getChunk().getZ());
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        plugin.manager().handleChunkUnload(event.getWorld(), event.getChunk().getX(), event.getChunk().getZ());
    }
}
