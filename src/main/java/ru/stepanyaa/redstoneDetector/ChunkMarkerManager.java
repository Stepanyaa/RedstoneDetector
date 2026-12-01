package ru.stepanyaa.redstoneDetector;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import ru.stepanyaa.redstoneDetector.platform.Platforms;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ChunkMarkerManager {
    private final RedstoneDetector plugin;
    private final Map<ChunkCoordinate, ArmorStand> active = new ConcurrentHashMap<ChunkCoordinate, ArmorStand>();

    public ChunkMarkerManager(RedstoneDetector plugin) { this.plugin = plugin; }

    public boolean show(final ChunkCoordinate coord, final String label, int seconds) {
        if (coord == null) return false;
        final World world = Bukkit.getWorld(coord.world());
        if (world == null) return false;
        final int duration = Math.max(5, Math.min(300, seconds));
        Platforms.scheduler().runAtChunk(world, coord.x(), coord.z(), new Runnable() {
            @Override public void run() {
                ArmorStand previous = active.remove(coord);
                if (previous != null && previous.isValid()) previous.remove();
                int blockX = coord.x() * 16 + 8;
                int blockZ = coord.z() * 16 + 8;
                int y = Math.max(1, world.getHighestBlockYAt(blockX, blockZ) + 2);
                Location location = new Location(world, blockX + 0.5, y, blockZ + 0.5);
                ArmorStand stand = world.spawn(location, ArmorStand.class);
                stand.setVisible(false);
                stand.setGravity(false);
                stand.setMarker(true);
                stand.setSmall(true);
                stand.setCustomName("§c§lRedstoneDetector §7» §f" + (label == null ? "Lag chunk" : label));
                stand.setCustomNameVisible(true);
                active.put(coord, stand);
                Platforms.scheduler().delay(duration * 20L, new Runnable() {
                    @Override public void run() {
                        Platforms.scheduler().runAtChunk(world, coord.x(), coord.z(), new Runnable() {
                            @Override public void run() {
                                ArmorStand current = active.remove(coord);
                                if (current != null && current.isValid()) current.remove();
                            }
                        });
                    }
                });
            }
        });
        return true;
    }

    public void clear() {
        for (final Map.Entry<ChunkCoordinate, ArmorStand> entry : active.entrySet()) {
            final ChunkCoordinate coord = entry.getKey();
            final ArmorStand stand = entry.getValue();
            World world = Bukkit.getWorld(coord.world());
            if (world == null) continue;
            Platforms.scheduler().runAtChunk(world, coord.x(), coord.z(), new Runnable() {
                @Override public void run() { if (stand.isValid()) stand.remove(); }
            });
        }
        active.clear();
    }
}
