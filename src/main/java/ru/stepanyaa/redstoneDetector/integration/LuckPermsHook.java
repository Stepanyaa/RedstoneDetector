package ru.stepanyaa.redstoneDetector.integration;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import ru.stepanyaa.redstoneDetector.RedstoneDetector;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

public final class LuckPermsHook {
    private final RedstoneDetector plugin;

    public LuckPermsHook(RedstoneDetector plugin) { this.plugin = plugin; }

    public boolean isAvailable() {
        Plugin lp = Bukkit.getPluginManager().getPlugin("LuckPerms");
        return lp != null && lp.isEnabled();
    }

    public String primaryGroup(String owner, String worldName) {
        if (owner == null || owner.trim().isEmpty() || !isAvailable()) return null;
        try {
            UUID uuid;
            try {
                uuid = UUID.fromString(owner.trim());
            } catch (IllegalArgumentException notUuid) {
                uuid = Bukkit.getOfflinePlayer(owner.trim()).getUniqueId();
            }
            Class<?> provider = Class.forName("net.luckperms.api.LuckPermsProvider");
            Object api = provider.getMethod("get").invoke(null);
            Object manager = api.getClass().getMethod("getUserManager").invoke(api);
            Object user = manager.getClass().getMethod("getUser", UUID.class).invoke(manager, uuid);
            if (user == null) return null;

            Object contextManager = api.getClass().getMethod("getContextManager").invoke(api);
            Object queryOptions = worldQueryOptions(contextManager, user, worldName);
            if (queryOptions != null) {
                Object cachedData = user.getClass().getMethod("getCachedData").invoke(user);
                Method metadataMethod = findOneArgument(cachedData.getClass(), "getMetaData", queryOptions);
                if (metadataMethod != null) {
                    Object metadata = metadataMethod.invoke(cachedData, queryOptions);
                    if (metadata != null) {
                        Object contextualGroup = metadata.getClass().getMethod("getPrimaryGroup").invoke(metadata);
                        if (contextualGroup != null && !String.valueOf(contextualGroup).isEmpty()) {
                            return String.valueOf(contextualGroup);
                        }
                    }
                }
            }
            Object group = user.getClass().getMethod("getPrimaryGroup").invoke(user);
            return group == null ? null : String.valueOf(group);
        } catch (Throwable failure) {
            plugin.getLogger().fine("LuckPerms contextual group lookup unavailable: " + failure.getMessage());
            return null;
        }
    }

    private Object worldQueryOptions(Object contextManager, Object user, String worldName) {
        if (worldName != null && !worldName.trim().isEmpty()) {
            try {
                Class<?> immutableContextSet = Class.forName("net.luckperms.api.context.ImmutableContextSet");
                Object contextBuilder = immutableContextSet.getMethod("builder").invoke(null);
                Class<?> contextBuilderType = Class.forName("net.luckperms.api.context.ImmutableContextSet$Builder");
                contextBuilderType.getMethod("add", String.class, String.class)
                        .invoke(contextBuilder, "world", worldName);
                Object contexts = contextBuilderType.getMethod("build").invoke(contextBuilder);

                Class<?> queryMode = Class.forName("net.luckperms.api.query.QueryMode");
                @SuppressWarnings({"rawtypes", "unchecked"})
                Object mode = Enum.valueOf((Class<? extends Enum>) queryMode, "CONTEXTUAL");
                Class<?> contextManagerType = Class.forName("net.luckperms.api.context.ContextManager");
                Object queryBuilder = contextManagerType.getMethod("queryOptionsBuilder", queryMode)
                        .invoke(contextManager, mode);
                Class<?> queryBuilderType = Class.forName("net.luckperms.api.query.QueryOptions$Builder");
                Class<?> contextSetType = Class.forName("net.luckperms.api.context.ContextSet");
                Object configured = queryBuilderType.getMethod("context", contextSetType)
                        .invoke(queryBuilder, contexts);
                return queryBuilderType.getMethod("build").invoke(configured);
            } catch (Throwable ignored) {

            }
        }
        try {
            Class<?> contextManagerType = Class.forName("net.luckperms.api.context.ContextManager");
            Method byUser = findOneArgument(contextManagerType, "getQueryOptions", user);
            if (byUser != null) return unwrap(byUser.invoke(contextManager, user));
        } catch (Throwable ignored) {
        }
        try {
            return contextManager.getClass().getMethod("getStaticQueryOptions").invoke(contextManager);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findOneArgument(Class<?> type, String name, Object argument) {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterTypes().length == 1
                    && method.getParameterTypes()[0].isInstance(argument)) return method;
        }
        return null;
    }

    private static Object unwrap(Object value) {
        return value instanceof Optional ? ((Optional<?>) value).orElse(null) : value;
    }
}
