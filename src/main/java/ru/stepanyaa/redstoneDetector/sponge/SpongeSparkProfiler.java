package ru.stepanyaa.redstoneDetector.sponge;

import ru.stepanyaa.redstoneDetector.ChunkCoordinate;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

public final class SpongeSparkProfiler {
    private final SpongeDetector detector;
    private final Logger logger;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public SpongeSparkProfiler(SpongeDetector detector, Logger logger) {
        this.detector = detector;
        this.logger = logger;
    }

    public boolean start(final ChunkCoordinate coord, double estimate, int seconds) {
        if (coord == null || SpongeApi.pluginContainer("spark") == null
                || !running.compareAndSet(false, true)) return false;
        final int duration = Math.max(10, Math.min(600, seconds));
        if (!execute("spark profiler start")) {
            running.set(false);
            return false;
        }
        final String comment = ("RedstoneDetector chunk=" + coord.world() + ":" + coord.x() + ":" + coord.z()
                + " rd-estimated-mspt=" + String.format(Locale.US, "%.3f", estimate)).replace('"', '_');
        detector.scheduler().delay(duration * 20L, new Runnable() {
            @Override public void run() {
                try { execute("spark profiler stop --comment \"" + comment + "\""); }
                finally { running.set(false); }
            }
        });
        return true;
    }

    private boolean execute(String command) {
        try {
            Object server = SpongeApi.server();
            Object manager = SpongeApi.call(server, "commandManager");
            Object cause = SpongeApi.call(server, "console");
            for (Method method : manager.getClass().getMethods()) {
                if (!method.getName().equals("process") || method.getParameterTypes().length != 2) continue;
                Class<?>[] params = method.getParameterTypes();
                if (params[0].isInstance(cause) && params[1] == String.class) {
                    Object result = method.invoke(manager, cause, command);
                    return result != null;
                }
            }
        } catch (Throwable failure) {
            logger.fine("Spark command bridge unavailable: " + SpongeApi.describe(failure));
        }
        return false;
    }

    public boolean running() { return running.get(); }
}
