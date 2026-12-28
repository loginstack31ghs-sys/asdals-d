package me.seasmp;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Tek renk bloklardan (terracotta) BlockDisplay modelleri. Tick maliyeti yoktur. */
final class ModelBuilder {
    record Part(Material m, float x, float y, float z, float sx, float sy, float sz) {
    }

    private static Part p(Material m, double x, double y, double z, double sx, double sy, double sz) {
        return new Part(m, (float) x, (float) y, (float) z, (float) sx, (float) sy, (float) sz);
    }

    /** Kaptan: bot, pantolon, ceket, kollar, kafa, sakal, göz, şapka. */
    static List<Part> captain(Material coat, Material hat) {
        return List.of(
                p(Material.BLACK_TERRACOTTA, -0.25, 0, -0.14, 0.22, 0.2, 0.30),
                p(Material.BLACK_TERRACOTTA, 0.03, 0, -0.14, 0.22, 0.2, 0.30),
                p(Material.GRAY_TERRACOTTA, -0.24, 0.2, -0.11, 0.20, 0.55, 0.22),
                p(Material.GRAY_TERRACOTTA, 0.04, 0.2, -0.11, 0.20, 0.55, 0.22),
                p(coat, -0.28, 0.75, -0.15, 0.56, 0.68, 0.30),
                p(Material.YELLOW_TERRACOTTA, -0.03, 0.8, 0.15, 0.06, 0.55, 0.02),
                p(coat, -0.45, 0.78, -0.10, 0.17, 0.64, 0.20),
                p(coat, 0.28, 0.78, -0.10, 0.17, 0.64, 0.20),
                p(Material.PINK_TERRACOTTA, -0.45, 0.68, -0.10, 0.17, 0.10, 0.20),
                p(Material.PINK_TERRACOTTA, 0.28, 0.68, -0.10, 0.17, 0.10, 0.20),
                p(Material.PINK_TERRACOTTA, -0.23, 1.43, -0.22, 0.46, 0.44, 0.44),
                p(Material.WHITE_TERRACOTTA, -0.20, 1.43, 0.20, 0.40, 0.18, 0.05),
                p(Material.BLUE_TERRACOTTA, -0.13, 1.68, 0.22, 0.08, 0.06, 0.01),
                p(Material.BLUE_TERRACOTTA, 0.05, 1.68, 0.22, 0.08, 0.06, 0.01),
                p(hat, -0.30, 1.85, -0.28, 0.60, 0.06, 0.62),
                p(hat, -0.22, 1.91, -0.20, 0.44, 0.18, 0.40));
    }

    /** Fırtına Golemi (boss gövdesi). */
    static List<Part> golem() {
        return List.of(
                p(Material.CYAN_TERRACOTTA, -0.9, 0, -0.35, 0.65, 1.5, 0.7),
                p(Material.CYAN_TERRACOTTA, 0.25, 0, -0.35, 0.65, 1.5, 0.7),
                p(Material.BLUE_TERRACOTTA, -1.2, 1.5, -0.65, 2.4, 2.0, 1.3),
                p(Material.LIGHT_BLUE_TERRACOTTA, -0.45, 2.15, 0.65, 0.9, 0.7, 0.08),
                p(Material.CYAN_TERRACOTTA, -2.0, 0.9, -0.4, 0.8, 2.5, 0.8),
                p(Material.CYAN_TERRACOTTA, 1.2, 0.9, -0.4, 0.8, 2.5, 0.8),
                p(Material.GRAY_TERRACOTTA, -0.6, 3.5, -0.55, 1.2, 1.0, 1.1),
                p(Material.ORANGE_TERRACOTTA, -0.4, 3.95, 0.55, 0.25, 0.18, 0.04),
                p(Material.ORANGE_TERRACOTTA, 0.15, 3.95, 0.55, 0.25, 0.18, 0.04));
    }

    static List<BlockDisplay> spawn(Location at, List<Part> parts, float yShift) {
        List<BlockDisplay> out = new ArrayList<>(parts.size());
        for (Part part : parts) {
            out.add(at.getWorld().spawn(at, BlockDisplay.class, d -> {
                d.setBlock(part.m().createBlockData());
                d.setTransformation(new Transformation(new Vector3f(part.x(), part.y() + yShift, part.z()),
                        new Quaternionf(), new Vector3f(part.sx(), part.sy(), part.sz()), new Quaternionf()));
                d.setPersistent(false);
            }));
        }
        return out;
    }
}
