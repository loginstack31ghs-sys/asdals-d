package me.seasmp;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.io.File;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Kaptan-2 Fırtına eventi: akıntı, dalga, golem boss, dip sandıkları. Tek 10-tick'lik görev. */
final class EventService implements Listener {
    private final SeaSMP plugin;
    private final File chestFile;
    private final List<Block> chests = new ArrayList<>();
    private final Map<UUID, Double> damage = new HashMap<>();
    private LivingEntity boss;
    private List<BlockDisplay> model = new ArrayList<>();
    private BossBar bar;
    private int taskId = -1, ticks;
    private String lastRun = "";
    private long endsAt;

    EventService(SeaSMP plugin) {
        this.plugin = plugin;
        chestFile = new File(plugin.getDataFolder(), "eventchests.yml");
    }

    boolean running() {
        return taskId != -1;
    }

    void schedule() {
        if (running()) {
            if (System.currentTimeMillis() > endsAt) stop(true);
            return;
        }
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of(plugin.getConfig().getString("event.timezone", "Europe/Istanbul")));
        String stamp = now.toLocalDate() + " " + now.getHour();
        if (plugin.getConfig().getStringList("event.days").contains(now.getDayOfWeek().name())
                && now.getHour() == plugin.getConfig().getInt("event.hour", 21) && !stamp.equals(lastRun)) {
            lastRun = stamp;
            start();
        }
    }

    void start() {
        var def = plugin.worlds.byRole("EVENT");
        Location center = plugin.worlds.spawn(def);
        if (running() || center == null) return;
        World w = center.getWorld();
        endsAt = System.currentTimeMillis() + plugin.getConfig().getInt("event.duration-minutes", 30) * 60_000L;
        w.setStorm(true);
        w.setThundering(true);
        w.setWeatherDuration(20 * 60 * 60);
        Location at = center.clone().add(plugin.getConfig().getInt("event.boss-distance", 70), 0, 0);
        at.setY(DemoWorldGenerator.SEA - 4);
        w.getChunkAt(at).addPluginChunkTicket(plugin);
        spawnBoss(at);
        placeChests(center);
        bar = Bukkit.createBossBar(Util.c("&9&lFırtına Golemi"), BarColor.BLUE, BarStyle.SEGMENTED_10);
        ticks = 0;
        taskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, this::pulse, 10L, 10L);
        Bukkit.broadcastMessage(Util.c("&9&lFIRTINA BAŞLADI! &fKaptan-2 açıldı. Boss: x=" + at.getBlockX() + " z=" + at.getBlockZ()));
    }

    private void spawnBoss(Location at) {
        boss = (LivingEntity) at.getWorld().spawnEntity(at, EntityType.DROWNED);
        double hp = Math.min(1024, plugin.getConfig().getDouble("event.boss-health", 600));
        var max = boss.getAttribute(Attribute.MAX_HEALTH);
        if (max != null) max.setBaseValue(hp);
        var scale = boss.getAttribute(Attribute.SCALE);
        if (scale != null) scale.setBaseValue(2.4);
        boss.setHealth(hp);
        boss.setPersistent(false);
        boss.setRemoveWhenFarAway(false);
        boss.setCanPickupItems(false);
        if (boss.getEquipment() != null) boss.getEquipment().clear();
        boss.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false));
        boss.getPersistentDataContainer().set(Keys.TEMP, PersistentDataType.BYTE, (byte) 1);
        // Model parçaları yolcu: her tick teleport gerekmez.
        model = ModelBuilder.spawn(boss.getLocation(), ModelBuilder.golem(), -4.6f);
        model.forEach(boss::addPassenger);
    }

    private void pulse() {
        var def = plugin.worlds.byRole("EVENT");
        World w = def == null ? null : Bukkit.getWorld(def.name());
        if (w == null) return;
        ticks++;
        double angle = ticks / 40.0; // yavaş dönen akıntı
        Vector current = new Vector(Math.cos(angle), 0, Math.sin(angle)).multiply(0.08);
        for (Player p : w.getPlayers()) {
            if (bar != null) bar.addPlayer(p);
            if (p.getGameMode() == GameMode.SPECTATOR || plugin.worlds.inSafeZone(p.getLocation())) continue;
            if (p.isInWater()) p.setVelocity(p.getVelocity().add(current));
        }
        if (bar != null) {
            for (Player p : new ArrayList<>(bar.getPlayers())) if (p.getWorld() != w) bar.removePlayer(p);
        }
        if (boss == null || !boss.isValid()) return;
        var max = boss.getAttribute(Attribute.MAX_HEALTH);
        if (bar != null && max != null) bar.setProgress(Math.max(0, Math.min(1, boss.getHealth() / max.getValue())));
        if (ticks % 16 == 0) { // 8 saniyede bir dalga
            for (Entity e : boss.getNearbyEntities(12, 8, 12)) {
                if (!(e instanceof Player p) || p.getGameMode() != GameMode.SURVIVAL) continue;
                Vector push = p.getLocation().toVector().subtract(boss.getLocation().toVector()).setY(0);
                if (push.lengthSquared() < 0.01) push = new Vector(1, 0, 0);
                p.setVelocity(push.normalize().multiply(1.3).setY(0.6));
                p.damage(6, boss);
            }
            w.spawnParticle(Particle.SPLASH, boss.getLocation().add(0, 2, 0), 120, 6, 1, 6);
            w.playSound(boss.getLocation(), Sound.ENTITY_ELDER_GUARDIAN_CURSE, 1f, 0.6f);
        }
    }

    private void placeChests(Location center) {
        var r = ThreadLocalRandom.current();
        for (int i = 0; i < plugin.getConfig().getInt("event.chests", 6); i++) {
            int x = center.getBlockX() + r.nextInt(30, 120) * (r.nextBoolean() ? 1 : -1);
            int z = center.getBlockZ() + r.nextInt(30, 120) * (r.nextBoolean() ? 1 : -1);
            World w = center.getWorld();
            int y = DemoWorldGenerator.SEA;
            while (y > w.getMinHeight() + 1 && w.getBlockAt(x, y - 1, z).getType() == Material.WATER) y--;
            Block b = w.getBlockAt(x, y, z);
            if (b.getType() != Material.WATER) continue;
            b.setType(Material.BARREL);
            if (b.getState() instanceof Barrel barrel) {
                var inv = barrel.getInventory();
                inv.setItem(r.nextInt(27), OceanListener.raw(r.nextInt(3, 9)));
                inv.setItem(r.nextInt(27), new ItemStack(Material.EMERALD, r.nextInt(1, 4)));
                if (r.nextInt(10) == 0) inv.setItem(r.nextInt(27), new ItemStack(Material.TRIDENT));
            }
            chests.add(b);
            Bukkit.broadcastMessage(Util.c("&9Dip sandığı: &fx=" + x + " y=" + y + " z=" + z));
        }
        saveChests();
    }

    private void saveChests() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("chests", chests.stream().map(b -> b.getWorld().getName() + "," + Util.key(b.getLocation())).toList());
        plugin.data.write(chestFile, y.saveToString());
    }

    /** Çökme sonrası dünyada kalan event sandıklarını siler. */
    void cleanupLeftovers() {
        for (String s : YamlConfiguration.loadConfiguration(chestFile).getStringList("chests")) {
            String[] v = s.split(",");
            World w = Bukkit.getWorld(v[0]);
            if (w != null) clearChest(w.getBlockAt(Integer.parseInt(v[1]), Integer.parseInt(v[2]), Integer.parseInt(v[3])));
        }
        chests.clear();
        saveChests();
    }

    private void clearChest(Block b) {
        if (b.getState() instanceof Barrel barrel) {
            barrel.getInventory().clear();
            b.setType(Material.WATER);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChestBreak(BlockBreakEvent e) {
        if (chests.remove(e.getBlock())) {
            e.setDropItems(false); // içindekiler düşer, varil düşmez
            saveChests();   // aynı yere konan oyuncu varili sonra silinmesin
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossHit(EntityDamageByEntityEvent e) {
        if (boss == null || e.getEntity() != boss) return;
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Player p) d = p;
        if (d instanceof Player p) {
            damage.merge(p.getUniqueId(), e.getFinalDamage(), Double::sum);
            plugin.combat.tag(p);
        }
    }

    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        var def = plugin.worlds.def(e.getPlayer().getWorld());
        if (def == null || !def.role().equals("EVENT") || running()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> e.getPlayer().teleport(plugin.worlds.lobby()), 5L);
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent e) {
        if (e.getEntity() != boss) return;
        e.getDrops().clear();
        e.setDroppedExp(500);
        double total = damage.values().stream().mapToDouble(Double::doubleValue).sum();
        long pool = plugin.getConfig().getLong("event.reward-pool", 6000);
        damage.forEach((id, dmg) -> {
            if (total <= 0 || dmg / total < 0.05) return; // son vuruş avcılığı yok
            long share = (long) (pool * dmg / total);
            plugin.data.add(id, share);
            Player p = Bukkit.getPlayer(id);
            if (p != null) Util.msg(p, "&aBoss ödülü: " + share + " coin");
        });
        Bukkit.broadcastMessage(Util.c("&a&lFırtına Golemi yıkıldı!"));
        removeBoss();
        endsAt = System.currentTimeMillis() + 5 * 60_000L; // yağma süresi
    }

    private void removeBoss() {
        model.forEach(Entity::remove);
        model.clear();
        if (boss != null) {
            boss.getLocation().getChunk().removePluginChunkTicket(plugin);
            if (boss.isValid() && !boss.isDead()) boss.remove();
        }
        boss = null;
        if (bar != null) bar.removeAll();
        bar = null;
        damage.clear();
    }

    void stop(boolean announce) {
        if (!running()) return;
        Bukkit.getScheduler().cancelTask(taskId);
        taskId = -1;
        removeBoss();
        chests.forEach(this::clearChest);
        chests.clear();
        saveChests();
        var def = plugin.worlds.byRole("EVENT");
        World w = def == null ? null : Bukkit.getWorld(def.name());
        if (w == null) return;
        w.removePluginChunkTickets(plugin);
        w.setStorm(false);
        w.setThundering(false);
        if (announce) {
            Bukkit.broadcastMessage(Util.c("&9Fırtına dindi. Kaptan-2 kapandı."));
            for (Player p : w.getPlayers()) {
                plugin.combat.clear(p);
                p.teleport(plugin.worlds.lobby());
            }
        }
    }
}
