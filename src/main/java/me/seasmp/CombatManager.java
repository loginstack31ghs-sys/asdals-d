package me.seasmp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.*;

/** Savaş etiketi + her saniye son güvenli konum takibi. */
final class CombatManager {
    private final SeaSMP plugin;
    private final Map<UUID, Long> until = new HashMap<>();
    final Map<UUID, Location> lastSafe = new HashMap<>();

    CombatManager(SeaSMP plugin) {
        this.plugin = plugin;
    }

    void tag(Player p) {
        if (!plugin.worlds.isGame(p.getWorld()) || p.hasPermission("seasmp.bypass.combat")) return;
        if (!tagged(p)) Util.msg(p, "&cSavaştasın! Çıkarsan öldüğün sayılır ve her şeyin düşer.");
        until.put(p.getUniqueId(), System.currentTimeMillis() + plugin.getConfig().getInt("combat.seconds", 20) * 1000L);
    }

    boolean tagged(Player p) {
        return until.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    void clear(Player p) {
        until.remove(p.getUniqueId());
    }

    void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Location l = p.getLocation();
            Material feet = l.getBlock().getType();
            if (l.getY() > p.getWorld().getMinHeight() + 2 && feet != Material.LAVA
                    && (feet == Material.WATER || l.getBlock().getRelative(0, -1, 0).getType().isSolid())) {
                lastSafe.put(p.getUniqueId(), l);
            }
            Long end = until.get(p.getUniqueId());
            if (end == null) continue;
            if (end <= now) {
                until.remove(p.getUniqueId());
                Util.bar(p, "&aSavaş bitti.");
            } else {
                Util.bar(p, "&cSavaş: &f" + ((end - now + 999) / 1000) + " sn");
            }
        }
    }
}
