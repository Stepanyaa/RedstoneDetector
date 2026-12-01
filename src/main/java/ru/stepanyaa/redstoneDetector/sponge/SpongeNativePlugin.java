package ru.stepanyaa.redstoneDetector.sponge;

import com.google.inject.Inject;
import org.apache.logging.log4j.Logger;
import org.spongepowered.api.Server;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.config.ConfigDir;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.lifecycle.RegisterCommandEvent;
import org.spongepowered.api.event.lifecycle.StartedEngineEvent;
import org.spongepowered.api.event.lifecycle.StoppingEngineEvent;
import org.spongepowered.plugin.PluginContainer;
import org.spongepowered.plugin.builtin.jvm.Plugin;

import java.io.File;
import java.nio.file.Path;
import java.util.logging.Handler;
import java.util.logging.Level;

@Plugin("redstonedetector")
public final class SpongeNativePlugin {
    private final SpongeBootstrap bootstrap;

    @Inject
    public SpongeNativePlugin(
            PluginContainer container,
            @ConfigDir(sharedRoot = false) Path directory,
            Logger logger) {
        java.util.logging.Logger bridge = createLogger(logger);
        this.bootstrap = new SpongeBootstrap(container, directory.toFile(), bridge);
    }

    @Listener
    public void register(RegisterCommandEvent<Command.Raw> event) {
        bootstrap.registerCommands(event);
    }

    @Listener
    public void start(StartedEngineEvent<Server> event) {
        bootstrap.start(event);
    }

    @Listener
    public void stop(StoppingEngineEvent<Server> event) {
        bootstrap.stop();
    }

    private static java.util.logging.Logger createLogger(final Logger logger) {
        java.util.logging.Logger bridge = java.util.logging.Logger.getLogger("RedstoneDetector-Sponge");
        bridge.setUseParentHandlers(false);
        for (Handler handler : bridge.getHandlers()) {
            bridge.removeHandler(handler);
        }
        bridge.addHandler(new Handler() {
            @Override
            public void publish(java.util.logging.LogRecord record) {
                if (record == null || !isLoggable(record)) {
                    return;
                }
                String message = record.getMessage();
                Throwable thrown = record.getThrown();
                Level level = record.getLevel();
                if (level.intValue() >= Level.SEVERE.intValue()) {
                    if (thrown == null) logger.error(message);
                    else logger.error(message, thrown);
                } else if (level.intValue() >= Level.WARNING.intValue()) {
                    if (thrown == null) logger.warn(message);
                    else logger.warn(message, thrown);
                } else if (level.intValue() >= Level.INFO.intValue()) {
                    if (thrown == null) logger.info(message);
                    else logger.info(message, thrown);
                } else {
                    if (thrown == null) logger.debug(message);
                    else logger.debug(message, thrown);
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return bridge;
    }
}
