package me.seasmp;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.Powerable;
import org.bukkit.entity.*;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Objects;

final class ProtectionListener implements Listener {
    private final SeaSMP plugin;

    ProtectionListener(SeaSMP plugin) {
        this.plugin = plugin;
    }

    private boolean denied(Player p, Block b) {
        if (!plugin.worlds.isGame(b.getWorld()) || p.hasPermission("seasmp.bypass.protect")) return false;
        if (plugin.worlds.inSafeZone(b.getLocation())) return true;
        Claim c = plugin.claims.at(b.getLocation());
        return c != null && !c.member(p.getUniqueId());
    }

    private void guard(Cancellable e, Player p, Block b) {
        if (denied(p, b)) {
            e.setCancelled(true);
            Util.bar(p, "&cBurası korumalı.");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        guard(e, e.getPlayer(), e.getBlock());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        guard(e, e.getPlayer(), e.getBlock());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        guard(e, e.getPlayer(), e.getBlock());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        guard(e, e.getPlayer(), e.getBlock());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null) return;
        if (e.getAction() == Action.PHYSICAL) {
            if (denied(e.getPlayer(), b)) e.setCancelled(true);
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        BlockData bd = b.getBlockData();
        boolean locked = b.getState() instanceof Container || bd instanceof Openable || bd instanceof Powerable
                || b.getType() == Material.SPAWNER || b.getType() == BlueprintService.CORE;
        ItemStack it = e.getItem();
        // Kilitli olmayan bloklarda da yumurta/çakmak/kemik tozu gibi kullanım engellenir.
        if (!denied(e.getPlayer(), b)) return;
        if (locked) e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        if (it != null && it.getType().name().matches(".*(SPAWN_EGG|FLINT_AND_STEEL|FIRE_CHARGE|BONE_MEAL|_BOAT|MINECART|ARMOR_STAND|END_CRYSTAL|_AXE|_HOE|_SHOVEL|_DYE|INK_SAC|HONEYCOMB)$")) {
            e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent e) {
        Entity t = e.getRightClicked();
        if (t instanceof Hanging || t instanceof org.bukkit.inventory.InventoryHolder && !(t instanceof Player)) guard(e, e.getPlayer(), t.getLocation().getBlock());
    }

    @EventHandler(ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        guard(e, e.getPlayer(), e.getRightClicked().getLocation().getBlock());
    }

    @EventHandler(ignoreCancelled = true)
    public void onDecorDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof ArmorStand || e.getEntity() instanceof Hanging)) return;
        Block b = e.getEntity().getLocation().getBlock();
        if (!plugin.worlds.isGame(b.getWorld())) return;
        if (e.getDamager() instanceof Player p) guard(e, p, b);
        else if (plugin.claims.at(b.getLocation()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHanging(HangingBreakByEntityEvent e) {
        Block b = e.getEntity().getLocation().getBlock();
        if (e.getRemover() instanceof Player p) guard(e, p, b);
        else if (plugin.worlds.isGame(b.getWorld()) && plugin.claims.at(b.getLocation()) != null) e.setCancelled(true);
    }

    private boolean shielded(Block b) {
        return plugin.worlds.isGame(b.getWorld())
                && (plugin.worlds.inSafeZone(b.getLocation()) || plugin.claims.at(b.getLocation()) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::shielded);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(this::shielded);
    }

    private boolean foreign(Block from, Block to) {
        if (!plugin.worlds.isGame(from.getWorld())) return false;
        if (plugin.worlds.inSafeZone(to.getLocation()) && !plugin.worlds.inSafeZone(from.getLocation())) return true;
        Claim a = plugin.claims.at(from.getLocation()), b = plugin.claims.at(to.getLocation());
        return b != null && (a == null || !Objects.equals(a.owner, b.owner));
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (foreign(e.getBlock(), e.getToBlock())) e.setCancelled(true);
    }

    private boolean badPiston(Block piston, List<Block> moved, BlockFace dir) {
        if (!plugin.worlds.isGame(piston.getWorld())) return false;
        if (foreign(piston, piston.getRelative(dir))) return true;
        for (Block b : moved) {
            if (b.getType() == Material.CYAN_TERRACOTTA || foreign(piston, b) || foreign(piston, b.getRelative(dir))) return true;
        }
        return false;
    }

    @EventHandler(ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent e) {
        if (badPiston(e.getBlock(), e.getBlocks(), e.getDirection())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent e) {
        if (badPiston(e.getBlock(), e.getBlocks(), e.getDirection())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (shielded(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (e.getPlayer() == null && shielded(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onChange(EntityChangeBlockEvent e) {
        if (!(e.getEntity() instanceof Player) && !(e.getEntity() instanceof FallingBlock) && shielded(e.getBlock())) {
            e.setCancelled(true);
        }
    }

    /** Komşu claim'den huniyle çalmayı keser. */
    @EventHandler(ignoreCancelled = true)
    public void onHopper(InventoryMoveItemEvent e) {
        var from = e.getSource().getLocation();
        var to = e.getDestination().getLocation();
        if (from == null || to == null || !plugin.worlds.isGame(from.getWorld())) return;
        Claim a = plugin.claims.at(from), b = plugin.claims.at(to);
        if (!Objects.equals(a == null ? null : a.owner, b == null ? null : b.owner)) e.setCancelled(true);
    }

    // ---------- coin'li spawner: gerçek mob doğmaz ----------

    @EventHandler(ignoreCancelled = true)
    public void onSpawnerSpawn(SpawnerSpawnEvent e) {
        if (e.getSpawner() != null && plugin.worlds.isGame(e.getLocation().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawnerPlace(BlockPlaceEvent e) {
        String id = Util.id(e.getItemInHand());
        if (id == null) return;
        if (!id.startsWith("spawner:")) {
            e.setCancelled(true); // özel eşyalar blok olarak koyulamaz (kimlik kaybı)
            return;
        }
        Claim c = plugin.claims.at(e.getBlock().getLocation());
        int max = plugin.getConfig().getInt("spawner.max-per-claim", 8);
        if (c == null || !c.member(e.getPlayer().getUniqueId()) || c.spawners.size() >= max) {
            e.setCancelled(true);
            Util.msg(e.getPlayer(), "&cSpawner sadece kendi claim'ine konur (chunk başı " + max + ").");
            return;
        }
        c.spawners.put(Util.key(e.getBlock().getLocation()), id.substring(8));
        plugin.claims.save();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpecialBreak(BlockBreakEvent e) {
        Claim c = plugin.claims.at(e.getBlock().getLocation());
        if (c == null) return;
        String key = Util.key(e.getBlock().getLocation());
        String type = c.spawners.remove(key);
        if (type != null) {
            e.setDropItems(false);
            e.setExpToDrop(0);
            e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation(), AutoKillSpawnerTask.spawnerItem(type));
            plugin.claims.save();
        } else if (c.modules.remove(key) != null) {
            plugin.claims.save();
            Util.msg(e.getPlayer(), "&eModül çekirdeği söküldü.");
        }
    }
}
