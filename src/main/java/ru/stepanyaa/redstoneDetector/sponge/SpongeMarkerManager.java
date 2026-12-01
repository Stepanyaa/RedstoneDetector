package ru.stepanyaa.redstoneDetector.sponge;

import ru.stepanyaa.redstoneDetector.ChunkCoordinate;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import ru.stepanyaa.redstoneDetector.platform.DetectorTask;
import java.util.logging.Logger;

public final class SpongeMarkerManager {
    private final SpongeDetector detector;
    private final Logger logger;
    private final Map<ChunkCoordinate, Object> holograms = new ConcurrentHashMap<ChunkCoordinate, Object>();

    public SpongeMarkerManager(SpongeDetector detector, Logger logger) {
        this.detector = detector;
        this.logger = logger;
    }

    public boolean show(final ChunkCoordinate coord, int seconds) {
        final Object world = detector.worlds().lookupWorld(coord.world());
        if (world == null) return false;
        final AtomicBoolean active = new AtomicBoolean(true);
        final int duration = Math.max(5, Math.min(120, seconds));
        Runnable task = new Runnable() {
            @Override public void run() {
                if (!active.get()) return;
                try {
                    double x = coord.x() * 16.0 + 8.5;
                    double z = coord.z() * 16.0 + 8.5;
                    double y = highestY(world, (int) x, (int) z);
                    Class<?> vector = SpongeApi.type("org.spongepowered.math.vector.Vector3d");
                    Object position = SpongeApi.method(vector, "from", double.class, double.class, double.class)
                            .invoke(null, x, y, z);
                    if (!holograms.containsKey(coord)) {
                        Object hologram = spawnHologram(world, position, "&c&lRedstoneDetector &7- &fLag chunk");
                        if (hologram != null) holograms.put(coord, hologram);
                    }
                    Class<?> particles = SpongeApi.type("org.spongepowered.api.effect.particle.ParticleTypes");
                    Field flame = particles.getField("FLAME");
                    Object particleType = flame.get(null);
                    Class<?> effectClass = SpongeApi.type("org.spongepowered.api.effect.particle.ParticleEffect");
                    Object builder = SpongeApi.method(effectClass, "builder").invoke(null);
                    builder = SpongeApi.invoke(builder, "type", particleType);
                    builder = SpongeApi.invoke(builder, "quantity", Integer.valueOf(32));
                    Object effect = SpongeApi.call(builder, "build");
                    invokeSpawn(world, effect, position);
                } catch (Throwable failure) {
                    logger.fine("Sponge particle marker unavailable: " + SpongeApi.describe(failure));
                    active.set(false);
                }
            }
        };
        final DetectorTask[] handle = new DetectorTask[1];
        handle[0] = detector.scheduler().timer(0L, 20L, task);
        detector.scheduler().delay(duration * 20L, new Runnable() {
            @Override public void run() {
                active.set(false);
                if (handle[0] != null) handle[0].cancel();
                Object hologram = holograms.remove(coord);
                if (hologram != null) {
                    try { SpongeApi.invoke(hologram, "remove"); }
                    catch (Throwable ignored) { }
                }
            }
        });
        return true;
    }

    private static double highestY(Object world, int x, int z) {
        try {
            for (Method method : world.getClass().getMethods()) {
                if (method.getName().equals("highestYAt") && method.getParameterTypes().length == 2) {
                    Object value = method.invoke(world, Integer.valueOf(x), Integer.valueOf(z));
                    if (value instanceof Number) return ((Number) value).doubleValue() + 2.0;
                }
            }
        } catch (Throwable ignored) { }
        return 80.0;
    }

    private static Object spawnHologram(Object world, Object position, String name) {
        try {
            Class<?> types = SpongeApi.type("org.spongepowered.api.entity.EntityTypes");
            Object reference = types.getField("ARMOR_STAND").get(null);
            Object entityType = SpongeApi.unwrap(SpongeApi.callOrNull(reference, "get"));
            if (entityType == null) entityType = reference;
            Object entity = null;
            for (Method method : world.getClass().getMethods()) {
                if (!method.getName().equals("createEntity") || method.getParameterTypes().length != 2) continue;
                Class<?>[] parameters = method.getParameterTypes();
                if (parameters[0].isInstance(entityType) && parameters[1].isInstance(position)) {
                    entity = method.invoke(world, entityType, position);
                    break;
                }
            }
            if (entity == null) return null;
            Class<?> keys = SpongeApi.type("org.spongepowered.api.data.Keys");
            offerKey(entity, keys, "CUSTOM_NAME", SpongeApi.component(name));
            offerKey(entity, keys, "CUSTOM_NAME_VISIBLE", Boolean.TRUE);
            offerKey(entity, keys, "IS_GRAVITY_AFFECTED", Boolean.FALSE);
            Object spawned = null;
            for (Method method : world.getClass().getMethods()) {
                if (method.getName().equals("spawnEntity") && method.getParameterTypes().length == 1
                        && method.getParameterTypes()[0].isInstance(entity)) {
                    spawned = method.invoke(world, entity);
                    break;
                }
            }
            if (Boolean.FALSE.equals(spawned)) return null;
            return entity;
        } catch (Throwable unavailable) {
            return null;
        }
    }

    private static void offerKey(Object entity, Class<?> keys, String name, Object value) {
        try {
            Object key = keys.getField(name).get(null);
            SpongeApi.invoke(entity, "offer", key, value);
        } catch (Throwable ignored) { }
    }

    public void clear() {
        for (Object hologram : holograms.values()) {
            try { SpongeApi.invoke(hologram, "remove"); }
            catch (Throwable ignored) { }
        }
        holograms.clear();
    }

    private static void invokeSpawn(Object world, Object effect, Object position) throws Exception {
        for (Method method : world.getClass().getMethods()) {
            if (!method.getName().equals("spawnParticles") || method.getParameterTypes().length != 2) continue;
            if (method.getParameterTypes()[0].isInstance(effect)
                    && method.getParameterTypes()[1].isInstance(position)) {
                method.invoke(world, effect, position);
                return;
            }
        }
        throw new NoSuchMethodException("World.spawnParticles(ParticleEffect, Vector3d)");
    }
}
