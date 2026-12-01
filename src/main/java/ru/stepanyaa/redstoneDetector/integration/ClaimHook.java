package ru.stepanyaa.redstoneDetector.integration;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import ru.stepanyaa.redstoneDetector.ChunkCoordinate;
import ru.stepanyaa.redstoneDetector.RedstoneDetector;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ClaimHook {
    private static final long CACHE_MS = 30000L;
    private final RedstoneDetector plugin;
    private final Map<ChunkCoordinate, Cached> cache = new ConcurrentHashMap<ChunkCoordinate, Cached>();

    private static final class Cached {
        final List<String> owners;
        final long at = System.currentTimeMillis();
        Cached(List<String> owners) { this.owners = owners; }
    }

    public ClaimHook(RedstoneDetector plugin) { this.plugin = plugin; }

    public List<String> getOwners(ChunkCoordinate coord) {
        if (coord == null) return Collections.emptyList();
        Cached old = cache.get(coord);
        if (old != null && System.currentTimeMillis() - old.at < CACHE_MS) return old.owners;
        World world = Bukkit.getWorld(coord.world());
        if (world == null) return Collections.emptyList();
        Location center = new Location(world, coord.x() * 16 + 8,
                Math.min(64, Math.max(1, world.getMaxHeight() - 1)), coord.z() * 16 + 8);
        LinkedHashSet<String> owners = new LinkedHashSet<String>();
        readGriefPrevention(center, owners);
        readLands(center, owners);
        readGenericClaims(center, owners);
        List<String> immutable = Collections.unmodifiableList(new ArrayList<String>(owners));
        cache.put(coord, new Cached(immutable));
        return immutable;
    }

    public void invalidate(ChunkCoordinate coord) { if (coord != null) cache.remove(coord); }
    public void clear() { cache.clear(); }

    private void readGriefPrevention(Location location, LinkedHashSet<String> owners) {
        Plugin gp = enabled("GriefPrevention");
        if (gp == null) return;
        try {
            ClassLoader loader = gp.getClass().getClassLoader();
            Class<?> type = loader.loadClass("me.ryanhamshire.GriefPrevention.GriefPrevention");
            Object instance = staticOrInstanceField(type, "instance", gp);
            Object store = fieldOrMethod(instance, "dataStore", "getDataStore");
            if (store == null) return;
            Object claim = invokeClaimAt(store, location);
            addOwner(claim, owners);
        } catch (Throwable failure) {
            plugin.getLogger().fine("GriefPrevention claim lookup unavailable: " + failure.getMessage());
        }
    }

    private void readLands(Location location, LinkedHashSet<String> owners) {
        Plugin lands = enabled("Lands");
        if (lands == null) return;
        try {
            ClassLoader loader = lands.getClass().getClassLoader();
            Class<?> integration = null;
            String[] apiTypes = {
                    "me.angeschossen.lands.api.LandsIntegration",
                    "me.angeschossen.lands.api.integration.LandsIntegration"
            };
            for (String typeName : apiTypes) {
                try {
                    integration = loader.loadClass(typeName);
                    break;
                } catch (ClassNotFoundException ignored) {
                }
            }
            if (integration == null) return;
            Object api = invokeStaticFactory(integration, lands);
            if (api == null) return;

            Object area = invokeCompatible(api, "getArea", location);
            if (area == null) {
                area = invokeCompatible(api, "getUnloadedArea", location);
            }
            if (area == null) return;

            addOwner(area, owners);
            Object land = fieldOrMethod(area, null, "getLand");
            addOwner(land, owners);
        } catch (Throwable failure) {
            plugin.getLogger().fine("Lands claim lookup unavailable: " + failure.getMessage());
        }
    }

    private void readGenericClaims(Location location, LinkedHashSet<String> owners) {
        String[] names = {"Claims", "Claim", "ClaimChunk", "UltimateClaims", "HuskClaims", "GriefDefender"};
        for (String name : names) {
            Plugin claims = enabled(name);
            if (claims == null) continue;
            try {
                Object result = invokeLocationClaim(claims, location);
                addOwner(result, owners);
            } catch (Throwable failure) {
                plugin.getLogger().fine(name + " claim adapter unavailable: " + failure.getMessage());
            }
        }
    }

    private Plugin enabled(String name) {
        Plugin value = Bukkit.getPluginManager().getPlugin(name);
        return value != null && value.isEnabled() ? value : null;
    }

    private static Object invokeStaticFactory(Class<?> type, Plugin plugin) throws Exception {
        for (Method method : type.getMethods()) {
            if (!Modifier.isStatic(method.getModifiers()) || !method.getName().equals("of")
                    || method.getParameterTypes().length != 1) continue;
            if (method.getParameterTypes()[0].isAssignableFrom(plugin.getClass())
                    || method.getParameterTypes()[0].isInstance(plugin)) {
                return method.invoke(null, plugin);
            }
        }
        return null;
    }

    private static Object invokeClaimAt(Object store, Location location) throws Exception {
        for (Method method : store.getClass().getMethods()) {
            if (!method.getName().equals("getClaimAt")) continue;
            Class<?>[] p = method.getParameterTypes();
            if (p.length == 3 && p[0].isAssignableFrom(Location.class) && p[1] == boolean.class) {
                return method.invoke(store, location, Boolean.TRUE, null);
            }
            if (p.length == 2 && p[0].isAssignableFrom(Location.class) && p[1] == boolean.class) {
                return method.invoke(store, location, Boolean.TRUE);
            }
            if (p.length == 1 && p[0].isAssignableFrom(Location.class)) {
                return method.invoke(store, location);
            }
        }
        return null;
    }

    private static Object invokeLocationClaim(Object plugin, Location location) throws Exception {
        for (Method method : plugin.getClass().getMethods()) {
            if (!(method.getName().equalsIgnoreCase("getClaimAt")
                    || method.getName().equalsIgnoreCase("getClaim")) || method.getParameterTypes().length != 1) continue;
            if (method.getParameterTypes()[0].isAssignableFrom(Location.class)) {
                return method.invoke(plugin, location);
            }
        }
        Object api = fieldOrMethod(plugin, null, "getApi");
        if (api != null) {
            for (Method method : api.getClass().getMethods()) {
                if ((method.getName().equalsIgnoreCase("getClaimAt") || method.getName().equalsIgnoreCase("getClaim"))
                        && method.getParameterTypes().length == 1
                        && method.getParameterTypes()[0].isAssignableFrom(Location.class)) {
                    return method.invoke(api, location);
                }
            }
        }
        return null;
    }

    private static Object invokeCompatible(Object target, String name, Object argument) throws Exception {
        for (Method method : target.getClass().getMethods()) {
            if (method.getName().equals(name) && method.getParameterTypes().length == 1
                    && method.getParameterTypes()[0].isAssignableFrom(argument.getClass())) {
                return method.invoke(target, argument);
            }
        }
        return null;
    }

    private static Object staticOrInstanceField(Class<?> type, String fieldName, Object fallback) {
        try {
            Field field = type.getField(fieldName);
            return field.get(Modifier.isStatic(field.getModifiers()) ? null : fallback);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static Object fieldOrMethod(Object target, String fieldName, String methodName) {
        if (target == null) return null;
        try {
            if (methodName != null) return target.getClass().getMethod(methodName).invoke(target);
        } catch (Throwable ignored) {}
        try {
            if (fieldName != null) {
                Field field = target.getClass().getField(fieldName);
                return field.get(target);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void addOwner(Object claimOrLand, LinkedHashSet<String> owners) {
        if (claimOrLand == null) return;
        String[] names = {"getOwnerName", "getOwnerID", "getOwnerUID", "getOwnerUUID",
                "getOwnerUniqueId", "getOwner", "owner"};
        for (String name : names) {
            Object value = fieldOrMethod(claimOrLand, name.equals("owner") ? "owner" : null,
                    name.startsWith("get") ? name : null);
            addValue(value, owners, 0);
        }
    }

    private static void addValue(Object value, LinkedHashSet<String> owners, int depth) {
        if (value == null || depth > 2) return;
        if (value instanceof Iterable) {
            for (Object item : (Iterable<?>) value) addValue(item, owners, depth + 1);
            return;
        }
        if (value instanceof Map) {
            for (Object item : ((Map<?, ?>) value).keySet()) addValue(item, owners, depth + 1);
            return;
        }
        if (value instanceof UUID) {
            owners.add(value.toString());
            return;
        }
        if (value instanceof CharSequence || value instanceof Number) {
            String text = String.valueOf(value).trim();
            if (!text.isEmpty() && !text.equalsIgnoreCase("null")) owners.add(text);
            return;
        }
        String[] identityMethods = {"getUniqueId", "getUUID", "getUuid", "getUID", "getName", "getUsername"};
        boolean resolved = false;
        for (String methodName : identityMethods) {
            Object nested = fieldOrMethod(value, null, methodName);
            if (nested != null && nested != value) {
                addValue(nested, owners, depth + 1);
                resolved = true;
            }
        }
        if (!resolved) {
            String text = String.valueOf(value).trim();
            if (!text.isEmpty() && !text.equalsIgnoreCase("null")
                    && !text.contains("@") && !text.contains("{")) {
                owners.add(text);
            }
        }
    }
}
