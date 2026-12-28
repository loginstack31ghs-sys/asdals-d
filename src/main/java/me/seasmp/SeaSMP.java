package me.seasmp;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

/** Ana sınıf: servisleri kurar, listener'ları bağlar, kapanışta veriyi güvene alır. */
public final class SeaSMP extends JavaPlugin {
    DataStore data;
    WorldManager worlds;
    CombatManager combat;
    ClaimManager claims;
    BlueprintService blueprints;
    CaptainNpcManager captain;
    FishingService fishing;
    MountService mounts;
    EventService events;
    Menus menus;
    AuctionService auctions;
    YamlConfiguration menuCfg;
    volatile boolean shuttingDown;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveIfMissing("worlds.yml");
        saveIfMissing("menus.yml");
        Keys.init(this);
        loadMenus();

        data = new DataStore(this);
        worlds = new WorldManager(this);
        combat = new CombatManager(this);
        claims = new ClaimManager(this);
        blueprints = new BlueprintService(this);
        captain = new CaptainNpcManager(this);
        fishing = new FishingService(this);
        mounts = new MountService(this);
        events = new EventService(this);
        menus = new Menus(this);
        auctions = new AuctionService(this);
        Bukkit.getScheduler().runTaskTimer(this, auctions::tick, 20L, 20L);

        var pm = getServer().getPluginManager();
        for (var l : new org.bukkit.event.Listener[]{worlds, new CommandFilter(this), new CombatQuitListener(this),
                new ProtectionListener(this), blueprints, captain, fishing, new OceanListener(this), mounts, events, menus}) {
            pm.registerEvents(l, this);
        }
        Commands cmd = new Commands(this);
        for (String name : new String[]{"bilgi", "kaptan", "hub", "menu", "smp"}) {
            var c = getCommand(name);
            if (c != null) c.setExecutor(cmd);
        }

        // Dünyalar diğer eklentiler (Multiverse) açıldıktan SONRA oluşturulur.
        Bukkit.getScheduler().runTask(this, () -> {
            worlds.loadAll();
            claims.load();
            events.cleanupLeftovers();
            captain.respawn();
        });

        new AutoKillSpawnerTask(this).runTaskTimer(this, 100L, 100L);
        Bukkit.getScheduler().runTaskTimer(this, combat::tick, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, captain::ensureAlive, 100L, 100L);
        Bukkit.getScheduler().runTaskTimer(this, events::schedule, 200L, 200L);
        long autosave = Math.max(30, getConfig().getInt("autosave-seconds", 120)) * 20L;
        Bukkit.getScheduler().runTaskTimer(this, this::saveAll, autosave, autosave);
    }

    @Override
    public void onDisable() {
        shuttingDown = true;
        if (blueprints != null) blueprints.finishAll();
        if (events != null) events.stop(false);
        if (mounts != null) mounts.removeAll();
        if (captain != null) captain.remove();
        saveAll();
        if (data != null) data.close();
    }

    void saveAll() {
        if (data != null) data.save();
        if (claims != null) claims.save();
    }

    void loadMenus() {
        menuCfg = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "menus.yml"));
    }

    private void saveIfMissing(String name) {
        if (!new File(getDataFolder(), name).exists()) saveResource(name, false);
    }

    @Override
    public ChunkGenerator getDefaultWorldGenerator(String worldName, String id) {
        return new DemoWorldGenerator(id == null ? "OCEAN" : id);
    }
}
