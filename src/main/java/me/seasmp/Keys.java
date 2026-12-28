package me.seasmp;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

/** Tüm PDC anahtarları tek yerde. */
final class Keys {
    static NamespacedKey ITEM, TIER, NPC, TEMP, PLACED;

    static void init(Plugin p) {
        ITEM = new NamespacedKey(p, "item");       // özel eşya kimliği
        TIER = new NamespacedKey(p, "tier");       // olta kademesi
        NPC = new NamespacedKey(p, "npc");         // Kaptan NPC parçaları
        TEMP = new NamespacedKey(p, "temp");       // geçici varlık (boss, binek)
        PLACED = new NamespacedKey(p, "placed");   // chunk: oyuncunun koyduğu cevher blokları
    }
}
