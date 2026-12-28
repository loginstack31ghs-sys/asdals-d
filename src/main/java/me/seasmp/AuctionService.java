package me.seasmp;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.*;

/**
 * Açık artırma. Eşya ilana konunca envanterden çıkar; teklif parası emanete alınır.
 * Biten ilanlar ve iadeler "teslim kutusu"na gider. Her şey ana thread'de: çifte teslim olmaz.
 */
final class AuctionService {
    static final class Lot {
        final String id;
        final UUID seller;
        final String sellerName;
        final ItemStack item;
        final long start;
        long bid, endsAt;
        UUID bidder;

        Lot(String id, UUID seller, String sellerName, ItemStack item, long start, long endsAt) {
            this.id = id;
            this.seller = seller;
            this.sellerName = sellerName;
            this.item = item;
            this.start = start;
            this.endsAt = endsAt;
        }

        long nextBid() {
            return bidder == null ? start : bid + Math.max(10, bid / 20);
        }
    }

    private final SeaSMP plugin;
    private final File file;
    final Map<String, Lot> lots = new LinkedHashMap<>();
    private final Map<UUID, List<ItemStack>> box = new HashMap<>();

    AuctionService(SeaSMP plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "auctions.yml");
        load();
    }

    private boolean blocked(Player p) {
        if (!plugin.worlds.isGame(p.getWorld())) {
            Util.msg(p, "&cİhale sadece oyun dünyasında.");
            return true;
        }
        // Savaşta eşyayı ihaleye kaçırıp full drop'tan kurtulmak yasak.
        if (plugin.combat.tagged(p)) {
            Util.msg(p, "&cSavaştayken ihale kullanılamaz.");
            return true;
        }
        return false;
    }

    void list(Player p, long price) {
        if (blocked(p)) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir() || "wand".equals(Util.id(hand))) {
            Util.msg(p, "&cElinde satılacak eşyayı tut.");
            return;
        }
        int max = plugin.getConfig().getInt("auction.max-per-player", 3);
        if (lots.values().stream().filter(l -> l.seller.equals(p.getUniqueId())).count() >= max) {
            Util.msg(p, "&cEn fazla " + max + " aktif ilan.");
            return;
        }
        long minutes = plugin.getConfig().getLong("auction.duration-minutes", 60);
        Lot lot = new Lot("a" + UUID.randomUUID().toString().substring(0, 8), p.getUniqueId(), p.getName(),
                hand.clone(), Math.max(1, price), System.currentTimeMillis() + minutes * 60_000L);
        p.getInventory().setItemInMainHand(null);
        lots.put(lot.id, lot);
        save();
        p.saveData();
        Bukkit.broadcastMessage(Util.c("&6[İhale] &f" + p.getName() + " " + lot.item.getAmount() + "x "
                + lot.item.getType().name() + " &7başlangıç &e" + lot.start));
    }

    /** expected: oyuncunun menüde gördüğü fiyat. Değiştiyse para alınmaz. */
    void bid(Player p, String id, long expected) {
        if (blocked(p)) return;
        Lot l = lots.get(id);
        if (l == null || l.endsAt <= System.currentTimeMillis()) {
            Util.msg(p, "&cBu ilan bitti.");
        } else if (l.seller.equals(p.getUniqueId())) {
            Util.msg(p, "&cKendi ilanına teklif veremezsin.");
        } else if (p.getUniqueId().equals(l.bidder)) {
            Util.msg(p, "&eEn yüksek teklif zaten senin.");
        } else if (l.nextBid() != expected) {
            Util.msg(p, "&eFiyat değişti, tekrar bak.");
        } else if (!plugin.data.take(p.getUniqueId(), expected)) {
            Util.msg(p, "&cYetersiz coin.");
        } else {
            if (l.bidder != null) {
                plugin.data.add(l.bidder, l.bid);
                Player old = Bukkit.getPlayer(l.bidder);
                if (old != null) Util.msg(old, "&eTeklifin geçildi, " + l.bid + " coin iade edildi.");
            }
            l.bidder = p.getUniqueId();
            l.bid = expected;
            // Son saniye avcılığına karşı süre uzar.
            l.endsAt = Math.max(l.endsAt, System.currentTimeMillis() + 30_000);
            save();
            plugin.data.save();
            Util.msg(p, "&aTeklifin alındı: " + expected);
        }
    }

    void cancel(Player p, String id) {
        if (blocked(p)) return;
        Lot l = lots.get(id);
        if (l == null || !l.seller.equals(p.getUniqueId())) return;
        if (l.bidder != null) {
            Util.msg(p, "&cTeklif gelmiş ilan iptal edilemez.");
            return;
        }
        lots.remove(id);
        deliver(l.seller, l.item);
        save();
        Util.msg(p, "&eİlan iptal; eşya teslim kutunda.");
    }

    private void deliver(UUID to, ItemStack it) {
        box.computeIfAbsent(to, k -> new ArrayList<>()).add(it);
    }

    int waiting(UUID id) {
        return box.getOrDefault(id, List.of()).size();
    }

    void collect(Player p) {
        if (blocked(p)) return;
        List<ItemStack> items = box.get(p.getUniqueId());
        if (items == null) return;
        while (!items.isEmpty() && p.getInventory().firstEmpty() >= 0) {
            p.getInventory().addItem(items.remove(items.size() - 1));
        }
        if (items.isEmpty()) box.remove(p.getUniqueId());
        else Util.msg(p, "&eEnvanter doldu, kalanlar kutuda.");
        save();
        p.saveData();
    }

    void tick() {
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Iterator<Lot> it = lots.values().iterator(); it.hasNext(); ) {
            Lot l = it.next();
            if (l.endsAt > now) continue;
            it.remove();
            changed = true;
            Player seller = Bukkit.getPlayer(l.seller);
            if (l.bidder == null) {
                deliver(l.seller, l.item);
                if (seller != null) Util.msg(seller, "&eİlanın satılmadı; teslim kutusuna bak.");
                continue;
            }
            long net = l.bid - l.bid * plugin.getConfig().getInt("auction.tax-percent", 5) / 100;
            plugin.data.add(l.seller, net);
            deliver(l.bidder, l.item);
            if (seller != null) Util.msg(seller, "&aİhale bitti: +" + net + " coin (vergi düşüldü).");
            Player winner = Bukkit.getPlayer(l.bidder);
            if (winner != null) Util.msg(winner, "&aİhaleyi kazandın! Teslim kutusundan al.");
        }
        if (changed) {
            save();
            plugin.data.save();
        }
    }

    private void load() {
        var y = new YamlConfiguration();
        if (file.exists()) {
            try {
                y.load(file);
            } catch (Exception e) {
                throw new IllegalStateException("auctions.yml okunamadı, yedekten dönün", e);
            }
        }
        ConfigurationSection ls = y.getConfigurationSection("lots");
        if (ls != null) {
            for (String id : ls.getKeys(false)) {
                ConfigurationSection s = ls.getConfigurationSection(id);
                ItemStack item = s == null ? null : s.getItemStack("item");
                if (item == null) continue;
                Lot l = new Lot(id, UUID.fromString(s.getString("seller", "")), s.getString("name", "?"), item,
                        s.getLong("start"), s.getLong("ends"));
                l.bid = s.getLong("bid");
                String b = s.getString("bidder");
                if (b != null) l.bidder = UUID.fromString(b);
                lots.put(id, l);
            }
        }
        ConfigurationSection bs = y.getConfigurationSection("box");
        if (bs != null) {
            for (String k : bs.getKeys(false)) {
                List<ItemStack> items = new ArrayList<>();
                for (Object o : bs.getList(k, List.of())) if (o instanceof ItemStack i) items.add(i);
                box.put(UUID.fromString(k), items);
            }
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Lot l : lots.values()) {
            String k = "lots." + l.id + ".";
            y.set(k + "seller", l.seller.toString());
            y.set(k + "name", l.sellerName);
            y.set(k + "item", l.item);
            y.set(k + "start", l.start);
            y.set(k + "ends", l.endsAt);
            y.set(k + "bid", l.bid);
            if (l.bidder != null) y.set(k + "bidder", l.bidder.toString());
        }
        box.forEach((id, items) -> y.set("box." + id, items));
        plugin.data.write(file, y.saveToString());
    }
}
