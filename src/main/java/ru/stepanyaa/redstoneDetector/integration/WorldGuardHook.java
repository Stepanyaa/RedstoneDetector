package ru.stepanyaa.redstoneDetector.integration;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import ru.stepanyaa.redstoneDetector.ChunkCoordinate;
import ru.stepanyaa.redstoneDetector.RedstoneDetector;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class WorldGuardHook {
    private static final long CACHE_MILLIS = 30000L;

    private static final class CachedOwners {
        final List<String> owners;
        final long fetchedAt;

        CachedOwners(List<String> owners) {
            this.owners = owners;
            this.fetchedAt = System.currentTimeMillis();
        }
    }

    private final RedstoneDetector plugin;
    private final Map<ChunkCoordinate, CachedOwners> cache = new ConcurrentHashMap<>();

    public WorldGuardHook(RedstoneDetector plugin) {
        this.plugin = plugin;
    }

    public boolean isAvailable() {
        Plugin worldGuard = Bukkit.getPluginManager().getPlugin("WorldGuard");
        return worldGuard != null && worldGuard.isEnabled()
                && plugin.getConfig().getBoolean("worldguard.enabled", true);
    }

    public List<String> getOwners(ChunkCoordinate coord) {
        if (coord == null || !isAvailable()) return Collections.emptyList();
        CachedOwners cached = cache.get(coord);
        if (cached != null && System.currentTimeMillis() - cached.fetchedAt < CACHE_MILLIS) {
            return cached.owners;
        }
        List<String> owners = lookup(coord);
        List<String> immutable = Collections.unmodifiableList(new ArrayList<>(owners));
        cache.put(coord, new CachedOwners(immutable));
        return immutable;
    }

    public void invalidate(ChunkCoordinate coord) {
        if (coord != null) cache.remove(coord);
    }

    public void clearCache() {
        cache.clear();
    }

    private List<String> lookup(ChunkCoordinate coord) {
        List<String> owners = new ArrayList<>();
        World world = Bukkit.getWorld(coord.world());
        if (world == null) return owners;
        Plugin worldGuard = Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (worldGuard == null || !worldGuard.isEnabled()) return owners;

        try {
            ClassLoader loader = worldGuard.getClass().getClassLoader();
            Class<?> worldGuardClass = loader.loadClass("com.sk89q.worldguard.WorldGuard");
            Object instance = worldGuardClass.getMethod("getInstance").invoke(null);
            Object platform = worldGuardClass.getMethod("getPlatform").invoke(instance);
            Object regionContainer = platform.getClass().getMethod("getRegionContainer").invoke(platform);
            Object query = regionContainer.getClass().getMethod("createQuery").invoke(regionContainer);

            int y = Math.min(world.getMaxHeight() - 1, 64);
            Location center = new Location(world, coord.x() * 16 + 8, y, coord.z() * 16 + 8);
            Class<?> adapterClass = loader.loadClass("com.sk89q.worldguard.bukkit.BukkitAdapter");
            Method adapt = adapterClass.getMethod("adapt", Location.class);
            Object adapted = adapt.invoke(null, center);
            Method applicable = findSingleArgumentMethod(query.getClass(), "getApplicableRegions", adapted.getClass());
            if (applicable == null) return owners;
            Object regions = applicable.invoke(query, adapted);
            if (regions == null) return owners;
            Object rawSet = regions.getClass().getMethod("getRegions").invoke(regions);
            if (!(rawSet instanceof Iterable)) return owners;
            for (Object region : (Iterable<?>) rawSet) {
                Object domain = region.getClass().getMethod("getOwners").invoke(region);
                Object playerNames = domain.getClass().getMethod("getPlayers").invoke(domain);
                if (playerNames instanceof Iterable) {
                    for (Object name : (Iterable<?>) playerNames) {
                        if (name != null && !String.valueOf(name).trim().isEmpty()) {
                            owners.add(String.valueOf(name));
                        }
                    }
                }
                if (owners.isEmpty()) {
                    Object uniqueIds = domain.getClass().getMethod("getUniqueIds").invoke(domain);
                    if (uniqueIds instanceof Iterable) {
                        for (Object uuid : (Iterable<?>) uniqueIds) {
                            if (uuid != null) owners.add(String.valueOf(uuid));
                        }
                    }
                }
            }
        } catch (Throwable failure) {
            plugin.getLogger().fine("WorldGuard owner lookup unavailable: " + failure.getMessage());
        }
        return owners;
    }

    private static Method findSingleArgumentMethod(Class<?> type, String name, Class<?> argumentType) {
        for (Method method : type.getMethods()) {
            if (!name.equals(method.getName()) || method.getParameterTypes().length != 1) continue;
            if (method.getParameterTypes()[0].isAssignableFrom(argumentType)) return method;
        }
        return null;
    }
}
