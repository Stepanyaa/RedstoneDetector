package ru.stepanyaa.redstoneDetector.sponge;

import ru.stepanyaa.redstoneDetector.ChunkCoordinate;
import ru.stepanyaa.redstoneDetector.core.BlockKinds;
import ru.stepanyaa.redstoneDetector.core.DetectorEngine;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.logging.Logger;

public final class SpongeEvents {

    private static final Class<?> CANCELLABLE =
            SpongeApi.typeOrNull("org.spongepowered.api.event.Cancellable");
    private static final Method SET_CANCELLED = cancelSetter();
    private static final Class<?> SCHEDULED_TICK =
            SpongeApi.typeOrNull("org.spongepowered.api.event.block.TickBlockEvent$Scheduled");
    private static final Class<?> LOCATION_TYPE =
            SpongeApi.typeOrNull("org.spongepowered.api.world.server.ServerLocation");
    private static final Class<?> SNAPSHOT_TYPE =
            SpongeApi.typeOrNull("org.spongepowered.api.block.BlockSnapshot");

    private static Method cancelSetter() {
        try {
            return CANCELLABLE == null ? null
                    : SpongeApi.method(CANCELLABLE, "setCancelled", boolean.class);
        } catch (Throwable unavailable) {
            return null;
        }
    }

    private static final class Hit {
        private ChunkCoordinate coord;
        private int x;
        private int y;
        private int z;
        private String name;
        private String facing;

        private void reset() {
            coord = null;
            x = 0;
            y = 0;
            z = 0;
            name = null;
            facing = null;
        }
    }

    private final Hit hit = new Hit();

    private final SpongeDetector detector;
    private final DetectorEngine engine;
    private final Object pluginContainer;
    private final Logger logger;

    private volatile boolean registered;

    public SpongeEvents(SpongeDetector detector, Object pluginContainer, Logger logger) {
        this.detector = detector;
        this.engine = detector.engine();
        this.pluginContainer = pluginContainer;
        this.logger = logger;
    }

    public synchronized void register() {
        if (registered) {
            return;
        }
        boolean any = false;
        any |= listen("org.spongepowered.api.event.block.NotifyNeighborBlockEvent",
                DetectorEngine.KIND_NEIGHBOR);
        any |= listen("org.spongepowered.api.event.block.ChangeBlockEvent$All",
                DetectorEngine.KIND_PHYSICS);
        any |= listen("org.spongepowered.api.event.block.TickBlockEvent",
                DetectorEngine.KIND_REDSTONE);
        any |= listen("org.spongepowered.api.event.item.inventory.ChangeInventoryEvent$Transfer",
                DetectorEngine.KIND_HOPPER);
        registered = any;
        if (any) {
            logger.info("Registered Sponge block activity listeners.");
        } else {
            logger.warning("No compatible Sponge block activity events were found.");
        }
    }

    private boolean listen(String eventClassName, final int kind) {
        final Class<?> eventClass = SpongeApi.typeOrNull(eventClassName);
        if (eventClass == null) {
            return false;
        }
        try {
            Class<?> listenerClass = SpongeApi.type("org.spongepowered.api.event.EventListener");
            Object listener = Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{listenerClass}, new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) {
                            String name = method.getName();
                            if (name.equals("handle") && args != null && args.length == 1) {
                                int resolved = kind;
                                if (SCHEDULED_TICK != null && SCHEDULED_TICK.isInstance(args[0])) {
                                    resolved = DetectorEngine.KIND_SCHEDULED;
                                }
                                handle(args[0], resolved);
                                return null;
                            }
                            if (name.equals("hashCode")) {
                                return Integer.valueOf(System.identityHashCode(proxy));
                            }
                            if (name.equals("equals")) {
                                return Boolean.valueOf(proxy == args[0]);
                            }
                            if (name.equals("toString")) {
                                return "RedstoneDetectorBlockEvents";
                            }
                            return null;
                        }
                    });
            SpongeApi.registerListener(SpongeApi.eventManager(), pluginContainer,
                    eventClass, listener);
            return true;
        } catch (Throwable failure) {
            logger.warning("Could not listen to " + eventClassName + ": "
                    + SpongeApi.describe(failure));
            return false;
        }
    }

    private void handle(Object event, int kind) {
        if (detector.globalStop()) {
            cancel(event);
            return;
        }
        hit.reset();
        if (!locate(event)) {
            return;
        }
        ChunkCoordinate coord = hit.coord;
        if (coord == null) {
            return;
        }
        Object cause = SpongeApi.callOrNull(event, "cause");
        detector.playerHistory().record(cause, coord, String.valueOf(kind));
        if (detector.isSuppressed(coord) || engine.isFrozen(coord)) {
            cancel(event);
            return;
        }
        if (engine.isIgnored(coord)) {
            return;
        }

        int resolved = kind;
        String name = hit.name;
        if (name != null) {
            if (!engine.settings().ignoredBlocks.isEmpty()
                    && engine.settings().ignoredBlocks.contains(BlockKinds.normalize(name))) {
                return;
            }
            int classified = BlockKinds.of(name);
            if (classified != DetectorEngine.KIND_PHYSICS) {
                resolved = classified;
            }
        }

        if (resolved == DetectorEngine.KIND_HOPPER) {
            if (name == null || !name.toUpperCase(java.util.Locale.ROOT).contains("HOPPER")) return;
            if (detector.shouldThrottleTransfer(coord)) {
                cancel(event);
                return;
            }
        }

        long started = System.nanoTime();
        engine.recordUpdate(coord, resolved);
        long now = System.currentTimeMillis();
        if (hit.name != null) {
            engine.data(coord).topology.record(hit.x, hit.y, hit.z, hit.name, hit.facing, now);
        }
        if (resolved == DetectorEngine.KIND_SCULK || resolved == DetectorEngine.KIND_TRAPDOOR) {
            engine.recordPosition(coord, resolved, hit.x, hit.y, hit.z, now);
        }
        engine.recordNanos(coord, System.nanoTime() - started);
    }

    private void cancel(Object event) {
        Method setter = SET_CANCELLED;
        if (setter == null || CANCELLABLE == null || !CANCELLABLE.isInstance(event)) {
            return;
        }
        try {
            setter.invoke(event, Boolean.TRUE);
        } catch (Throwable ignored) {
            return;
        }
    }

    private boolean locate(Object event) {
        if (fromTargetBlock(event)) {
            return true;
        }
        if (fromCause(event)) {
            return true;
        }
        return fromTransactions(event);
    }

    private boolean fromTargetBlock(Object event) {
        Object snapshot = SpongeApi.callOrNull(event, "targetBlock");
        return snapshot != null && fromSnapshot(snapshot);
    }

    private boolean fromCause(Object event) {
        try {
            Object cause = SpongeApi.callOrNull(event, "cause");
            if (cause == null) {
                return false;
            }
            Method first = SpongeApi.method(cause.getClass(), "first", Class.class);
            if (LOCATION_TYPE != null) {
                Object location = SpongeApi.unwrap(first.invoke(cause, LOCATION_TYPE));
                if (location != null) {
                    hit.x = SpongeApi.integer(SpongeApi.callOrNull(location, "blockX"), 0);
                    hit.y = SpongeApi.integer(SpongeApi.callOrNull(location, "blockY"), 0);
                    hit.z = SpongeApi.integer(SpongeApi.callOrNull(location, "blockZ"), 0);
                    Object block = SpongeApi.callOrNull(location, "block");
                    hit.name = SpongeApi.registryName(block);
                    hit.facing = String.valueOf(SpongeApi.callOrNull(location, "blockState"));
                    hit.coord = coordinate(SpongeApi.callOrNull(location, "worldKey"),
                            hit.x, hit.z);
                    return hit.coord != null;
                }
            }
            if (SNAPSHOT_TYPE != null) {
                Object snapshot = SpongeApi.unwrap(first.invoke(cause, SNAPSHOT_TYPE));
                if (snapshot != null) {
                    return fromSnapshot(snapshot);
                }
            }
        } catch (Throwable ignored) {
            return false;
        }
        return false;
    }

    private boolean fromTransactions(Object event) {
        try {
            Object transactions = SpongeApi.callOrNull(event, "transactions");
            if (transactions == null) {
                return false;
            }
            for (Object transaction : SpongeApi.iterable(transactions)) {
                Object snapshot = SpongeApi.callOrNull(transaction, "original");
                if (snapshot == null) {
                    continue;
                }
                if (fromSnapshot(snapshot)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            return false;
        }
        return false;
    }

    private boolean fromSnapshot(Object snapshot) {
        Object position = SpongeApi.callOrNull(snapshot, "position");
        if (position == null) {
            return false;
        }
        hit.x = SpongeApi.integer(SpongeApi.callOrNull(position, "x"), 0);
        hit.y = SpongeApi.integer(SpongeApi.callOrNull(position, "y"), 0);
        hit.z = SpongeApi.integer(SpongeApi.callOrNull(position, "z"), 0);
        Object state = SpongeApi.callOrNull(snapshot, "state");
        hit.name = SpongeApi.registryName(state);
        hit.facing = String.valueOf(state);
        hit.coord = coordinate(SpongeApi.callOrNull(snapshot, "world"), hit.x, hit.z);
        return hit.coord != null;
    }

    private ChunkCoordinate coordinate(Object worldKey, int blockX, int blockZ) {
        String world = worldKey == null ? "minecraft:overworld" : String.valueOf(worldKey);
        return new ChunkCoordinate(world, blockX >> 4, blockZ >> 4);
    }
}
