package me.seasmp;

import java.util.*;

/** Bir chunk'lık claim. Giriş herkese açık; sandık/kapı/üretim panelleri sahip ve ortaklara ait. */
final class Claim {
    final String world;
    final int x, z;
    final UUID owner;
    final Set<UUID> trusted = new HashSet<>();
    final Map<String, String> spawners = new LinkedHashMap<>(); // konum -> tür
    final Map<String, String> modules = new LinkedHashMap<>();  // çapa konumu -> modül
    final Map<String, Long> vault = new LinkedHashMap<>();      // materyal -> adet
    long xp;
    int progress;

    Claim(String world, int x, int z, UUID owner) {
        this.world = world;
        this.x = x;
        this.z = z;
        this.owner = owner;
    }

    boolean member(UUID id) {
        return owner.equals(id) || trusted.contains(id);
    }

    boolean has(String module) {
        return modules.containsValue(module);
    }

    String id() {
        return world + ";" + x + ";" + z;
    }
}
