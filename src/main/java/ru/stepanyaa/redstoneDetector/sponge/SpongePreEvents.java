package ru.stepanyaa.redstoneDetector.sponge;

import ru.stepanyaa.redstoneDetector.ChunkCoordinate;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

public final class SpongePreEvents {

    private final SpongeDetector detector;

    private SpongePreEvents(SpongeDetector detector) {
        this.detector = detector;
    }

    public static void register(final SpongeDetector detector, Object pluginContainer,
            Logger logger) {
        final Class<?> eventClass = SpongeApi.typeOrNull(
                "org.spongepowered.api.event.block.ChangeBlockEvent$Pre");
        if (eventClass == null) {
            logger.info("This Sponge API has no ChangeBlockEvent.Pre; "
                    + "redstone is stopped on the regular block events instead.");
            return;
        }
        try {
            Class<?> listenerClass = SpongeApi.type("org.spongepowered.api.event.EventListener");
            final SpongePreEvents handler = new SpongePreEvents(detector);
            Object listener = Proxy.newProxyInstance(SpongePreEvents.class.getClassLoader(),
                    new Class<?>[]{listenerClass}, new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) {
                            if ("handle".equals(method.getName()) && args != null
                                    && args.length == 1) {
                                handler.onPre(args[0]);
                                return null;
                            }
                            if ("hashCode".equals(method.getName())) {
                                return Integer.valueOf(System.identityHashCode(proxy));
                            }
                            if ("equals".equals(method.getName())) {
                                return Boolean.valueOf(proxy == args[0]);
                            }
                            if ("toString".equals(method.getName())) {
                                return "RedstoneDetectorPreBlockEvents";
                            }
                            return null;
                        }
                    });
            SpongeApi.registerListener(SpongeApi.eventManager(), pluginContainer,
                    eventClass, listener);
            logger.info("Registered the early block change listener.");
        } catch (Throwable failure) {
            logger.warning("Could not register the early block change listener: "
                    + SpongeApi.describe(failure));
        }
    }

    private void onPre(Object event) {
        for (ChunkCoordinate coord : positions(event)) {
            if (detector.isSuppressed(coord) || detector.engine().isFrozen(coord)) {
                cancel(event);
                return;
            }
        }
    }

    private List<ChunkCoordinate> positions(Object event) {
        List<ChunkCoordinate> found = new ArrayList<ChunkCoordinate>();
        try {
            Object locations = SpongeApi.callOrNull(event, "locations");
            if (locations != null) {
                for (Object location : SpongeApi.iterable(locations)) {
                    int x = SpongeApi.integer(SpongeApi.callOrNull(location, "blockX"), 0);
                    int z = SpongeApi.integer(SpongeApi.callOrNull(location, "blockZ"), 0);
                    Object key = SpongeApi.callOrNull(location, "worldKey");
                    String world = key == null ? "minecraft:overworld" : String.valueOf(key);
                    found.add(new ChunkCoordinate(world, x >> 4, z >> 4));
                }
            }
        } catch (Throwable ignored) {
        }
        return found;
    }

    private void cancel(Object event) {
        try {
            Class<?> cancellable = SpongeApi.typeOrNull(
                    "org.spongepowered.api.event.Cancellable");
            if (cancellable != null && cancellable.isInstance(event)) {
                Method setter = SpongeApi.method(cancellable, "setCancelled", boolean.class);
                setter.invoke(event, Boolean.TRUE);
            }
        } catch (Throwable ignored) {
        }
    }
}
