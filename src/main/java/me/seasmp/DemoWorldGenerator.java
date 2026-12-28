package me.seasmp;

import org.bukkit.Material;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

import java.util.List;
import java.util.Random;

/** Hafif deneme haritaları: HARBOR (boşlukta liman), OCEAN (ada + cevherli deniz), STORM (koyu kayalı deniz). */
final class DemoWorldGenerator extends ChunkGenerator {
    static final int SEA = 62;
    private final String type;

    DemoWorldGenerator(String type) {
        this.type = type.toUpperCase(java.util.Locale.ROOT);
    }

    @Override
    public void generateNoise(WorldInfo info, Random random, int cx, int cz, ChunkData d) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int wx = cx * 16 + x, wz = cz * 16 + z;
                double dist = Math.sqrt((double) wx * wx + (double) wz * wz);
                if (type.equals("HARBOR")) {
                    harbor(d, x, z, wx, wz, dist);
                    continue;
                }
                boolean storm = type.equals("STORM");
                int floor = (int) (36 + Math.sin(wx / 23.0) * 5 + Math.cos(wz / 31.0) * 6);
                d.setBlock(x, info.getMinHeight(), z, Material.BEDROCK);
                d.setRegion(x, info.getMinHeight() + 1, z, x + 1, floor, z + 1, Material.STONE);
                d.setBlock(x, floor, z, storm ? Material.BLACK_TERRACOTTA : Material.SAND);
                d.setRegion(x, floor + 1, z, x + 1, SEA + 1, z + 1, Material.WATER);
                if (random.nextInt(storm ? 90 : 160) == 0) {
                    d.setBlock(x, floor, z, Material.CYAN_TERRACOTTA); // Titanyum damarı
                }
                if (dist < 26) { // Merkez Liman adası
                    int top = dist < 20 ? SEA + 2 : SEA + 1;
                    d.setRegion(x, floor, z, x + 1, top, z + 1, Material.STONE);
                    d.setBlock(x, top, z, dist < 8 ? Material.ORANGE_TERRACOTTA
                            : dist < 20 ? (storm ? Material.GRAY_TERRACOTTA : Material.BROWN_TERRACOTTA) : Material.SAND);
                }
            }
        }
    }

    private void harbor(ChunkData d, int x, int z, int wx, int wz, double dist) {
        if (dist < 24) {
            d.setBlock(x, 63, z, Material.STONE);
            d.setBlock(x, 64, z, dist < 5 ? Material.ORANGE_TERRACOTTA
                    : dist > 22 ? Material.BLUE_TERRACOTTA : Material.WHITE_TERRACOTTA);
        }
        if (Math.abs(wx) <= 2 && wz >= 23 && wz < 40) d.setBlock(x, 64, z, Material.BROWN_TERRACOTTA); // iskele
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo info) {
        Biome biome = type.equals("HARBOR") ? Biome.PLAINS : Biome.DEEP_OCEAN;
        return new BiomeProvider() {
            @Override
            public Biome getBiome(WorldInfo w, int x, int y, int z) {
                return biome;
            }

            @Override
            public List<Biome> getBiomes(WorldInfo w) {
                return List.of(biome);
            }
        };
    }
}
