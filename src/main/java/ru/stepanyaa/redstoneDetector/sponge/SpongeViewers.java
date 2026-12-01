package ru.stepanyaa.redstoneDetector.sponge;

import java.lang.reflect.Method;
import ru.stepanyaa.redstoneDetector.ChunkCoordinate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class SpongeViewers {

    private SpongeViewers() {
    }

    public static Class<?> playerClass() {
        return SpongeApi.typeOrNull(
                "org.spongepowered.api.entity.living.player.server.ServerPlayer");
    }

    public static Object player(Object viewer) {
        if (viewer == null) {
            return null;
        }
        Class<?> playerClass = playerClass();
        if (playerClass == null) {
            return null;
        }
        if (playerClass.isInstance(viewer)) {
            return viewer;
        }

        for (String accessor : new String[]{"root", "subject", "audience", "player"}) {
            Object candidate = SpongeApi.unwrap(SpongeApi.callOrNull(viewer, accessor));
            if (candidate != null && playerClass.isInstance(candidate)) {
                return candidate;
            }
        }

        Object player = firstOf(viewer, playerClass);
        if (player != null) {
            return player;
        }
        Object cause = SpongeApi.callOrNull(viewer, "cause");
        return cause == null ? null : firstOf(cause, playerClass);
    }

    private static Object firstOf(Object holder, Class<?> wanted) {
        try {
            Method first = SpongeApi.method(holder.getClass(), "first", Class.class);
            return SpongeApi.unwrap(first.invoke(holder, wanted));
        } catch (Throwable notACause) {
            return null;
        }
    }

    public static String clientLocale(Object viewer) {
        Object player = player(viewer);
        if (player == null) {
            return null;
        }
        Object reported = SpongeApi.callOrNull(player, "locale");
        if (reported == null) {
            reported = SpongeApi.callOrNull(player, "getLocale");
        }
        if (reported == null) {
            return null;
        }
        if (reported instanceof Locale) {
            Locale locale = (Locale) reported;
            String language = locale.getLanguage();
            if (language == null || language.isEmpty()) {
                return null;
            }
            String country = locale.getCountry();
            return country == null || country.isEmpty()
                    ? language.toLowerCase(Locale.ROOT)
                    : (language + "_" + country).toLowerCase(Locale.ROOT);
        }
        String text = String.valueOf(reported).trim();
        return text.isEmpty() ? null : text.toLowerCase(Locale.ROOT).replace('-', '_');
    }

    public static UUID uniqueId(Object viewer) {
        Object player = player(viewer);
        if (player == null) {
            return null;
        }
        Object id = SpongeApi.callOrNull(player, "uniqueId");
        return id instanceof UUID ? (UUID) id : null;
    }

    public static String name(Object viewer) {
        Object player = player(viewer);
        if (player == null) {
            return "console";
        }
        Object name = SpongeApi.callOrNull(player, "name");
        return name == null ? "player" : String.valueOf(name);
    }

    public static Object playerById(UUID id) {
        if (id == null) {
            return null;
        }
        try {
            Object server = SpongeApi.server();
            Method lookup = SpongeApi.method(server.getClass(), "player", UUID.class);
            return SpongeApi.unwrap(lookup.invoke(server, id));
        } catch (Throwable unavailable) {
            return null;
        }
    }

    public static List<Object> onlinePlayers() {
        List<Object> players = new ArrayList<Object>();
        try {
            for (Object player : SpongeApi.iterable(
                    SpongeApi.call(SpongeApi.server(), "onlinePlayers"))) {
                players.add(player);
            }
        } catch (Throwable unavailable) {

        }
        return players;
    }

    public static String nearbyPlayers(Collection<ChunkCoordinate> chunks, int radius) {
        return nearbyPlayers(chunks, radius, null);
    }

    public static String nearbyPlayers(Collection<ChunkCoordinate> chunks, int radius,
                                       SpongeMessages messages) {
        return nearbyPlayers(chunks, radius, messages, null);
    }

    public static String nearbyPlayers(Collection<ChunkCoordinate> chunks, int radius,
                                       SpongeMessages messages, Object localeViewer) {
        List<NearbyPlayer> found = new ArrayList<NearbyPlayer>();
        if (chunks == null || chunks.isEmpty()) {
            return nearbyNone(messages, localeViewer);
        }
        for (Object viewer : onlinePlayers()) {
            Object currentPlayer = player(viewer);
            if (currentPlayer == null) {
                continue;
            }
            Object world = SpongeApi.callOrNull(currentPlayer, "world");
            Object key = world == null ? null : SpongeApi.callOrNull(world, "key");
            Object position = SpongeApi.callOrNull(currentPlayer, "position");
            if (key == null || position == null) {
                continue;
            }
            String worldName = String.valueOf(key);
            double x = SpongeApi.number(SpongeApi.callOrNull(position, "x"), Double.NaN);
            double y = SpongeApi.number(SpongeApi.callOrNull(position, "y"), Double.NaN);
            double z = SpongeApi.number(SpongeApi.callOrNull(position, "z"), Double.NaN);
            if (Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z)) {
                continue;
            }
            double best = Double.MAX_VALUE;
            for (ChunkCoordinate coord : chunks) {
                if (!coord.world().equalsIgnoreCase(worldName)) {
                    continue;
                }
                double minX = coord.x() * 16.0;
                double minZ = coord.z() * 16.0;
                double dx = x < minX ? minX - x : (x > minX + 16.0 ? x - (minX + 16.0) : 0.0);
                double dz = z < minZ ? minZ - z : (z > minZ + 16.0 ? z - (minZ + 16.0) : 0.0);
                best = Math.min(best, Math.sqrt(dx * dx + dz * dz));
            }
            if (best <= radius) {
                found.add(new NearbyPlayer(name(currentPlayer), best, worldName,
                        (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)));
            }
        }
        found.sort(Comparator.comparingDouble(value -> value.distance));
        if (found.isEmpty()) {
            return nearbyNone(messages, localeViewer);
        }
        StringBuilder text = new StringBuilder();
        int shown = Math.min(10, found.size());
        for (int index = 0; index < shown; index++) {
            if (index > 0) {
                text.append(", ");
            }
            NearbyPlayer nearby = found.get(index);
            String item = messages == null
                    ? nearby.name + " (" + Math.round(nearby.distance) + " blocks at " + nearby.world + " "
                            + nearby.x + " " + nearby.y + " " + nearby.z + ")"
                    : messages.format(localeViewer, "notifications.nearby.player",
                            "{name} ({distance} blocks at {world} {x} {y} {z})",
                            "{name}", nearby.name,
                            "{distance}", String.valueOf(Math.round(nearby.distance)),
                            "{world}", nearby.world,
                            "{x}", String.valueOf(nearby.x),
                            "{y}", String.valueOf(nearby.y),
                            "{z}", String.valueOf(nearby.z));
            text.append(item);
        }
        if (found.size() > shown) {
            text.append(messages == null
                    ? " and " + (found.size() - shown) + " more"
                    : " " + messages.format(localeViewer, "notifications.nearby.more", "and {count} more",
                            "{count}", String.valueOf(found.size() - shown)));
        }
        return text.toString();
    }

    private static String nearbyNone(SpongeMessages messages, Object localeViewer) {
        return messages == null ? "none" : messages.format(localeViewer, "notifications.nearby.none", "none");
    }

    private static final class NearbyPlayer {
        private final String name;
        private final double distance;
        private final String world;
        private final int x;
        private final int y;
        private final int z;

        private NearbyPlayer(String name, double distance, String world, int x, int y, int z) {
            this.name = name;
            this.distance = distance;
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    public static boolean hasPermission(Object viewer, String permission) {
        if (viewer == null) {
            return false;
        }
        for (Object candidate : new Object[]{viewer, SpongeApi.callOrNull(viewer, "subject"),
                player(viewer)}) {
            if (candidate == null) {
                continue;
            }
            try {
                Method check = SpongeApi.method(candidate.getClass(), "hasPermission",
                        String.class);
                Object result = check.invoke(candidate, permission);
                if (result instanceof Boolean) {
                    return ((Boolean) result).booleanValue();
                }
            } catch (Throwable ignored) {

            }
        }
        return false;
    }

    public static Object audience(Object viewer) {
        if (viewer == null) {
            return null;
        }
        Class<?> audienceClass = SpongeApi.typeOrNull("net.kyori.adventure.audience.Audience");
        if (audienceClass != null && audienceClass.isInstance(viewer)) {
            return viewer;
        }
        Object audience = SpongeApi.callOrNull(viewer, "audience");
        if (audience != null) {
            return audience;
        }
        Object player = player(viewer);
        return player != null ? player : viewer;
    }

    public static String plain(Object component) {
        if (component == null) {
            return "";
        }
        if (component instanceof String) {
            return (String) component;
        }
        try {
            Class<?> serializerClass = SpongeApi.type(
                    "net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer");
            Object serializer = SpongeApi.method(serializerClass, "plainText").invoke(null);
            Class<?> componentClass = SpongeApi.type("net.kyori.adventure.text.Component");
            Object text = SpongeApi.method(serializerClass, "serialize", componentClass)
                    .invoke(serializer, component);
            return text == null ? "" : String.valueOf(text);
        } catch (Throwable unavailable) {
            return String.valueOf(component);
        }
    }
}
