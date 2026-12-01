package ru.stepanyaa.redstoneDetector;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ChunkMarkStore {
    private final File file;
    private final Map<ChunkCoordinate, String> marks = new ConcurrentHashMap<ChunkCoordinate, String>();

    public ChunkMarkStore(File file) {
        this.file = file;
        load();
    }

    public String get(ChunkCoordinate coord) { return marks.get(coord); }
    public Map<ChunkCoordinate, String> all() { return Collections.unmodifiableMap(marks); }

    public synchronized void set(ChunkCoordinate coord, String label) throws IOException {
        if (coord == null) throw new IllegalArgumentException("coord");
        if (label == null || label.trim().isEmpty()) marks.remove(coord);
        else marks.put(coord, label.trim());
        save();
    }

    public synchronized boolean remove(ChunkCoordinate coord) throws IOException {
        boolean removed = marks.remove(coord) != null;
        if (removed) save();
        return removed;
    }

    private void load() {
        marks.clear();
        if (!file.isFile()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String key : yaml.getKeys(false)) {
            try {
                String value = yaml.getString(key, "");
                if (value != null && !value.trim().isEmpty()) marks.put(ChunkCoordinate.fromString(key), value);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void save() throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<ChunkCoordinate, String> entry : marks.entrySet()) {
            yaml.set(entry.getKey().toString(), entry.getValue());
        }
        yaml.save(file);
    }
}
