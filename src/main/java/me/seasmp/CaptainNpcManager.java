package me.seasmp;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** NMS'siz NPC: terracotta model + Interaction (tıklama) + TextDisplay (hologram). Varlıklar diske kaydedilmez. */
final class CaptainNpcManager implements Listener {
    private final SeaSMP plugin;
    private final File file;
    private final List<Entity> parts = new ArrayList<>();
    private Location home;

    CaptainNpcManager(SeaSMP plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "captain.yml");
    }

    void set(Location at) {
        home = at.clone();
        home.setPitch(0);
        YamlConfiguration y = new YamlConfiguration();
        y.set("world", home.getWorld().getName());
        y.set("x", home.getX());
        y.set("y", home.getY());
        y.set("z", home.getZ());
        y.set("yaw", home.getYaw());
        plugin.data.write(file, y.saveToString());
        remove();
        spawn();
    }

    void respawn() {
        if (file.exists()) {
            var y = YamlConfiguration.loadConfiguration(file);
            World w = Bukkit.getWorld(y.getString("world", ""));
            if (w != null) home = new Location(w, y.getDouble("x"), y.getDouble("y"), y.getDouble("z"), (float) y.getDouble("yaw"), 0);
        }
        remove();
        spawn();
    }

    /** Chunk boşalınca kalıcı olmayan varlıklar silinir; yüklenince tekrar doğar. */
    void ensureAlive() {
        if (home == null || home.getWorld() == null) return;
        if (!home.getWorld().isChunkLoaded(home.getBlockX() >> 4, home.getBlockZ() >> 4)) return;
        if (parts.isEmpty() || parts.stream().anyMatch(e -> !e.isValid())) {
            remove();
            spawn();
        }
    }

    private void spawn() {
        if (home == null || home.getWorld() == null) return;
        if (!home.getWorld().isChunkLoaded(home.getBlockX() >> 4, home.getBlockZ() >> 4)) return;
        Material coat = Material.matchMaterial(plugin.getConfig().getString("captain.coat", "BLUE_TERRACOTTA"));
        Material hat = Material.matchMaterial(plugin.getConfig().getString("captain.hat", "RED_TERRACOTTA"));
        parts.addAll(ModelBuilder.spawn(home, ModelBuilder.captain(
                coat == null ? Material.BLUE_TERRACOTTA : coat, hat == null ? Material.RED_TERRACOTTA : hat), 0));
        parts.add(home.getWorld().spawn(home, Interaction.class, i -> {
            i.setInteractionWidth(1.0f);
            i.setInteractionHeight(2.1f);
            i.setResponsive(true);
            i.setPersistent(false);
            i.getPersistentDataContainer().set(Keys.NPC, PersistentDataType.BYTE, (byte) 1);
        }));
        parts.add(home.getWorld().spawn(home.clone().add(0, 2.3, 0), TextDisplay.class, t -> {
            t.setText(Util.c(plugin.getConfig().getString("captain.hologram", "&6&lKAPTAN\n&7Sağ tıkla, denize açıl")));
            t.setBillboard(Display.Billboard.CENTER);
            t.setPersistent(false);
        }));
    }

    void remove() {
        parts.forEach(Entity::remove);
        parts.clear();
    }

    @EventHandler
    public void onClick(PlayerInteractEntityEvent e) {
        Byte kind = e.getRightClicked().getPersistentDataContainer().get(Keys.NPC, PersistentDataType.BYTE);
        if (e.getHand() != EquipmentSlot.HAND || kind == null || kind != 1) return;
        e.setCancelled(true);
        plugin.menus.open(e.getPlayer(), Menus.Type.KAPTAN);
    }
}
