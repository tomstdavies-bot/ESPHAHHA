package dev.playerfinder;

import java.util.UUID;

/** One player, wherever they are. */
public record Found(UUID id, String name, double x, double y, double z, String dimension, boolean online) {
    public double distance(double px, double py, double pz) {
        double dx = x - px, dy = y - py, dz = z - pz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
