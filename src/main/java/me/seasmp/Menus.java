package me.seasmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/** Tüm GUI'ler. Paket yüklüyse glyph arka plan + özel ikon, değilse düz vanilla görünüm. */
final class Menus implements Listener {
    enum Type { MAIN, BILGI, KAPTAN, CLAIM, BUILD, SPAWNER, SAT, BALIK, BINEK, IHALE }

    private static final class Holder implements InventoryHolder {
        final Map<Integer, Runnable> actions = new HashMap<>();
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final UUID PACK_ID = UUID.fromString("7b1d7c1e-3c7a-4b52-9a1d-5ea5ea5ea001");
    private final SeaSMP plugin;
    private final Set<UUID> packed = new HashSet<>();

    Menus(SeaSMP plugin) {
        this.plugin = plugin;
    }

    void sendPack(Player p, String url) {
        String sha = plugin.getConfig().getString("resource-pack.sha1", "");
        byte[] hash = null;
        if (sha.length() == 40) hash = HexFormat.of().parseHex(sha);
        p.addResourcePack(PACK_ID, url, hash, Util.c("&bMenüler için paketi kabul et"),
                plugin.getConfig().getBoolean("resource-pack.required", false));
    }

    @EventHandler
    public void onPack(PlayerResourcePackStatusEvent e) {
        if (!PACK_ID.equals(e.getID())) return;
        switch (e.getStatus()) {
            case SUCCESSFULLY_LOADED -> packed.add(e.getPlayer().getUniqueId());
            case DECLINED, FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL, DISCARDED -> packed.remove(e.getPlayer().getUniqueId());
            default -> {
            }
        }
    }

    private Holder create(Player p, Type t) {
        String key = t.name().toLowerCase(Locale.ROOT);
        String name = plugin.menuCfg.getString("menus." + key + ".title", t.name());
        String glyph = plugin.menuCfg.getString("menus." + key + ".glyph", "");
        // -8 px, arka plan (ilerleme 177), -169 px -> başlık yine x=8'den başlar.
        String title = packed.contains(p.getUniqueId()) && !glyph.isEmpty()
                ? "§f\uF801" + glyph + "\uF802" + Util.c(name) : Util.c("&8" + org.bukkit.ChatColor.stripColor(Util.c(name)));
        Holder h = new Holder();
        h.inv = Bukkit.createInventory(h, 54, title);
        return h;
    }

    private void button(Player p, Holder h, int slot, String icon, ItemStack it, Runnable action) {
        if (icon != null && packed.contains(p.getUniqueId())) {
            ItemMeta m = it.getItemMeta();
            m.setItemModel(new NamespacedKey("seasmp", icon));
            it.setItemMeta(m);
        }
        h.inv.setItem(slot, it);
        if (action != null) h.actions.put(slot, action);
    }

    void open(Player p, Type t) {
        Holder h = create(p, t);
        var d = plugin.data.get(p.getUniqueId());
        boolean game = plugin.worlds.isGame(p.getWorld());
        switch (t) {
            case MAIN -> {
                Type[] types = {Type.BILGI, Type.CLAIM, Type.BUILD, Type.SPAWNER, Type.SAT, Type.BALIK, Type.BINEK, Type.IHALE};
                Material[] icons = {Material.BOOK, Material.FILLED_MAP, Material.BRICKS, Material.SPAWNER, Material.EMERALD, Material.FISHING_ROD, Material.SADDLE, Material.GOLD_BLOCK};
                int[] slots = {10, 12, 14, 16, 28, 30, 32, 34};
                for (int i = 0; i < types.length; i++) {
                    Type target = types[i];
                    button(p, h, slots[i], "icon_" + target.name().toLowerCase(Locale.ROOT),
                            Util.item(icons[i], plugin.menuCfg.getString("menus." + target.name().toLowerCase(Locale.ROOT) + ".title", target.name())),
                            () -> open(p, target));
                }
                button(p, h, 49, "icon_coin", Util.item(Material.GOLD_NUGGET, "&6" + d.coins + " coin", "&7Rütbe " + d.rank,
                        "&7Tıkla: rütbe yükselt (" + rankPrice(d.rank) + ")"), () -> {
                    if (d.rank < 5 && plugin.data.take(p.getUniqueId(), rankPrice(d.rank))) d.rank++;
                    open(p, Type.MAIN);
                });
            }
            case BILGI -> {
                var sec = plugin.menuCfg.getConfigurationSection("bilgi");
                if (sec != null) {
                    int slot = 10;
                    for (String page : sec.getKeys(false)) {
                        List<String> lines = sec.getStringList(page + ".lines");
                        button(p, h, slot, "icon_bilgi", Util.item(Material.PAPER, sec.getString(page + ".title", page),
                                lines.toArray(new String[0])), null);
                        slot += slot % 9 == 7 ? 3 : 1;
                    }
                }
            }
            case KAPTAN -> {
                button(p, h, 20, "icon_kaptan1", Util.item(Material.OAK_BOAT, "&aKaptan-1", "&7Rastgele denize açıl (claim/kasılma)"),
                        () -> plugin.worlds.rtp(p, plugin.worlds.byRole("RTP")));
                button(p, h, 22, "icon_liman", Util.item(Material.LANTERN, "&eMerkez Liman", "&7Güvenli ticaret adası"),
                        () -> plugin.worlds.travel(p, plugin.worlds.spawn(plugin.worlds.byRole("RTP"))));
                boolean on = plugin.events.running();
                button(p, h, 24, on ? "icon_storm" : "icon_locked", Util.item(Material.TRIDENT, "&9Kaptan-2: Fırtına",
                        on ? "&aAÇIK - PvP ve boss!" : "&cKapalı. Event gününü bekle."), () -> {
                    if (plugin.events.running()) plugin.worlds.travel(p, plugin.worlds.spawn(plugin.worlds.byRole("EVENT")));
                });
            }
            case CLAIM -> {
                Claim c = game ? plugin.claims.at(p.getLocation()) : null;
                button(p, h, 13, "icon_coin", Util.item(Material.MAP, "&fBu chunk: " + (c == null ? "&aBoş" : c.owner.equals(p.getUniqueId()) ? "&bSenin" : "&cBaşkasının"),
                        "&7Kota: " + plugin.claims.count(p.getUniqueId()) + "/" + plugin.claims.limit(p), "&7Sonraki fiyat: " + plugin.claims.price(p),
                        "&7Tüm claim'ler herkese açıktır."), null);
                button(p, h, 29, "icon_ok", Util.item(Material.LIME_TERRACOTTA, "&aClaim al"), () -> {
                    if (game) plugin.claims.claim(p);
                    open(p, Type.CLAIM);
                });
                button(p, h, 33, "icon_no", Util.item(Material.RED_TERRACOTTA, "&cClaim bırak"), () -> {
                    plugin.claims.unclaim(p);
                    open(p, Type.CLAIM);
                });
                if (c != null && c.owner.equals(p.getUniqueId())) {
                    int slot = 37;
                    for (Player other : p.getWorld().getPlayers()) {
                        if (other == p || slot > 43 || other.getLocation().distanceSquared(p.getLocation()) > 100) continue;
                        boolean t2 = c.trusted.contains(other.getUniqueId());
                        button(p, h, slot++, null, Util.item(Material.PLAYER_HEAD, "&f" + other.getName(), t2 ? "&cOrtaklıktan çıkar" : "&aOrtak yap"), () -> {
                            if (!c.trusted.remove(other.getUniqueId())) c.trusted.add(other.getUniqueId());
                            plugin.claims.save();
                            open(p, Type.CLAIM);
                        });
                    }
                }
            }
            case BUILD -> {
                int slot = 10;
                for (String id : BlueprintService.SIZES.keySet()) {
                    List<String> lore = new ArrayList<>();
                    int[] s = BlueprintService.SIZES.get(id);
                    lore.add("&7Boyut " + s[0] + "x" + s[1] + "x" + s[2]);
                    lore.add("&6Ücret " + plugin.getConfig().getLong("modules." + id + ".price", 1000));
                    BlueprintService.cost(BlueprintService.module(id)).forEach((m, n) -> lore.add("&8" + m.name() + " x" + n));
                    button(p, h, slot, "icon_build", Util.item(Material.BRICKS, "&e" + plugin.getConfig().getString("modules." + id + ".name", id),
                            lore.toArray(new String[0])), () -> {
                        p.closeInventory();
                        if (game) plugin.blueprints.request(p, id, BlueprintService.module(id));
                    });
                    slot += slot % 9 == 7 ? 3 : 1;
                }
                button(p, h, 31, "icon_wand", Util.item(Material.FEATHER, "&bMimar Kalemi al", "&7Sol/sağ tık: köşe seç"), () -> {
                    if (game && !hasItem(p, "wand")) Util.give(p, Util.tagged("wand", Material.FEATHER, "&bMimar Kalemi"));
                });
                for (int i = 1; i <= 3; i++) {
                    int n = i;
                    button(p, h, 36 + i * 2 - 1, "icon_ok", Util.item(Material.WRITABLE_BOOK, "&aKaydet: yuva " + n), () -> {
                        p.closeInventory();
                        if (game) plugin.blueprints.save(p, n);
                    });
                    button(p, h, 45 + i * 2 - 1, "icon_build", Util.item(Material.WRITTEN_BOOK, "&eKur: yuva " + n), () -> {
                        p.closeInventory();
                        if (game) plugin.blueprints.load(p, n);
                    });
                }
            }
            case SPAWNER -> spawnerMenu(p, h, game);
            case IHALE -> auctionMenu(p, h);
            case SAT -> {
                button(p, h, 20, "icon_coin", Util.item(Material.EMERALD, "&aElindekini sat"), () -> {
                    sell(p, p.getInventory().getHeldItemSlot());
                    open(p, Type.SAT);
                });
                button(p, h, 24, "icon_coin", Util.item(Material.EMERALD_BLOCK, "&aAynı türün hepsini sat"), () -> {
                    Material m = p.getInventory().getItemInMainHand().getType();
                    String id = Util.id(p.getInventory().getItemInMainHand());
                    for (int i = 0; i < 36; i++) {
                        ItemStack it = p.getInventory().getItem(i);
                        if (it != null && it.getType() == m && Objects.equals(Util.id(it), id)) sell(p, i);
                    }
                    open(p, Type.SAT);
                });
                button(p, h, 40, null, Util.item(Material.GOLD_INGOT, "&6Bakiye " + d.coins,
                        "&7Bugünkü satış: " + d.dailySold + "/" + plugin.getConfig().getLong("sell.daily-soft-cap")), null);
            }
            case BALIK -> {
                button(p, h, 20, "icon_balik", Util.item(Material.COD, "&bElindeki efsanevi balığı sat"), () -> {
                    ItemStack it = p.getInventory().getItemInMainHand();
                    if (FishingService.legend(it) == null) return;
                    long total = plugin.getConfig().getLong("fishing.legend-price", 750) * it.getAmount();
                    p.getInventory().setItemInMainHand(null);
                    plugin.data.add(p.getUniqueId(), total);
                    Util.msg(p, "&a+" + total + " coin");
                });
                button(p, h, 22, "icon_balik", Util.item(Material.FISHING_ROD, "&eOltayı yükselt",
                        "&7Fiyatlar: " + plugin.getConfig().getLongList("fishing.rod-prices")), () -> plugin.fishing.upgrade(p));
                button(p, h, 24, "icon_liman", Util.item(Material.GLASS_BOTTLE, "&bOksijen Tüpü", "&6" + plugin.getConfig().getLong("shop.tube", 60)), () ->
                        buy(p, plugin.getConfig().getLong("shop.tube", 60), Util.tagged("tup", Material.GLASS_BOTTLE, "&bOksijen Tüpü", "&7Sağ tık: 90 sn")));
                button(p, h, 31, "icon_binek", Util.item(Material.PRISMARINE_CRYSTALS, "&bSu İticisi", "&6" + plugin.getConfig().getLong("shop.booster", 2500)), () ->
                        buy(p, plugin.getConfig().getLong("shop.booster", 2500), Util.tagged("itici", Material.PRISMARINE_CRYSTALS, "&bSu İticisi", "&7Suda sağ tık")));
            }
            case BINEK -> button(p, h, 22, "icon_binek", Util.item(Material.SADDLE, "&bDeniz Atı çağır",
                    d.mount ? "&aSahipsin" : "&6" + plugin.getConfig().getLong("mount.price", 7500)), () -> {
                p.closeInventory();
                plugin.mounts.summon(p);
            });
        }
        p.openInventory(h.inv);
    }

    private final Map<UUID, Long> price = new HashMap<>();
    private final Map<UUID, Integer> page = new HashMap<>();
    private final Map<UUID, String> confirm = new HashMap<>();

    private void auctionMenu(Player p, Holder h) {
        UUID me = p.getUniqueId();
        List<AuctionService.Lot> all = new ArrayList<>(plugin.auctions.lots.values());
        int pg = Math.max(0, Math.min(page.getOrDefault(me, 0), Math.max(0, (all.size() - 1) / 36)));
        page.put(me, pg);
        for (int i = pg * 36, slot = 0; i < all.size() && slot < 36; i++, slot++) {
            AuctionService.Lot l = all.get(i);
            ItemStack show = l.item.clone();
            ItemMeta m = show.getItemMeta();
            List<String> lore = m.hasLore() ? new ArrayList<>(m.getLore()) : new ArrayList<>();
            boolean own = l.seller.equals(me);
            boolean sure = l.id.equals(confirm.get(me));
            lore.add(Util.c("&8--------"));
            lore.add(Util.c("&7Satıcı: &f" + l.sellerName));
            lore.add(Util.c(l.bidder == null ? "&7Başlangıç: &e" + l.start : "&7En yüksek: &e" + l.bid));
            lore.add(Util.c("&7Kalan: &f" + Math.max(0, (l.endsAt - System.currentTimeMillis()) / 60_000) + " dk"));
            lore.add(Util.c(own ? "&cTıkla: iptal (teklif yoksa)"
                    : (sure ? "&aONAYLA: " : "&aTeklif ver: ") + l.nextBid()));
            m.setLore(lore);
            show.setItemMeta(m);
            long seen = l.nextBid();
            button(p, h, slot, null, show, () -> {
                if (own) {
                    plugin.auctions.cancel(p, l.id);
                    confirm.remove(me);
                } else if (sure) {
                    plugin.auctions.bid(p, l.id, seen);
                    confirm.remove(me);
                } else {
                    confirm.put(me, l.id); // yanlışlıkla para gitmesin: ikinci tık onaylar
                }
                open(p, Type.IHALE);
            });
        }
        long start = price.getOrDefault(me, 100L);
        int[] slots = {47, 48, 50, 51};
        long[] steps = {-1000, -100, 100, 1000};
        for (int i = 0; i < 4; i++) {
            long step = steps[i];
            button(p, h, slots[i], step < 0 ? "icon_no" : "icon_ok",
                    Util.item(step < 0 ? Material.RED_TERRACOTTA : Material.LIME_TERRACOTTA, "&f" + (step > 0 ? "+" : "") + step), () -> {
                        price.put(me, Math.max(10, Math.min(10_000_000, price.getOrDefault(me, 100L) + step)));
                        open(p, Type.IHALE);
                    });
        }
        button(p, h, 49, "icon_ihale", Util.item(Material.GOLD_INGOT, "&6Elindekini ihaleye koy", "&7Başlangıç: &e" + start), () -> {
            plugin.auctions.list(p, price.getOrDefault(me, 100L));
            open(p, Type.IHALE);
        });
        button(p, h, 46, "icon_coin", Util.item(Material.CHEST, "&bTeslim Kutusu", "&7Bekleyen: " + plugin.auctions.waiting(me)), () -> {
            plugin.auctions.collect(p);
            open(p, Type.IHALE);
        });
        button(p, h, 45, null, Util.item(Material.ARROW, "&7Önceki / yenile"), () -> {
            page.put(me, pg - 1);
            open(p, Type.IHALE);
        });
        button(p, h, 53, null, Util.item(Material.ARROW, "&7Sonraki sayfa"), () -> {
            page.put(me, pg + 1);
            open(p, Type.IHALE);
        });
    }

    private long rankPrice(int rank) {
        return rank >= 5 ? 0 : 5000L * rank * rank;
    }

    private void spawnerMenu(Player p, Holder h, boolean game) {
        var types = plugin.getConfig().getConfigurationSection("spawner.types");
        if (types != null) {
            int slot = 1;
            for (String type : types.getKeys(false)) {
                long price = types.getLong(type + ".price");
                button(p, h, slot++, "icon_spawner", Util.item(Material.SPAWNER, "&d" + type, "&6Fiyat " + price,
                        "&7Drop " + types.getString(type + ".drop")), () -> {
                    if (game) buy(p, price, AutoKillSpawnerTask.spawnerItem(type));
                });
            }
        }
        Claim c = game ? plugin.claims.at(p.getLocation()) : null;
        if (c == null || !c.member(p.getUniqueId())) return;
        int slot = 18;
        for (var entry : c.vault.entrySet()) {
            if (slot >= 45) break;
            Material m = Material.matchMaterial(entry.getKey());
            if (m == null) continue;
            button(p, h, slot++, null, Util.item(m, "&f" + m.name(), "&7Haznede " + entry.getValue(), "&aTıkla: 1 yığın al"), () -> {
                Long have = c.vault.get(m.name());
                if (have == null || c != plugin.claims.at(p.getLocation())) return;
                int n = (int) Math.min(have, m.getMaxStackSize());
                var left = p.getInventory().addItem(new ItemStack(m, n));
                long moved = n - left.values().stream().mapToInt(ItemStack::getAmount).sum();
                if (have - moved <= 0) c.vault.remove(m.name());
                else c.vault.put(m.name(), have - moved);
                plugin.claims.save();
                open(p, Type.SPAWNER);
            });
        }
        button(p, h, 49, "icon_ok", Util.item(Material.EXPERIENCE_BOTTLE, "&aXP al: " + c.xp), () -> {
            int xp = (int) c.xp;
            c.xp = 0;
            p.giveExp(xp);
            plugin.claims.save();
            open(p, Type.SPAWNER);
        });
    }

    private static boolean hasItem(Player p, String id) {
        for (ItemStack it : p.getInventory().getContents()) if (id.equals(Util.id(it))) return true;
        return false;
    }

    private void buy(Player p, long price, ItemStack it) {
        if (!plugin.worlds.isGame(p.getWorld())) {
            Util.msg(p, "&cSadece oyun dünyasında.");
        } else if (p.getInventory().firstEmpty() < 0) {
            Util.msg(p, "&cEnvanterin dolu.");
        } else if (!plugin.data.take(p.getUniqueId(), price)) {
            Util.msg(p, "&cYetersiz coin.");
        } else {
            p.getInventory().addItem(it);
        }
    }

    /** El Sat: taban fiyat x rütbe çarpanı; günlük yumuşak limit üstü %25 değer. */
    private void sell(Player p, int slot) {
        ItemStack it = p.getInventory().getItem(slot);
        if (it == null || !plugin.worlds.isGame(p.getWorld())) return;
        String id = Util.id(it);
        long unit;
        if (id != null) {
            unit = plugin.getConfig().getLong("sell.custom." + id, 0);
        } else {
            unit = it.hasItemMeta() ? 0 : plugin.getConfig().getLong("sell.items." + it.getType().name(), 0);
        }
        if (unit <= 0) {
            Util.msg(p, "&cBu satılmaz.");
            return;
        }
        var d = plugin.data.get(p.getUniqueId());
        String today = java.time.LocalDate.now().toString();
        if (!today.equals(d.day)) {
            d.day = today;
            d.dailySold = 0;
        }
        long gross = unit * it.getAmount() * (100 + 10L * (d.rank - 1)) / 100;
        long cap = plugin.getConfig().getLong("sell.daily-soft-cap", 25000);
        long full = Math.max(0, Math.min(gross, cap - d.dailySold));
        long total = full + (gross - full) / 4;
        p.getInventory().setItem(slot, null);
        plugin.data.add(p.getUniqueId(), total);
        d.dailySold += total;
        Util.bar(p, "&a+" + total + " coin");
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (e.getRawSlot() < 0 || e.getRawSlot() >= h.inv.getSize() || !(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClick() != org.bukkit.event.inventory.ClickType.LEFT && e.getClick() != org.bukkit.event.inventory.ClickType.RIGHT) return;
        Runnable r = h.actions.get(e.getRawSlot());
        // Envanter olayının içinde açma/kapama yapılmaz; bir sonraki tick'e al.
        if (r != null) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline() && !p.isDead() && p.getOpenInventory().getTopInventory().getHolder() == h) r.run();
            });
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        packed.remove(e.getPlayer().getUniqueId());
    }
}
