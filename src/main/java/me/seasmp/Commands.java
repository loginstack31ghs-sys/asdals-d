package me.seasmp;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Locale;

final class Commands implements CommandExecutor {
    private final SeaSMP plugin;

    Commands(SeaSMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        if (name.equals("smp")) return admin(s, a);
        if (!(s instanceof Player p)) return true;
        switch (name) {
            case "hub" -> plugin.worlds.travel(p, plugin.worlds.lobby());
            case "bilgi" -> plugin.menus.open(p, Menus.Type.BILGI);
            case "kaptan" -> plugin.menus.open(p, Menus.Type.KAPTAN);
            case "menu" -> plugin.menus.open(p, Menus.Type.MAIN);
            default -> {
            }
        }
        return true;
    }

    private boolean admin(CommandSender s, String[] a) {
        if (!s.hasPermission("seasmp.admin")) return true;
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("npc") && s instanceof Player p) {
            plugin.captain.set(p.getLocation());
            s.sendMessage("Kaptan yerleştirildi.");
        } else if (sub.equals("event") && a.length > 1) {
            if (a[1].equalsIgnoreCase("start")) plugin.events.start();
            else plugin.events.stop(true);
        } else if (sub.equals("coin") && a.length > 2 && Bukkit.getPlayerExact(a[1]) != null) {
            try {
                plugin.data.add(Bukkit.getPlayerExact(a[1]).getUniqueId(), Long.parseLong(a[2]));
                s.sendMessage("Coin verildi.");
            } catch (NumberFormatException e) {
                s.sendMessage("Miktar sayı olmalı.");
            }
        } else if (sub.equals("reload")) {
            plugin.reloadConfig();
            plugin.loadMenus();
            plugin.captain.respawn();
            s.sendMessage("config + menus yenilendi (worlds.yml için restart).");
        } else {
            s.sendMessage("/smp npc | event start/stop | coin <oyuncu> <miktar> | reload");
        }
        return true;
    }
}
