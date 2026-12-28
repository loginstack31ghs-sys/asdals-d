package me.seasmp;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.inventory.InventoryType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.*;

final class CombatQuitListener implements Listener {
    private final SeaSMP plugin;
    private final Set<UUID> exempt = new HashSet<>();

    CombatQuitListener(SeaSMP plugin) {
        this.plugin = plugin;
    }

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        if (damager instanceof Tameable t && t.getOwner() instanceof Player p) return p;
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p) return p;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Player a = attacker(e.getDamager());
        if (a != null && a != victim) {
            boolean safe = plugin.worlds.inSafeZone(victim.getLocation()) || plugin.worlds.inSafeZone(a.getLocation());
            // Zaten savaşan limana kaçarak kurtulamaz.
            if (safe && !(plugin.combat.tagged(victim) && plugin.combat.tagged(a))) {
                e.setCancelled(true);
                return;
            }
            plugin.combat.tag(victim);
            plugin.combat.tag(a);
        } else if (e.getDamager().getPersistentDataContainer().has(Keys.TEMP)) {
            plugin.combat.tag(victim); // boss ve minyonlar
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKick(PlayerKickEvent e) {
        String reason = e.getReason().toLowerCase(Locale.ROOT);
        for (String s : plugin.getConfig().getStringList("combat.exempt-kick-reasons")) {
            if (reason.contains(s.toLowerCase(Locale.ROOT))) exempt.add(e.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        boolean kickedByServer = exempt.remove(p.getUniqueId());
        boolean punish = plugin.combat.tagged(p) && !plugin.shuttingDown && !kickedByServer
                && !p.isDead() && plugin.worlds.isGame(p.getWorld());
        plugin.combat.clear(p);
        if (punish) executeLogout(p);
        plugin.combat.lastSafe.remove(p.getUniqueId());
    }

    private void executeLogout(Player p) {
        Location at = safeDrop(p);
        World w = at.getWorld();
        List<ItemStack> loot = new ArrayList<>();
        collect(loot, p.getInventory().getContents()); // 36 slot + zırh + offhand
        collect(loot, new ItemStack[]{p.getItemOnCursor()});
        InventoryView view = p.getOpenInventory();
        if (view.getTopInventory().getType() == InventoryType.CRAFTING) {
            // 2x2 üretim gözü de saklama yeri olarak kullanılamaz.
            ItemStack[] grid = view.getTopInventory().getContents();
            for (int i = 1; i < grid.length; i++) collect(loot, new ItemStack[]{grid[i]});
            view.getTopInventory().clear();
        }
        int xp = Math.min(100, p.getLevel() * 7);
        // Önce envanteri sil ve diske yaz, sonra düşür: çökme olursa sonuç kayıp olur, dupe olmaz.
        p.getInventory().clear();
        p.setItemOnCursor(null);
        p.setLevel(0);
        p.setExp(0);
        var d = plugin.data.get(p.getUniqueId());
        d.combatLogged = true;
        plugin.data.save();
        p.saveData();
        w.getChunkAt(at);
        for (ItemStack it : loot) {
            Item drop = w.dropItem(at, it);
            drop.setVelocity(new org.bukkit.util.Vector(0, 0.05, 0));
        }
        if (xp > 0) ((ExperienceOrb) w.spawnEntity(at, EntityType.EXPERIENCE_ORB)).setExperience(xp);
        log(p.getName() + " " + p.getUniqueId() + " " + w.getName() + " " + Util.key(at) + " stack=" + loot.size());
        org.bukkit.Bukkit.broadcastMessage(Util.c("&c" + p.getName() + " savaştan kaçtı ve denize gömüldü!"));
    }

    private static void collect(List<ItemStack> out, ItemStack[] items) {
        for (ItemStack it : items) if (it != null && it.getType() != Material.AIR) out.add(it.clone());
    }

    private Location safeDrop(Player p) {
        Location l = p.getLocation();
        boolean bad = l.getY() < p.getWorld().getMinHeight() + 2 || l.getBlock().getType() == Material.LAVA
                || !p.getWorld().getWorldBorder().isInside(l);
        if (!bad) return l;
        Location safe = plugin.combat.lastSafe.get(p.getUniqueId());
        if (safe != null && safe.getWorld() == p.getWorld()) return safe;
        var def = plugin.worlds.def(p.getWorld());
        return plugin.worlds.spawn(def);
    }

    private void log(String line) {
        try {
            Files.writeString(plugin.getDataFolder().toPath().resolve("combatlog.log"),
                    Instant.now() + " " + line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ex) {
            plugin.getLogger().warning("Combat log yazılamadı: " + ex.getMessage());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        String url = plugin.getConfig().getString("resource-pack.url", "");
        if (!url.isBlank()) plugin.menus.sendPack(p, url);
        var d = plugin.data.get(p.getUniqueId());
        if (!d.combatLogged) return;
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            d.combatLogged = false;
            plugin.data.save();
            var max = p.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) p.setHealth(max.getValue());
            p.teleport(plugin.worlds.lobby());
            Util.msg(p, "&cSavaşta çıktığın için öldün; eşyaların olay yerinde düştü.");
        }, 5L);
    }
}
