package ru.stepanyaa.redstoneDetector.integration;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import ru.stepanyaa.redstoneDetector.ChunkCoordinate;
import ru.stepanyaa.redstoneDetector.RedstoneDetector;
import ru.stepanyaa.redstoneDetector.platform.Platforms;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SparkProfiler {
    private final RedstoneDetector plugin;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public SparkProfiler(RedstoneDetector plugin) { this.plugin = plugin; }

    public boolean available() {
        Plugin spark = Bukkit.getPluginManager().getPlugin("spark");
        return spark != null && spark.isEnabled();
    }

    public boolean start(final ChunkCoordinate coord, final double estimatedMspt, int seconds) {
        if (!available() || coord == null || !running.compareAndSet(false, true)) return false;
        final int duration = Math.max(10, Math.min(600, seconds));
        boolean started = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "spark profiler start");
        if (!started) {
            running.set(false);
            return false;
        }
        String comment = ("RedstoneDetector chunk=" + coord.world() + ":" + coord.x() + ":" + coord.z()
                + " rd-estimated-mspt=" + String.format(Locale.US, "%.3f", estimatedMspt))
                .replace('"', '_');
        Platforms.scheduler().delay(duration * 20L, new Runnable() {
            @Override public void run() {
                try {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                            "spark profiler stop --comment \"" + comment + "\"");
                } finally {
                    running.set(false);
                }
            }
        });
        return true;
    }

    public boolean running() { return running.get(); }
}
