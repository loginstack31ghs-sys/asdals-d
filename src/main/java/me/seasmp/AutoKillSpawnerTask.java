package me.seasmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * "Doğar doğmaz infaz" sanal olarak hesaplanır: mob, drop entity, huni, chunk zorlama YOK.
 * Claim içinde en az bir oyuncu varsa (kim olursa olsun, AFK dahil) süre işler; kişi sayısı çarpmaz.
 */
final class AutoKillSpawnerTask extends BukkitRunnable {
    private final SeaSMP plugin;

    AutoKillSpawnerTask(SeaSMP plugin) {
        this.plugin = plugin;
    }

    static ItemStack spawnerItem(String type) {
        return Util.tagged("spawner:" + type, Material.SPAWNER, "&d" + type + " Spawner'ı",
                "&7Kendi claim'ine koy.", "&7Üretim hazneye akar.");
    }

    @Override
    public void run() {
        Set<Claim> active = new HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead() || !plugin.worlds.isGame(p.getWorld())) continue;
            Claim c = plugin.claims.at(p.getLocation());
            if (c != null && !c.spawners.isEmpty()) active.add(c);
        }
        int interval = Math.max(5, plugin.getConfig().getInt("spawner.interval-seconds", 30));
        long cap = plugin.getConfig().getLong("spawner.vault-cap", 5000);
        for (Claim c : active) {
            c.progress += 5;
            if (c.progress < interval) continue;
            c.progress = 0;
            long limit = c.has("depo") ? cap * 2 : cap;
            long stored = c.vault.values().stream().mapToLong(Long::longValue).sum();
            for (String type : c.spawners.values()) {
                ConfigurationSection s = plugin.getConfig().getConfigurationSection("spawner.types." + type);
                if (s == null || stored >= limit) continue;
                Material drop = Material.matchMaterial(s.getString("drop", "ROTTEN_FLESH"));
                if (drop == null) continue;
                int amount = ThreadLocalRandom.current().nextInt(s.getInt("min", 1), s.getInt("max", 2) + 1);
                if (c.has("infaz") && ThreadLocalRandom.current().nextInt(10) == 0) amount++;
                amount = (int) Math.min(amount, limit - stored);
                c.vault.merge(drop.name(), (long) amount, Long::sum);
                c.xp = Math.min(c.xp + s.getInt("xp", 3), 100_000);
                stored += amount;
            }
            var world = Bukkit.getWorld(c.world);
            if (world == null) continue;
            for (String key : c.spawners.keySet()) {
                String[] v = key.split(",");
                world.spawnParticle(Particle.SOUL, Integer.parseInt(v[0]) + 0.5, Integer.parseInt(v[1]) + 1.1,
                        Integer.parseInt(v[2]) + 0.5, 3, 0.2, 0.2, 0.2, 0.01);
            }
        }
    }
}
