package ru.stepanyaa.redstoneDetector.sponge;

import ru.stepanyaa.redstoneDetector.ChunkCoordinate;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

public final class SpongeChunkMarkStore {
    private final File file;
    private final Map<ChunkCoordinate, String> marks = new ConcurrentHashMap<ChunkCoordinate, String>();

    public SpongeChunkMarkStore(File folder) {
        if (!folder.isDirectory()) folder.mkdirs();
        file = new File(folder, "chunk-marks.properties");
        try { load(); } catch (IOException ignored) { }
    }

    public String get(ChunkCoordinate coord) { return marks.get(coord); }
    public Map<ChunkCoordinate, String> all() { return Collections.unmodifiableMap(marks); }

    public synchronized void set(ChunkCoordinate coord, String label) throws IOException {
        if (label == null || label.trim().isEmpty()) marks.remove(coord);
        else marks.put(coord, label.trim());
        save();
    }

    public synchronized boolean remove(ChunkCoordinate coord) throws IOException {
        boolean changed = marks.remove(coord) != null;
        if (changed) save();
        return changed;
    }

    private void load() throws IOException {
        if (!file.isFile()) return;
        Properties properties = new Properties();
        try (FileInputStream input = new FileInputStream(file)) { properties.load(input); }
        for (String key : properties.stringPropertyNames()) {
            try {
                String[] parts = key.split(";", 3);
                if (parts.length == 3) marks.put(new ChunkCoordinate(parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2])),
                        properties.getProperty(key));
            } catch (RuntimeException ignored) { }
        }
    }

    private void save() throws IOException {
        Properties properties = new Properties();
        for (Map.Entry<ChunkCoordinate, String> entry : marks.entrySet()) {
            properties.setProperty(entry.getKey().toString(), entry.getValue());
        }
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot create " + parent);
        try (FileOutputStream output = new FileOutputStream(file)) { properties.store(output, "RedstoneDetector chunk marks"); }
    }
}
