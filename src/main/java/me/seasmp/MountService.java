package me.seasmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/** "Deniz Atı": 1.21.11 Nautilus'u üzerinde geçici, kişiye özel binek. */
final class MountService implements Listener {
    private final SeaSMP plugin;
    private final Map<UUID, Entity> mounts = new HashMap<>();

    MountService(SeaSMP plugin) {
        this.plugin = plugin;
    }

    void summon(Player p) {
        var d = plugin.data.get(p.getUniqueId());
        if (!plugin.worlds.isGame(p.getWorld()) || !p.isInWater()) {
            Util.msg(p, "&cBinek sadece oyun sularında, sudayken çağrılır.");
            return;
        }
        if (plugin.combat.tagged(p)) {
            Util.msg(p, "&cSavaştayken çağrılamaz.");
            return;
        }
        if (!d.mount) {
            long price = plugin.getConfig().getLong("mount.price", 7500);
            if (!plugin.data.take(p.getUniqueId(), price)) {
                Util.msg(p, "&cBinek fiyatı: " + price);
                return;
            }
            d.mount = true;
            plugin.data.save();
        }
        remove(p.getUniqueId());
        LivingEntity e = (LivingEntity) p.getWorld().spawnEntity(p.getLocation(), EntityType.NAUTILUS);
        e.setPersistent(false);
        e.getPersistentDataContainer().set(Keys.NPC, PersistentDataType.BYTE, (byte) 2);
        e.setCustomName(Util.c("&b" + p.getName() + "'in Deniz Atı"));
        if (e instanceof Ageable a) a.setAdult();
        if (e instanceof Tameable t) {
            t.setTamed(true);
            t.setOwner(p);
        }
        if (e.getEquipment() != null) e.getEquipment().setItem(EquipmentSlot.SADDLE, new ItemStack(Material.SADDLE));
        e.addPassenger(p);
        mounts.put(p.getUniqueId(), e);
    }

    void remove(UUID id) {
        Entity e = mounts.remove(id);
        if (e != null) e.remove();
    }

    void removeAll() {
        mounts.values().forEach(Entity::remove);
        mounts.clear();
    }

    private boolean isMount(Entity e) {
        Byte b = e.getPersistentDataContainer().get(Keys.NPC, PersistentDataType.BYTE);
        return b != null && b == 2;
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent e) {
        if (!isMount(e.getRightClicked())) return;
        // Eyer sökme, besleme, başkasının binmesi yok.
        e.setCancelled(true);
        if (e.getRightClicked() == mounts.get(e.getPlayer().getUniqueId())) {
            e.getRightClicked().addPassenger(e.getPlayer());
        }
    }

    @EventHandler
    public void onOpen(InventoryOpenEvent e) {
        if (e.getInventory().getHolder() instanceof Entity en && isMount(en)) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (isMount(e.getEntity())) {
            e.getDrops().clear();
            e.setDroppedExp(0);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        remove(e.getPlayer().getUniqueId());
    }
}
