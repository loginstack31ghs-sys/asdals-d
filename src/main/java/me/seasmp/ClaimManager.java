package me.seasmp;

import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.*;

/** O(1) claim araması. */
final class ClaimManager {
    private final SeaSMP plugin;
    private final File file;
    private final Map<String, Claim> claims = new HashMap<>();
    private boolean loaded;

    ClaimManager(SeaSMP plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "claims.yml");
    }

    Claim at(Location l) {
        return claims.get(l.getWorld().getName() + ";" + (l.getBlockX() >> 4) + ";" + (l.getBlockZ() >> 4));
    }

    long count(UUID owner) {
        return claims.values().stream().filter(c -> c.owner.equals(owner)).count();
    }

    int limit(Player p) {
        return plugin.getConfig().getInt("claim.base-limit", 2) + plugin.data.get(p.getUniqueId()).rank - 1;
    }

    long price(Player p) {
        return plugin.getConfig().getLong("claim.price", 500) * (1 + count(p.getUniqueId()));
    }

    void claim(Player p) {
        Location l = p.getLocation();
        if (!plugin.worlds.isGame(l.getWorld()) || !plugin.worlds.def(l.getWorld()).role().equals("RTP")) {
            Util.msg(p, "&cClaim sadece Kaptan-1 sularında alınır.");
            return;
        }
        // Chunk'ın tamamı güvenli bölge dışında olmalı.
        int bx = l.getBlockX() >> 4 << 4, bz = l.getBlockZ() >> 4 << 4;
        for (int dx : new int[]{0, 15}) {
            for (int dz : new int[]{0, 15}) {
                if (plugin.worlds.inSafeZone(new Location(l.getWorld(), bx + dx, 64, bz + dz))) {
                    Util.msg(p, "&cLiman çevresi claim edilemez.");
                    return;
                }
            }
        }
        if (at(l) != null) {
            Util.msg(p, "&cBu chunk zaten alınmış.");
        } else if (count(p.getUniqueId()) >= limit(p)) {
            Util.msg(p, "&cClaim kotan dolu (" + limit(p) + ").");
        } else if (!plugin.data.take(p.getUniqueId(), price(p))) {
            Util.msg(p, "&cYetersiz coin: " + price(p));
        } else {
            Claim c = new Claim(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4, p.getUniqueId());
            claims.put(c.id(), c);
            save();
            Util.msg(p, "&aBu chunk artık senin.");
        }
    }

    void unclaim(Player p) {
        Claim c = at(p.getLocation());
        if (c == null || !c.owner.equals(p.getUniqueId())) {
            Util.msg(p, "&cBurası senin değil.");
        } else if (!c.spawners.isEmpty() || !c.vault.isEmpty() || c.xp > 0) {
            Util.msg(p, "&cÖnce spawner'ları sök ve hazneyi boşalt.");
        } else {
            claims.remove(c.id());
            save();
            Util.msg(p, "&eClaim bırakıldı (ücret iade edilmez).");
        }
    }

    void load() {
        var y = YamlConfiguration.loadConfiguration(file);
        for (String key : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(key);
            if (s == null) continue;
            Claim c = new Claim(s.getString("world"), s.getInt("x"), s.getInt("z"), UUID.fromString(s.getString("owner", "")));
            s.getStringList("trusted").forEach(t -> c.trusted.add(UUID.fromString(t)));
            read(s, "spawners", c.spawners);
            read(s, "modules", c.modules);
            ConfigurationSection v = s.getConfigurationSection("vault");
            if (v != null) for (String m : v.getKeys(false)) c.vault.put(m, v.getLong(m));
            c.xp = s.getLong("xp");
            claims.put(c.id(), c);
        }
        loaded = true;
    }

    private static void read(ConfigurationSection s, String path, Map<String, String> into) {
        for (String line : s.getStringList(path)) {
            int i = line.indexOf('=');
            if (i > 0) into.put(line.substring(0, i), line.substring(i + 1));
        }
    }

    private static List<String> lines(Map<String, String> m) {
        List<String> out = new ArrayList<>();
        m.forEach((k, v) -> out.add(k + "=" + v));
        return out;
    }

    void save() {
        if (!loaded) return; // yüklenmeden kaydetmek tüm claim'leri silerdi
        YamlConfiguration y = new YamlConfiguration();
        int i = 0;
        for (Claim c : claims.values()) {
            String k = "c" + (i++) + ".";
            y.set(k + "world", c.world);
            y.set(k + "x", c.x);
            y.set(k + "z", c.z);
            y.set(k + "owner", c.owner.toString());
            y.set(k + "trusted", c.trusted.stream().map(UUID::toString).toList());
            y.set(k + "spawners", lines(c.spawners));
            y.set(k + "modules", lines(c.modules));
            c.vault.forEach((m, n) -> y.set(k + "vault." + m, n));
            y.set(k + "xp", c.xp);
        }
        plugin.data.write(file, y.saveToString());
    }
}
