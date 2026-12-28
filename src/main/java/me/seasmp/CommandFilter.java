package me.seasmp;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.server.ServerCommandEvent;

import java.util.Locale;
import java.util.Set;

/** Oyun dünyalarında tek komut: /hub. Namespace'li başka komutlar (minecraft:tp vb.) de engellenir. */
final class CommandFilter implements Listener {
    private static final Set<String> ALLOWED = Set.of("hub", "seasmp:hub");
    private final SeaSMP plugin;

    CommandFilter(SeaSMP plugin) {
        this.plugin = plugin;
    }

    private boolean restricted(Player p) {
        return plugin.worlds.isGame(p.getWorld()) && !p.hasPermission("seasmp.bypass.commands");
    }

    private static String label(String message) {
        String body = message.substring(1).strip();
        int space = body.indexOf(' ');
        // Locale.ROOT: Türkçe JVM'de I -> ı dönüşümü filtreyi bozmasın.
        return (space < 0 ? body : body.substring(0, space)).toLowerCase(Locale.ROOT);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void first(PlayerCommandPreprocessEvent e) {
        String label = label(e.getMessage());
        if (label.equals("stop") && e.getPlayer().isOp()) plugin.shuttingDown = true;
        if (restricted(e.getPlayer()) && !ALLOWED.contains(label)) {
            e.setCancelled(true);
            Util.msg(e.getPlayer(), "&cBurada sadece &e/hub &ckullanılabilir. &7Menü: &fEğil + F");
        }
    }

    /** Başka bir eklenti iptali geri alırsa tekrar iptal et. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void last(PlayerCommandPreprocessEvent e) {
        if (restricted(e.getPlayer()) && !ALLOWED.contains(label(e.getMessage()))) e.setCancelled(true);
    }

    @EventHandler
    public void onSend(PlayerCommandSendEvent e) {
        if (restricted(e.getPlayer())) e.getCommands().removeIf(c -> !ALLOWED.contains(c.toLowerCase(Locale.ROOT)));
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        e.getPlayer().updateCommands();
    }

    @EventHandler
    public void onConsole(ServerCommandEvent e) {
        String c = e.getCommand().strip().toLowerCase(Locale.ROOT);
        if (c.equals("stop") || c.equals("restart")) plugin.shuttingDown = true;
    }
}
