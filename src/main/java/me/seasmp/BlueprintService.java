package me.seasmp;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Slab;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.*;

/**
 * Oto-Build ve özel şablonlar. Kural: yerleştirilen HER blok önce envanterden tüketilir.
 * Yerleştirilemeyen blok iade edilir -> yoktan blok var olamaz.
 */
final class BlueprintService implements Listener {
    record Cell(int x, int y, int z, BlockData data) {
    }

    record Pending(String id, List<Cell> cells, Location origin, long expires) {
    }

    private static final class Job {
        final UUID owner;
        final Location origin;
        final Deque<Cell> queue;
        final String module;
        final Claim claim;
        final Map<Material, Integer> refunds = new HashMap<>();

        Job(UUID owner, Location origin, List<Cell> cells, String module, Claim claim) {
            this.owner = owner;
            this.origin = origin;
            this.queue = new ArrayDeque<>(cells);
            this.module = module;
            this.claim = claim;
        }
    }

    static final Material CORE = Material.CHISELED_STONE_BRICKS;
    static final Map<String, int[]> SIZES = new LinkedHashMap<>(); // en, yükseklik, boy
    private static final Map<String, Material[]> PALETTE = new HashMap<>();

    static {
        def("kubbe", 11, 6, 11, Material.WHITE_TERRACOTTA, Material.LIGHT_BLUE_STAINED_GLASS);
        def("duman", 5, 4, 5, Material.BROWN_TERRACOTTA, Material.GRAY_TERRACOTTA);
        def("dokum", 7, 5, 7, Material.RED_TERRACOTTA, Material.BLACK_TERRACOTTA);
        def("tup", 5, 4, 5, Material.LIGHT_BLUE_TERRACOTTA, Material.WHITE_TERRACOTTA);
        def("infaz", 7, 4, 7, Material.GRAY_TERRACOTTA, Material.PURPLE_TERRACOTTA);
        def("depo", 7, 4, 3, Material.ORANGE_TERRACOTTA, Material.BROWN_TERRACOTTA);
        def("raf", 5, 3, 3, Material.YELLOW_TERRACOTTA, Material.BROWN_TERRACOTTA);
        def("garaj", 9, 5, 9, Material.CYAN_TERRACOTTA, Material.BLUE_TERRACOTTA);
    }

    private static void def(String id, int w, int h, int d, Material wall, Material trim) {
        SIZES.put(id, new int[]{w, h, d});
        PALETTE.put(id, new Material[]{wall, trim});
    }

    private final SeaSMP plugin;
    private final Map<UUID, Location[]> selections = new HashMap<>();
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Job> jobs = new HashMap<>();

    BlueprintService(SeaSMP plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    /** Hazır modül: kabuk + köşe süsü + içi boş + girişte kapı boşluğu + ortada çekirdek (lodestone). */
    static List<Cell> module(String id) {
        int[] s = SIZES.get(id);
        Material[] pal = PALETTE.get(id);
        BlockData wall = pal[0].createBlockData(), trim = pal[1].createBlockData(), air = Material.AIR.createBlockData();
        List<Cell> out = new ArrayList<>();
        double r = s[0] / 2.0;
        for (int y = 0; y < s[1]; y++) {
            for (int x = 0; x < s[0]; x++) {
                for (int z = 0; z < s[2]; z++) {
                    boolean shell, corner = false;
                    if (id.equals("kubbe")) {
                        double dx = x - r + 0.5, dz = z - r + 0.5, dist = Math.sqrt(dx * dx + y * y * 0.9 + dz * dz);
                        if (y > 0 && dist > r) continue;
                        if (y == 0 && Math.sqrt(dx * dx + dz * dz) > r) continue;
                        shell = y == 0 || dist > r - 1.2;
                        corner = y > 1 && (x % 3 != 0 && z % 3 != 0);
                    } else {
                        shell = x == 0 || z == 0 || y == 0 || y == s[1] - 1 || x == s[0] - 1 || z == s[2] - 1;
                        corner = (x == 0 || x == s[0] - 1) && (z == 0 || z == s[2] - 1) || y == s[1] - 1;
                    }
                    boolean door = z == 0 && x == s[0] / 2 && (y == 1 || y == 2);
                    if (id.equals("kubbe")) door = z <= 1 && x == s[0] / 2 && (y == 1 || y == 2);
                    if (x == s[0] / 2 && y == 1 && z == s[2] / 2) {
                        out.add(new Cell(x, y, z, CORE.createBlockData()));
                    } else {
                        out.add(new Cell(x, y, z, !shell || door ? air : corner ? trim : wall));
                    }
                }
            }
        }
        return out;
    }

    static Map<Material, Integer> cost(List<Cell> cells) {
        Map<Material, Integer> m = new TreeMap<>();
        for (Cell c : cells) {
            if (!c.data().getMaterial().isAir()) m.merge(c.data().getMaterial(), units(c.data()), Integer::sum);
        }
        return m;
    }

    private static int units(BlockData d) {
        return d instanceof Slab s && s.getType() == Slab.Type.DOUBLE ? 2 : 1;
    }

    private static int plain(Player p, Material m) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it != null && it.getType() == m && !it.hasItemMeta()) n += it.getAmount();
        }
        return n;
    }

    private static void consume(Player p, Material m, int need) {
        ItemStack[] c = p.getInventory().getStorageContents();
        for (int i = 0; i < c.length && need > 0; i++) {
            if (c[i] == null || c[i].getType() != m || c[i].hasItemMeta()) continue;
            int take = Math.min(need, c[i].getAmount());
            need -= take;
            if (take == c[i].getAmount()) c[i] = null;
            else c[i].setAmount(c[i].getAmount() - take);
        }
        p.getInventory().setStorageContents(c);
    }

    /** İlk tık önizleme, aynı yerde ikinci tık inşa. */
    void request(Player p, String id, List<Cell> cells) {
        if (jobs.containsKey(p.getUniqueId())) {
            Util.msg(p, "&cBitmemiş bir inşaatın var.");
            return;
        }
        Location origin = p.getLocation().getBlock().getLocation().add(1, -1, 1);
        Pending prev = pending.get(p.getUniqueId());
        if (prev == null || !prev.id().equals(id) || prev.expires() < System.currentTimeMillis()
                || prev.origin().getWorld() != origin.getWorld() || prev.origin().distanceSquared(origin) > 2) {
            pending.put(p.getUniqueId(), new Pending(id, cells, origin, System.currentTimeMillis() + 30_000));
            outline(p, origin, cells);
            Util.msg(p, "&eÖnizleme: güneydoğuna kurulacak. Aynı yerde tekrar seç = inşa.");
            cost(cells).forEach((m, n) -> p.sendMessage(Util.c("&7 - " + m.name() + ": " + plain(p, m) + "/" + n)));
            return;
        }
        pending.remove(p.getUniqueId());
        start(p, id, cells, prev.origin());
    }

    private void outline(Player p, Location o, List<Cell> cells) {
        int w = 0, h = 0, d = 0;
        for (Cell c : cells) {
            w = Math.max(w, c.x() + 1);
            h = Math.max(h, c.y() + 1);
            d = Math.max(d, c.z() + 1);
        }
        for (int x = 0; x <= w; x++) {
            for (int y = 0; y <= h; y++) {
                for (int z = 0; z <= d; z++) {
                    int edges = (x == 0 || x == w ? 1 : 0) + (y == 0 || y == h ? 1 : 0) + (z == 0 || z == d ? 1 : 0);
                    if (edges >= 2) p.spawnParticle(Particle.END_ROD, o.getX() + x, o.getY() + y, o.getZ() + z, 1, 0, 0, 0, 0);
                }
            }
        }
    }

    private static boolean replaceable(Block b) {
        return b.getType().isAir() || b.getType() == Material.WATER || b.getType() == Material.SEAGRASS
                || b.getType() == Material.TALL_SEAGRASS || b.getType() == Material.KELP_PLANT || b.getType() == Material.KELP;
    }

    private void start(Player p, String id, List<Cell> cells, Location o) {
        Claim anchorClaim = null;
        String anchorKey = null;
        for (Cell c : cells) {
            Location l = o.clone().add(c.x(), c.y(), c.z());
            Claim claim = plugin.claims.at(l);
            if (claim == null || !claim.owner.equals(p.getUniqueId()) || l.getY() >= l.getWorld().getMaxHeight()
                    || l.getY() <= l.getWorld().getMinHeight()) {
                Util.msg(p, "&cYapının tamamı kendi claim'inde olmalı. Chunk'ın kuzeybatı köşesinde dur.");
                return;
            }
            boolean air = c.data().getMaterial().isAir();
            if (!air && !replaceable(l.getBlock())) {
                Util.msg(p, "&cAlan boş değil: " + Util.key(l));
                return;
            }
            if (SIZES.containsKey(id) && c.data().getMaterial() == CORE && anchorKey == null) {
                anchorClaim = claim;
                anchorKey = Util.key(l);
            }
        }
        Map<Material, Integer> need = cost(cells);
        boolean module = SIZES.containsKey(id);
        long missing = 0;
        for (var e : need.entrySet()) {
            int lack = Math.max(0, e.getValue() - plain(p, e.getKey()));
            // Özel şablonda satın alma yok: elmas bloğu gibi satılabilir şeyler coin'den üretilemesin.
            if (lack > 0 && !module) {
                Util.msg(p, "&cEksik: " + e.getKey() + " " + lack);
                return;
            }
            missing += lack;
        }
        long fee = module ? plugin.getConfig().getLong("modules." + id + ".price", 1000)
                + missing * plugin.getConfig().getLong("build.missing-block-price", 6) : 0;
        if (!plugin.data.take(p.getUniqueId(), fee)) {
            Util.msg(p, "&cGereken: " + fee + " coin (eksik blok " + missing + ")");
            return;
        }
        need.forEach((m, n) -> consume(p, m, n));
        jobs.put(p.getUniqueId(), new Job(p.getUniqueId(), o, cells, anchorKey == null ? null : id + "@" + anchorKey, anchorClaim));
        Util.msg(p, "&aİnşaat başladı.");
    }

    private void tick() {
        if (jobs.isEmpty()) return;
        int budget = plugin.getConfig().getInt("build.blocks-per-tick", 40);
        for (Iterator<Job> it = jobs.values().iterator(); it.hasNext() && budget > 0; ) {
            Job j = it.next();
            while (budget > 0 && !j.queue.isEmpty()) {
                place(j, j.queue.poll());
                budget--;
            }
            if (j.queue.isEmpty()) {
                finish(j);
                it.remove();
            }
        }
    }

    private void place(Job j, Cell c) {
        Block b = j.origin.clone().add(c.x(), c.y(), c.z()).getBlock();
        Claim claim = plugin.claims.at(b.getLocation());
        boolean mine = claim != null && claim.owner.equals(j.owner);
        if (c.data().getMaterial().isAir()) {
            if (mine && b.getType() == Material.WATER) b.setType(Material.AIR, false);
        } else if (mine && replaceable(b)) {
            b.setBlockData(c.data(), false);
        } else {
            j.refunds.merge(c.data().getMaterial(), units(c.data()), Integer::sum);
        }
    }

    private void finish(Job j) {
        if (j.module != null && j.claim != null) {
            String[] m = j.module.split("@");
            Location o = j.origin;
            String[] v = m[1].split(",");
            Block core = o.getWorld().getBlockAt(Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]));
            if (core.getType() == CORE) {
                j.claim.modules.put(m[1], m[0]);
                plugin.claims.save();
            }
        }
        Player p = Bukkit.getPlayer(j.owner);
        j.refunds.forEach((m, n) -> {
            int left = n;
            while (left > 0) {
                ItemStack stack = new ItemStack(m, Math.min(left, m.getMaxStackSize()));
                left -= stack.getAmount();
                if (p != null) Util.give(p, stack);
                else j.origin.getWorld().dropItemNaturally(j.origin, stack);
            }
        });
        if (p != null) Util.msg(p, "&aİnşaat tamamlandı. &7Su altındaysan girişe hemen kapı koy.");
    }

    void finishAll() {
        for (Job j : jobs.values()) {
            while (!j.queue.isEmpty()) place(j, j.queue.poll());
            finish(j);
        }
        jobs.clear();
    }

    // ---------- özel şablon ----------

    @EventHandler
    public void onSelect(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !"wand".equals(Util.id(e.getItem())) || e.getClickedBlock() == null) return;
        int i = e.getAction() == Action.LEFT_CLICK_BLOCK ? 0 : e.getAction() == Action.RIGHT_CLICK_BLOCK ? 1 : -1;
        if (i < 0) return;
        e.setCancelled(true);
        selections.computeIfAbsent(e.getPlayer().getUniqueId(), k -> new Location[2])[i] = e.getClickedBlock().getLocation();
        Util.msg(e.getPlayer(), "&bKöşe " + (i + 1) + " seçildi.");
    }

    private static boolean copyable(BlockData d, Block b) {
        Material m = d.getMaterial();
        String n = m.name();
        return m.isSolid() && m.isItem() && !(b.getState() instanceof org.bukkit.block.TileState)
                && !(d instanceof org.bukkit.block.data.Bisected && !n.endsWith("_STAIRS") && !n.endsWith("TRAPDOOR"))
                && !(d instanceof org.bukkit.block.data.type.Bed) && m != Material.SPAWNER && m != Material.BEDROCK
                && m != Material.LODESTONE && m != Material.CYAN_TERRACOTTA && !n.contains("PISTON")
                && m != Material.RESPAWN_ANCHOR && m != Material.COMPOSTER && m != Material.END_PORTAL_FRAME
                && !n.contains("ORE") && !n.contains("COMMAND") && !n.contains("BARRIER") && m != Material.TURTLE_EGG;
    }

    private File file(UUID id, int slot) {
        return new File(plugin.getDataFolder(), "blueprints/" + id + "-" + slot + ".yml");
    }

    void save(Player p, int slot) {
        Location[] s = selections.get(p.getUniqueId());
        if (s == null || s[0] == null || s[1] == null || s[0].getWorld() != s[1].getWorld()) {
            Util.msg(p, "&cÖnce Mimar Kalemi ile iki köşe seç.");
            return;
        }
        int max = plugin.getConfig().getInt("build.max-side", 16);
        int x0 = Math.min(s[0].getBlockX(), s[1].getBlockX()), y0 = Math.min(s[0].getBlockY(), s[1].getBlockY()),
                z0 = Math.min(s[0].getBlockZ(), s[1].getBlockZ());
        int w = Math.abs(s[0].getBlockX() - s[1].getBlockX()) + 1, h = Math.abs(s[0].getBlockY() - s[1].getBlockY()) + 1,
                d = Math.abs(s[0].getBlockZ() - s[1].getBlockZ()) + 1;
        if (w > max || h > max || d > max) {
            Util.msg(p, "&cEn fazla " + max + "x" + max + "x" + max);
            return;
        }
        List<String> lines = new ArrayList<>();
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                for (int z = 0; z < d; z++) {
                    Block b = s[0].getWorld().getBlockAt(x0 + x, y0 + y, z0 + z);
                    Claim c = plugin.claims.at(b.getLocation());
                    if (c == null || !c.owner.equals(p.getUniqueId())) {
                        Util.msg(p, "&cSeçim tamamen kendi claim'inde olmalı.");
                        return;
                    }
                    BlockData bd = b.getBlockData();
                    if (bd.getMaterial().isAir()) {
                        lines.add(x + " " + y + " " + z + " minecraft:air");
                    } else if (copyable(bd, b)) {
                        if (bd instanceof Waterlogged wl) wl.setWaterlogged(false);
                        lines.add(x + " " + y + " " + z + " " + bd.getAsString());
                    }
                }
            }
        }
        YamlConfiguration y = new YamlConfiguration();
        y.set("cells", lines);
        file(p.getUniqueId(), slot).getParentFile().mkdirs();
        plugin.data.write(file(p.getUniqueId(), slot), y.saveToString());
        Util.msg(p, "&aŞablon " + slot + " kaydedildi (sandık/spawner/cevher kopyalanmaz).");
    }

    void load(Player p, int slot) {
        File f = file(p.getUniqueId(), slot);
        if (!f.exists()) {
            Util.msg(p, "&cBu yuva boş.");
            return;
        }
        List<Cell> cells = new ArrayList<>();
        for (String line : YamlConfiguration.loadConfiguration(f).getStringList("cells")) {
            String[] v = line.split(" ", 4);
            cells.add(new Cell(Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]), Bukkit.createBlockData(v[3])));
        }
        request(p, "sablon" + slot, cells);
    }
}
