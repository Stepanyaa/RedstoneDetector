package ru.stepanyaa.redstoneDetector.integration;

import java.util.Collections;
import java.util.List;

public final class ChunkHistory {

    public static final class Entry {
        public final String player;

        public final int action;
        public final String block;

        public final long time;
        public final int x;
        public final int y;
        public final int z;
        public final boolean rolledBack;

        public Entry(String player, int action, String block, long time,
                     int x, int y, int z, boolean rolledBack) {
            this.player = player == null ? "?" : player;
            this.action = action;
            this.block = block == null ? "?" : block;
            this.time = time;
            this.x = x;
            this.y = y;
            this.z = z;
            this.rolledBack = rolledBack;
        }

        public boolean isPlacement() {
            return action == 1;
        }
    }

    public static final ChunkHistory EMPTY =
            new ChunkHistory(Collections.<Entry>emptyList(), null, null, 0L, null, 0L);

    private final List<Entry> entries;
    private final String possibleOwner;
    private final String lastBuilder;
    private final long lastModified;
    private final String lastRedstonePlayer;
    private final long lastRedstoneTime;
    private final long fetchedAt;

    public ChunkHistory(List<Entry> entries, String possibleOwner, String lastBuilder,
                        long lastModified, String lastRedstonePlayer, long lastRedstoneTime) {
        this.entries = entries == null
                ? Collections.<Entry>emptyList()
                : Collections.unmodifiableList(entries);
        this.possibleOwner = possibleOwner;
        this.lastBuilder = lastBuilder;
        this.lastModified = lastModified;
        this.lastRedstonePlayer = lastRedstonePlayer;
        this.lastRedstoneTime = lastRedstoneTime;
        this.fetchedAt = System.currentTimeMillis();
    }

    public List<Entry> entries() {
        return entries;
    }

    public String possibleOwner() {
        return possibleOwner;
    }

    public String lastBuilder() {
        return lastBuilder;
    }

    public long lastModified() {
        return lastModified;
    }

    public String lastRedstonePlayer() {
        return lastRedstonePlayer;
    }

    public long lastRedstoneTime() {
        return lastRedstoneTime;
    }

    public long fetchedAt() {
        return fetchedAt;
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }
}
