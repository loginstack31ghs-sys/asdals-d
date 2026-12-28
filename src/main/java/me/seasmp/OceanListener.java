package me.seasmp;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

/** Titanyum, oksijen tüpü, su iticisi, Eğil+F menüsü ve modül çekirdekleri. */
final class OceanListener implements Listener {
    private final SeaSMP plugin;
    private final Map<UUID, Long> boost = new HashMap<>();

    OceanListener(SeaSMP plugin) {
        this.plugin = plugin;
    }

    static ItemStack raw(int n) {
        ItemStack i = Util.tagged("titanium_raw", Material.PRISMARINE_SHARD, "&3Ham Titanyum", "&7Döküm Salonu'nda erit.");
        i.setAmount(n);
        return i;
    }

    static ItemStack ingot(int n) {
        ItemStack i = Util.tagged("titanium_ingot", Material.IRON_INGOT, "&bTitanyum Külçe", "&7El Sat ile satılır.");
        i.setAmount(n);
        return i;
    }

    private static Set<String> placed(Chunk c) {
        String s = c.getPersistentDataContainer().getOrDefault(Keys.PLACED, PersistentDataType.STRING, "");
        return new HashSet<>(s.isEmpty() ? List.of() : Arrays.asList(s.split(";")));
    }

    private static void placed(Chunk c, Set<String> set) {
        c.getPersistentDataContainer().set(Keys.PLACED, PersistentDataType.STRING, String.join(";", set));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Block b = e.getBlock();
        if (b.getType() != Material.CYAN_TERRACOTTA || !plugin.worlds.isGame(b.getWorld())) return;
        Set<String> s = placed(b.getChunk());
        s.add(Util.key(b.getLocation()));
        placed(b.getChunk(), s);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMine(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (b.getType() != Material.CYAN_TERRACOTTA || !plugin.worlds.isGame(b.getWorld())) return;
        Set<String> s = placed(b.getChunk());
        if (s.remove(Util.key(b.getLocation()))) {
            placed(b.getChunk(), s); // oyuncunun koyduğu blok: normal düşer
            return;
        }
        e.setDropItems(false);
        if (e.getPlayer().getInventory().getItemInMainHand().getType().name().endsWith("_PICKAXE")) {
            b.getWorld().dropItemNaturally(b.getLocation(), raw(1));
        }
    }

    /** Özel eşyalar vanilla tariflerde harcanamaz. */
    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (Util.id(it) != null) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    /** Oyun dünyasında komut yok: Eğil + F ana menüyü açar. */
    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (e.getPlayer().isSneaking() && plugin.worlds.isGame(e.getPlayer().getWorld())) {
            e.setCancelled(true);
            plugin.menus.open(e.getPlayer(), Menus.Type.MAIN);
        }
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        boolean right = e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK;
        if (!right || e.getHand() != EquipmentSlot.HAND || !plugin.worlds.isGame(p.getWorld())) return;
        ItemStack it = p.getInventory().getItemInMainHand();
        String id = Util.id(it);
        if ("tup".equals(id)) {
            e.setCancelled(true);
            it.setAmount(it.getAmount() - 1);
            int seconds = 90;
            p.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, seconds * 20, 0));
            p.setRemainingAir(p.getMaximumAir());
            return;
        }
        if ("itici".equals(id)) {
            e.setCancelled(true);
            long now = System.currentTimeMillis();
            if (p.isInWater() && boost.getOrDefault(p.getUniqueId(), 0L) <= now) {
                boost.put(p.getUniqueId(), now + 3000);
                p.setVelocity(p.getLocation().getDirection().multiply(1.4));
            }
            return;
        }
        Block b = e.getClickedBlock();
        if (b == null || b.getType() != BlueprintService.CORE || p.isSneaking()) return;
        Claim c = plugin.claims.at(b.getLocation());
        String module = c == null ? null : c.modules.get(Util.key(b.getLocation()));
        if (module == null || !c.member(p.getUniqueId())) return;
        e.setCancelled(true);
        use(p, module);
    }

    private void use(Player p, String module) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        switch (module) {
            case "duman" -> convert(p, hand, Map.of(Material.COD, Material.COOKED_COD, Material.SALMON, Material.COOKED_SALMON));
            case "raf" -> convert(p, hand, Map.of(Material.KELP, Material.DRIED_KELP, Material.ROTTEN_FLESH, Material.LEATHER));
            case "dokum" -> {
                if (!"titanium_raw".equals(Util.id(hand)) || hand.getAmount() < 2) {
                    Util.msg(p, "&7Elinde en az 2 Ham Titanyum tut.");
                    return;
                }
                int n = hand.getAmount() / 2;
                hand.setAmount(hand.getAmount() - n * 2);
                Util.give(p, ingot(n));
            }
            case "tup" -> {
                p.setRemainingAir(p.getMaximumAir());
                p.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, 180 * 20, 0));
                Util.msg(p, "&bCiğerler dolu: 3 dakika.");
            }
            case "infaz", "depo" -> plugin.menus.open(p, Menus.Type.SPAWNER);
            case "garaj" -> plugin.menus.open(p, Menus.Type.BINEK);
            default -> Util.msg(p, "&aAna Kubbe aktif.");
        }
    }

    private void convert(Player p, ItemStack hand, Map<Material, Material> map) {
        Material out = map.get(hand.getType());
        if (out == null || hand.hasItemMeta()) {
            Util.msg(p, "&7Bu eşya burada işlenmez.");
            return;
        }
        p.getInventory().setItemInMainHand(new ItemStack(out, hand.getAmount()));
    }
}
