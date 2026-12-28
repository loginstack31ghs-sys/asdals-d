package me.seasmp;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/** Oyuncu verisi. YAML ana thread'de metne çevrilir, diske tek sıralı thread yazar (atomik taşıma). */
final class DataStore {
    static final class PlayerData {
        long coins, dailySold;
        String day = "";
        int rank = 1;
        boolean mount, combatLogged;
        long fishReadyAt;
        List<ItemStack> gameInv; // lobi/oyun envanter ayrımı
    }

    private final SeaSMP plugin;
    private final File file;
    private final Map<UUID, PlayerData> players = new HashMap<>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor();

    DataStore(SeaSMP plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "players.yml");
        YamlConfiguration y = new YamlConfiguration();
        if (file.exists()) {
            try {
                y.load(file);
            } catch (Exception e) {
                // Bozuk dosyanın üzerine boş veri yazmak yerine eklentiyi durdur.
                throw new IllegalStateException("players.yml okunamadı, yedekten dönün", e);
            }
        }
        for (String k : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(k);
            if (s == null) continue;
            PlayerData d = new PlayerData();
            d.coins = s.getLong("coins");
            d.dailySold = s.getLong("daily");
            d.day = s.getString("day", "");
            d.rank = Math.max(1, s.getInt("rank", 1));
            d.mount = s.getBoolean("mount");
            d.combatLogged = s.getBoolean("combatlogged");
            d.fishReadyAt = s.getLong("fishready");
            if (s.isList("inv")) {
                List<ItemStack> inv = new ArrayList<>();
                for (Object o : s.getList("inv")) inv.add(o instanceof ItemStack i ? i : null);
                d.gameInv = inv;
            }
            players.put(UUID.fromString(k), d);
        }
    }

    PlayerData get(UUID id) {
        return players.computeIfAbsent(id, k -> new PlayerData());
    }

    boolean take(UUID id, long amount) {
        PlayerData d = get(id);
        if (amount < 0 || d.coins < amount) return false;
        d.coins -= amount;
        return true;
    }

    void add(UUID id, long amount) {
        PlayerData d = get(id);
        d.coins = Math.min(1_000_000_000_000L, d.coins + Math.max(0, amount));
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        players.forEach((id, d) -> {
            String k = id + ".";
            y.set(k + "coins", d.coins);
            y.set(k + "daily", d.dailySold);
            y.set(k + "day", d.day);
            y.set(k + "rank", d.rank);
            y.set(k + "mount", d.mount);
            y.set(k + "combatlogged", d.combatLogged);
            y.set(k + "fishready", d.fishReadyAt);
            if (d.gameInv != null) y.set(k + "inv", d.gameInv);
        });
        write(file, y.saveToString());
    }

    void write(File target, String content) {
        writer.execute(() -> {
            try {
                File tmp = new File(target.getPath() + ".tmp");
                Files.writeString(tmp.toPath(), content, StandardCharsets.UTF_8);
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Kayıt başarısız: " + target.getName(), e);
            }
        });
    }

    void close() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(15, TimeUnit.SECONDS)) plugin.getLogger().severe("Kayıt zaman aşımı!");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
