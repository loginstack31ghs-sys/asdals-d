package me.seasmp;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

final class FishingService implements Listener {
    record Legend(String id, Material m, String name, PotionEffectType effect, int level, int seconds) {
    }

    static final List<Legend> LEGENDS = List.of(
            new Legend("kopekdisi", Material.COD, "&c&lKöpek Dişi", PotionEffectType.STRENGTH, 0, 30),
            new Legend("orkinos", Material.SALMON, "&6&lZırhlı Orkinos", PotionEffectType.RESISTANCE, 0, 30),
            new Legend("yilan", Material.TROPICAL_FISH, "&e&lFırtına Yılanı", PotionEffectType.SPEED, 1, 30),
            new Legend("fener", Material.PUFFERFISH, "&b&lDerin Fener", PotionEffectType.DOLPHINS_GRACE, 0, 45));

    private record Spot(int x, int z, int yaw, int count) {
    }

    private final SeaSMP plugin;
    private final Map<UUID, Spot> spots = new HashMap<>();

    FishingService(SeaSMP plugin) {
        this.plugin = plugin;
    }

    static int tier(ItemStack rod) {
        if (rod == null || rod.getType() != Material.FISHING_ROD || !rod.hasItemMeta()) return 0;
        return rod.getItemMeta().getPersistentDataContainer().getOrDefault(Keys.TIER, PersistentDataType.INTEGER, 0);
    }

    /** Elde tutulan oltayı yerinde yükseltir (yeni eşya üretilmez). */
    void upgrade(Player p) {
        ItemStack rod = p.getInventory().getItemInMainHand();
        if (rod.getType() != Material.FISHING_ROD) {
            Util.msg(p, "&cElinde olta tut.");
            return;
        }
        int next = tier(rod) + 1;
        List<Long> prices = plugin.getConfig().getLongList("fishing.rod-prices");
        if (next > prices.size()) {
            Util.msg(p, "&eOltan en üst kademede.");
            return;
        }
        long price = prices.get(next - 1);
        if (!plugin.data.take(p.getUniqueId(), price)) {
            Util.msg(p, "&cGereken: " + price + " coin");
            return;
        }
        ItemMeta m = rod.getItemMeta();
        m.getPersistentDataContainer().set(Keys.TIER, PersistentDataType.INTEGER, next);
        m.setDisplayName(Util.c("&bDeniz Oltası &7[Kademe " + next + "]"));
        m.addEnchant(Enchantment.LURE, Math.min(3, next), true);
        m.addEnchant(Enchantment.UNBREAKING, Math.min(3, next), true);
        rod.setItemMeta(m);
        Util.msg(p, "&aOlta kademe " + next + " oldu.");
    }

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(e.getCaught() instanceof Item caught)) return;
        Player p = e.getPlayer();
        if (!plugin.worlds.isGame(p.getWorld())) return;
        FishHook hook = e.getHook();
        int tier = Math.max(tier(p.getInventory().getItemInMainHand()), tier(p.getInventory().getItemInOffHand()));
        var l = p.getLocation();
        Spot s = spots.get(p.getUniqueId());
        int yaw = Math.round(l.getYaw() / 5f);
        int count = s != null && s.x() == l.getBlockX() && s.z() == l.getBlockZ() && s.yaw() == yaw ? s.count() + 1 : 0;
        spots.put(p.getUniqueId(), new Spot(l.getBlockX(), l.getBlockZ(), yaw, count));
        // AFK makro: aynı nokta + aynı bakışla uzun seri -> efsanevi yok.
        if (!hook.isInOpenWater() || count > plugin.getConfig().getInt("fishing.afk-limit", 25)) return;
        double chance = plugin.getConfig().getDouble("fishing.legend-base", 0.01)
                + tier * plugin.getConfig().getDouble("fishing.legend-per-tier", 0.0025);
        if (ThreadLocalRandom.current().nextDouble() >= chance) return;
        Legend f = LEGENDS.get(ThreadLocalRandom.current().nextInt(LEGENDS.size()));
        caught.setItemStack(Util.tagged("fish:" + f.id(), f.m(), f.name(),
                "&7Sağ tık: " + f.seconds() + " sn savaş gücü", "&7Balık Tüccarı satın alır."));
        org.bukkit.Bukkit.broadcastMessage(Util.c("&b" + p.getName() + " &fefsanevi balık yakaladı: " + f.name()));
    }

    static Legend legend(ItemStack it) {
        String id = Util.id(it);
        if (id == null || !id.startsWith("fish:")) return null;
        return LEGENDS.stream().filter(f -> f.id().equals(id.substring(5))).findFirst().orElse(null);
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Legend f = legend(e.getItem());
        if (f == null || e.getHand() == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        var d = plugin.data.get(p.getUniqueId());
        long now = System.currentTimeMillis();
        if (d.fishReadyAt > now) {
            Util.bar(p, "&cBalık gücü: " + (d.fishReadyAt - now) / 1000 + " sn sonra");
            return;
        }
        // Bekleme süresi diske yazılır: çık-gir ile sıfırlanmaz.
        d.fishReadyAt = now + plugin.getConfig().getInt("fishing.buff-cooldown-seconds", 120) * 1000L;
        ItemStack hand = e.getHand() == EquipmentSlot.HAND ? p.getInventory().getItemInMainHand() : p.getInventory().getItemInOffHand();
        hand.setAmount(hand.getAmount() - 1);
        p.addPotionEffect(new PotionEffect(f.effect(), f.seconds() * 20, f.level()));
        Util.msg(p, f.name() + " &fgücü aktif!");
    }

    @EventHandler(ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        if (legend(e.getItem()) != null) e.setCancelled(true);
    }
}
