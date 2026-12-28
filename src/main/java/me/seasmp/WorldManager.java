package me.seasmp;

import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** worlds.yml, deneme map yükleme, dünya geçişi ve envanter ayrımı. */
final class WorldManager implements Listener {
    record Def(String key, String name, String role, boolean enabled, boolean pvp, double border,
               int rtpMin, int rtpMax, String template, double[] offset, int safeRadius) {
        boolean game() {
            return !role.equals("LOBBY");
        }
    }

    private final SeaSMP plugin;
    private final Map<String, Def> defs = new LinkedHashMap<>();
    private final Map<UUID, Long> travelCooldown = new HashMap<>();

    WorldManager(SeaSMP plugin) {
        this.plugin = plugin;
    }

    void loadAll() {
        defs.clear();
        var y = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "worlds.yml"));
        ConfigurationSection root = y.getConfigurationSection("worlds");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            Def d = new Def(key, s.getString("world-name", key), s.getString("role", "RTP").toUpperCase(Locale.ROOT),
                    s.getBoolean("enabled", true), s.getBoolean("pvp", false), s.getDouble("border", 4000),
                    s.getInt("rtp-bounds.min", 200), s.getInt("rtp-bounds.max", 1800),
                    s.getString("template-type", "OCEAN"),
                    new double[]{s.getDouble("spawn-offset.x", 0.5), s.getDouble("spawn-offset.y", 66), s.getDouble("spawn-offset.z", 0.5)},
                    s.getInt("safe-radius", 30));
            defs.put(d.name().toLowerCase(Locale.ROOT), d);
            if (d.enabled()) create(d);
        }
    }

    private void create(Def d) {
        World w = Bukkit.getWorld(d.name());
        if (w == null) {
            boolean existed = new File(Bukkit.getWorldContainer(), d.name()).isDirectory();
            WorldCreator wc = new WorldCreator(d.name());
            // Var olan (gerçek) harita klasörüne jeneratör dayatılmaz; sadece eksik chunk'lar için gerekir.
            if (!existed || plugin.getConfig().getBoolean("force-demo-generator", false)) {
                wc.generator(new DemoWorldGenerator(d.template()));
                wc.generateStructures(false);
            } else if (new File(Bukkit.getWorldContainer(), d.name() + "/seasmp-demo").exists()) {
                wc.generator(new DemoWorldGenerator(d.template()));
            }
            w = wc.createWorld();
            if (w == null) {
                plugin.getLogger().severe("Dünya açılamadı: " + d.name());
                return;
            }
            if (!existed) {
                try {
                    new File(w.getWorldFolder(), "seasmp-demo").createNewFile();
                } catch (java.io.IOException e) {
                    plugin.getLogger().warning("Demo işareti yazılamadı: " + e.getMessage());
                }
                String cmd = plugin.getConfig().getString("multiverse-import-command", "");
                if (!cmd.isBlank()) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                            cmd.replace("{world}", d.name()).replace("{template}", d.template()));
                }
            }
        }
        // Mevcut lobi dünyanın ayarlarına dokunma; border 0 = değiştirme.
        if (d.game()) w.setPVP(d.pvp());
        if (d.border() > 0) {
            w.getWorldBorder().setCenter(0, 0);
            w.getWorldBorder().setSize(d.border());
        }
    }

    Def def(World w) {
        return w == null ? null : defs.get(w.getName().toLowerCase(Locale.ROOT));
    }

    boolean isGame(World w) {
        Def d = def(w);
        return d != null && d.game();
    }

    boolean inSafeZone(Location l) {
        Def d = def(l.getWorld());
        return d != null && d.game() && l.getX() * l.getX() + l.getZ() * l.getZ() < (double) d.safeRadius() * d.safeRadius();
    }

    Def byRole(String role) {
        return defs.values().stream().filter(d -> d.enabled() && d.role().equals(role)).findFirst().orElse(null);
    }

    Location spawn(Def d) {
        World w = d == null ? null : Bukkit.getWorld(d.name());
        if (w == null) return null;
        return new Location(w, d.offset()[0], d.offset()[1], d.offset()[2]);
    }

    Location lobby() {
        Location l = spawn(byRole("LOBBY"));
        return l != null ? l : Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    /** /hub ve Kaptan menüsü tek kapıdan geçer: cooldown döngüyü ve spam'i keser. */
    boolean travel(Player p, Location target) {
        if (target == null) {
            Util.msg(p, "&cHedef dünya kapalı.");
            return false;
        }
        if (plugin.combat.tagged(p)) {
            Util.msg(p, "&cSavaştayken ışınlanamazsın.");
            return false;
        }
        long now = System.currentTimeMillis();
        if (travelCooldown.getOrDefault(p.getUniqueId(), 0L) > now) {
            Util.msg(p, "&7Biraz bekle.");
            return false;
        }
        travelCooldown.put(p.getUniqueId(), now + plugin.getConfig().getInt("travel-cooldown-seconds", 5) * 1000L);
        p.closeInventory();
        p.leaveVehicle();
        plugin.mounts.remove(p.getUniqueId());
        p.setFallDistance(0);
        return p.teleport(target);
    }

    boolean rtp(Player p, Def d) {
        World w = d == null ? null : Bukkit.getWorld(d.name());
        if (w == null) return travel(p, null);
        var r = ThreadLocalRandom.current();
        int x = r.nextInt(d.rtpMin(), d.rtpMax()) * (r.nextBoolean() ? 1 : -1);
        int z = r.nextInt(d.rtpMin(), d.rtpMax()) * (r.nextBoolean() ? 1 : -1);
        int y = w.getHighestBlockYAt(x, z) + 1;
        return travel(p, new Location(w, x + 0.5, y, z + 0.5));
    }

    // ---------- envanter ayrımı ----------

    private boolean separate() {
        return plugin.getConfig().getBoolean("inventory-separation", true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!separate() || e.getTo() == null || e.getTo().getWorld() == e.getFrom().getWorld()) return;
        Player p = e.getPlayer();
        if (isGame(e.getFrom().getWorld()) && !isGame(e.getTo().getWorld())) {
            p.closeInventory();
            var d = plugin.data.get(p.getUniqueId());
            if (d.gameInv != null) return; // henüz geri yüklenmediyse kayıtlı envanteri ezme
            d.gameInv = new ArrayList<>(Arrays.asList(p.getInventory().getContents()));
            p.getInventory().clear();
            plugin.data.save();
            p.saveData();
        }
    }

    @EventHandler
    public void onChanged(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (!separate() || isGame(e.getFrom()) || !isGame(p.getWorld())) return;
        // Lobi eklentisinin verdiği eşyalar temizlendikten sonra oyun envanteri geri yüklenir.
        Bukkit.getScheduler().runTaskLater(plugin, () -> restore(p), 2L);
    }

    private void restore(Player p) {
        if (!p.isOnline() || !isGame(p.getWorld())) return;
        var d = plugin.data.get(p.getUniqueId());
        p.getInventory().clear();
        if (d.gameInv != null) {
            p.getInventory().setContents(d.gameInv.toArray(new ItemStack[0]));
            d.gameInv = null;
            plugin.data.save();
            p.saveData();
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        if (!isGame(e.getEntity().getWorld())) return;
        // FULL DROP: başka bir ayar keepInventory açsa bile geçersiz kıl.
        if (e.getKeepInventory()) {
            e.setKeepInventory(false);
            e.getDrops().clear();
            for (ItemStack it : e.getEntity().getInventory().getContents()) if (it != null) e.getDrops().add(it);
            e.getEntity().getInventory().clear();
        }
        plugin.combat.clear(e.getEntity());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent e) {
        if (isGame(e.getPlayer().getWorld())) e.setRespawnLocation(lobby());
    }

    @EventHandler(ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent e) {
        if (isGame(e.getFrom().getWorld())) e.setCancelled(true);
    }
}
