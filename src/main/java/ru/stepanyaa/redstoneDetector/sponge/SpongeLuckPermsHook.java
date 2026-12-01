package ru.stepanyaa.redstoneDetector.sponge;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

public final class SpongeLuckPermsHook {
    private final Logger logger;
    public SpongeLuckPermsHook(Logger logger) { this.logger = logger; }

    public String primaryGroup(String owner, String worldName) {
        if (owner == null || owner.trim().isEmpty()) return null;
        try {
            UUID uuid = UUID.fromString(owner.trim());
            Class<?> provider = Class.forName("net.luckperms.api.LuckPermsProvider");
            Object api = provider.getMethod("get").invoke(null);
            Object manager = api.getClass().getMethod("getUserManager").invoke(api);
            Object user = manager.getClass().getMethod("getUser", UUID.class).invoke(manager, uuid);
            if (user == null) return null;
            Object contextManager = api.getClass().getMethod("getContextManager").invoke(api);
            Object queryOptions = worldQueryOptions(contextManager, user, worldName);
            if (queryOptions != null) {
                Object cachedData = user.getClass().getMethod("getCachedData").invoke(user);
                Method meta = findOneArgument(cachedData.getClass(), "getMetaData", queryOptions);
                if (meta != null) {
                    Object metadata = meta.invoke(cachedData, queryOptions);
                    Object group = metadata == null ? null : metadata.getClass().getMethod("getPrimaryGroup").invoke(metadata);
                    if (group != null && !String.valueOf(group).isEmpty()) return String.valueOf(group);
                }
            }
            Object group = user.getClass().getMethod("getPrimaryGroup").invoke(user);
            return group == null ? null : String.valueOf(group);
        } catch (IllegalArgumentException notUuid) {
            return null;
        } catch (Throwable failure) {
            logger.fine("Sponge LuckPerms contextual lookup unavailable: " + SpongeApi.describe(failure));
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
