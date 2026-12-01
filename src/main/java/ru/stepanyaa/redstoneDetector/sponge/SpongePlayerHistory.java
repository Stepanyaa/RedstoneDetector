package ru.stepanyaa.redstoneDetector.sponge;

import ru.stepanyaa.redstoneDetector.ChunkCoordinate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class SpongePlayerHistory {
    private static final long RETENTION_MS = 24L * 60L * 60L * 1000L;
    private final Map<String, PlayerData> players = new ConcurrentHashMap<String, PlayerData>();

    private static final class PlayerData {
        final String displayName;
        final Map<ChunkCoordinate, Integer> chunks = new ConcurrentHashMap<ChunkCoordinate, Integer>();
        volatile long lastAction;
        PlayerData(String displayName) { this.displayName = displayName; }
    }

    public void record(Object cause, ChunkCoordinate coord, String action) {
        if (cause == null || coord == null) return;
        String name = SpongeViewers.name(cause);
        if (name == null || name.equalsIgnoreCase("console") || name.equalsIgnoreCase("player")) return;
        String key = name.toLowerCase(java.util.Locale.ROOT);
        PlayerData data = players.get(key);
        if (data == null) {
            PlayerData created = new PlayerData(name);
            PlayerData previous = players.putIfAbsent(key, created);
            data = previous == null ? created : previous;
        }
        data.chunks.merge(coord, 1, Integer::sum);
        data.lastAction = System.currentTimeMillis();
    }

    public Map<ChunkCoordinate, Integer> analyze(String playerName) {
        if (playerName == null) return Collections.emptyMap();
        PlayerData data = players.get(playerName.trim().toLowerCase(java.util.Locale.ROOT));
        if (data == null || System.currentTimeMillis() - data.lastAction > RETENTION_MS) return Collections.emptyMap();
        List<Map.Entry<ChunkCoordinate, Integer>> rows = new ArrayList<Map.Entry<ChunkCoordinate, Integer>>(data.chunks.entrySet());
        rows.sort(new Comparator<Map.Entry<ChunkCoordinate, Integer>>() {
            @Override public int compare(Map.Entry<ChunkCoordinate, Integer> a, Map.Entry<ChunkCoordinate, Integer> b) {
                return Integer.compare(b.getValue(), a.getValue());
            }
        });
        Map<ChunkCoordinate, Integer> result = new LinkedHashMap<ChunkCoordinate, Integer>();
        for (Map.Entry<ChunkCoordinate, Integer> row : rows) result.put(row.getKey(), row.getValue());
        return result;
    }

    public int playerCount() { return players.size(); }

    public void prune() {
        long cutoff = System.currentTimeMillis() - RETENTION_MS;
        for (Map.Entry<String, PlayerData> entry : players.entrySet()) {
            if (entry.getValue().lastAction < cutoff) players.remove(entry.getKey(), entry.getValue());
        }
    }
}
