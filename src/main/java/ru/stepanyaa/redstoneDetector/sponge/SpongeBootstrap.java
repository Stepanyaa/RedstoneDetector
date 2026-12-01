package ru.stepanyaa.redstoneDetector.sponge;

import java.io.File;
import java.util.logging.Logger;

public final class SpongeBootstrap {

    private static final String PLUGIN_ID = "redstonedetector";

    private final File dataFolder;
    private final Logger logger;
    private final Object injectedContainer;

    private volatile Object pluginContainer;
    private volatile SpongeDetector detector;
    private volatile SpongeCommands commands;
    private volatile boolean started;

    public SpongeBootstrap(Object pluginContainer, File dataFolder, Logger logger) {
        this.injectedContainer = pluginContainer;
        this.pluginContainer = pluginContainer;
        this.dataFolder = dataFolder;
        this.logger = logger;
        if (!this.dataFolder.isDirectory() && !this.dataFolder.mkdirs()) {
            this.logger.warning("Could not create " + this.dataFolder.getAbsolutePath());
        }
        this.logger.info("RedstoneDetector on Sponge, data folder: " + this.dataFolder.getAbsolutePath());
    }

    private String version() {
        try {
            Object metadata = SpongeApi.callOrNull(container(), "metadata");
            Object version = metadata == null ? null : SpongeApi.callOrNull(metadata, "version");
            if (version != null) {
                return String.valueOf(version);
            }
        } catch (Throwable unavailable) {

        }
        return "1.4.0";
    }

    private Object container() {
        Object cached = pluginContainer;
        if (cached != null) {
            return cached;
        }
        Object resolved = injectedContainer;
        pluginContainer = resolved;
        return resolved;
    }

    public synchronized void registerCommands(Object event) {
        try {
            prepare();
            if (commands != null) {
                commands.register(event, container());
            }
        } catch (Throwable failure) {
            logger.severe("Sponge command registration failed: " + SpongeApi.describe(failure));
        }
    }

    public synchronized void start(Object event) {
        Object engine = SpongeApi.callOrNull(event, "engine");
        if (engine != null) {
            SpongeApi.setServer(engine);
        }
        startup();
    }

    public synchronized void stop() {
        shutdown();
    }

    private synchronized void prepare() throws ReflectiveOperationException {
        if (detector == null) {
            detector = new SpongeDetector(container(), dataFolder, logger, version());
        }
        if (commands == null) {
            commands = new SpongeCommands(detector, logger);
        }
    }

    private synchronized void startup() {
        if (started) {
            return;
        }
        try {
            prepare();
            detector.start();

            started = true;
        } catch (Throwable failure) {
            logger.severe("RedstoneDetector could not start on Sponge: "
                    + SpongeApi.describe(failure));
        }
    }

    private synchronized void shutdown() {
        if (detector != null) {
            detector.stop();
        }
        detector = null;
        commands = null;
        started = false;
        SpongeApi.setServer(null);
    }

    public SpongeDetector detector() {
        return detector;
    }
}
