package ru.stepanyaa.redstoneDetector.sponge;

import ru.stepanyaa.redstoneDetector.ChunkCoordinate;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public final class SpongeClaimHook {
    private static final long CACHE_MS = 30000L;
    private final SpongeDetector detector;
    private final Logger logger;
    private final Map<ChunkCoordinate, Cached> cache = new ConcurrentHashMap<ChunkCoordinate, Cached>();

    private static final class Cached {
        final List<String> owners;
        final long at = System.currentTimeMillis();
        Cached(List<String> owners) { this.owners = owners; }
    }

    public SpongeClaimHook(SpongeDetector detector, Logger logger) {
        this.detector = detector;
        this.logger = logger;
    }

    public List<String> owners(ChunkCoordinate coord) {
        if (coord == null) return Collections.emptyList();
        Cached cached = cache.get(coord);
        if (cached != null && System.currentTimeMillis() - cached.at < CACHE_MS) return cached.owners;
        LinkedHashSet<String> owners = new LinkedHashSet<String>();
        Object location = serverLocation(coord);
        if (location != null) {
            String[] ids = {"griefprevention", "lands", "claim", "claims", "claimchunk", "huskclaims", "griefdefender"};
            for (String id : ids) {
                try {
                    Object manager = SpongeApi.call(SpongeApi.server(), "pluginManager");
                    Object container = SpongeApi.unwrap(SpongeApi.invoke(manager, "plugin", id));
                    if (container == null) continue;
                    Object instance = SpongeApi.unwrap(SpongeApi.callOrNull(container, "instance"));
                    if (instance == null) instance = SpongeApi.callOrNull(container, "plugin");
                    Object claim = findClaim(instance, location);
                    collectOwner(claim, owners);
                } catch (Throwable failure) {
                    logger.fine("Sponge claim adapter " + id + " unavailable: " + SpongeApi.describe(failure));
                }
            }
        }
        List<String> immutable = Collections.unmodifiableList(new ArrayList<String>(owners));
        cache.put(coord, new Cached(immutable));
        return immutable;
    }

    private Object serverLocation(ChunkCoordinate coord) {
        try {
            Object world = detector.worlds().lookupWorld(coord.world());
            Class<?> vector = SpongeApi.type("org.spongepowered.math.vector.Vector3i");
            Object position = SpongeApi.method(vector, "from", int.class, int.class, int.class)
                    .invoke(null, coord.x() * 16 + 8, 64, coord.z() * 16 + 8);
            Class<?> location = SpongeApi.type("org.spongepowered.api.world.server.ServerLocation");
            for (Method method : location.getMethods()) {
                if (method.getName().equals("of") && method.getParameterTypes().length == 2
                        && method.getParameterTypes()[0].isInstance(world)
                        && method.getParameterTypes()[1].isInstance(position)) {
                    return method.invoke(null, world, position);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Object findClaim(Object api, Object location) throws Exception {
        if (api == null) return null;
        for (String accessor : new String[]{"getApi", "api", "getClaimManager", "getClaimService"}) {
            Object nested = SpongeApi.callOrNull(api, accessor);
            Object result = invokeLocationMethod(nested, location);
            if (result != null) return result;
        }
        return invokeLocationMethod(api, location);
    }

    private Object invokeLocationMethod(Object target, Object location) throws Exception {
        if (target == null) return null;
        String[] names = {"getClaimAt", "getClaim", "getArea", "claimAt"};
        for (String name : names) {
            for (Method method : target.getClass().getMethods()) {
                if (!method.getName().equals(name)) continue;
                Class<?>[] params = method.getParameterTypes();
                if (params.length == 1 && params[0].isInstance(location)) return SpongeApi.unwrap(method.invoke(target, location));
            }
        }
        return null;
    }

    private void collectOwner(Object claim, LinkedHashSet<String> owners) {
        if (claim == null) return;
        for (String accessor : new String[]{"getOwner", "owner", "getOwnerUUID", "getOwnerUid", "getOwnerId", "getOwnerName"}) {
            Object value = SpongeApi.callOrNull(claim, accessor);
            if (value == null) continue;
            Object nested = SpongeApi.unwrap(value);
            if (nested instanceof java.util.UUID) owners.add(nested.toString());
            else {
                String text = String.valueOf(nested).trim();
                if (!text.isEmpty() && !text.equalsIgnoreCase("null")) owners.add(text);
            }
        }
    }
}
