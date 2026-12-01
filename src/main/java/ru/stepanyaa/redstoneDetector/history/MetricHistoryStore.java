package ru.stepanyaa.redstoneDetector.history;

import ru.stepanyaa.redstoneDetector.ChunkCoordinate;
import ru.stepanyaa.redstoneDetector.ChunkData;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MetricHistoryStore {
    private static final String HEADER = "timestamp,world,chunk_x,chunk_z,updates_per_second,estimated_mspt,impact_score,detector_type";
    private final File file;
    private long nextPruneAt;
    private volatile int retentionDays = 30;

    public MetricHistoryStore(File dataFolder) throws IOException {
        if (dataFolder == null) throw new IllegalArgumentException("dataFolder");
        if (!dataFolder.isDirectory() && !dataFolder.mkdirs()) {
            throw new IOException("Cannot create " + dataFolder.getAbsolutePath());
        }
        this.file = new File(dataFolder, "chunk-metrics.csv");
        if (!file.exists()) {
            try (BufferedWriter writer = writer(false)) {
                writer.write(HEADER);
                writer.newLine();
            }
        }
    }

    public synchronized void recordSnapshot(Map<ChunkCoordinate, ChunkData> chunks, long timestamp) throws IOException {
        if (timestamp >= nextPruneAt) {
            if (retentionDays > 0) {
                pruneBefore(timestamp - retentionDays * 24L * 60L * 60L * 1000L);
            }
            nextPruneAt = timestamp + 24L * 60L * 60L * 1000L;
        }
        if (chunks == null || chunks.isEmpty()) return;
        try (BufferedWriter writer = writer(true)) {
            for (Map.Entry<ChunkCoordinate, ChunkData> entry : chunks.entrySet()) {
                ChunkCoordinate coord = entry.getKey();
                ChunkData data = entry.getValue();
                if (coord == null || data == null) continue;
                writer.write(timestamp + "," + csv(coord.world()) + "," + coord.x() + "," + coord.z()
                        + "," + data.updatesPerSec + "," + number(data.msptContribution)
                        + "," + number(data.impactScore) + "," + csv(data.detectorType));
                writer.newLine();
            }
        }
    }

    public synchronized List<Aggregate> top(int hours, int limit, long now) throws IOException {
        long cutoff = now - Math.max(1, hours) * 60L * 60L * 1000L;
        Map<String, Aggregate> grouped = new HashMap<String, Aggregate>();
        if (!file.isFile()) return Collections.emptyList();
        try (BufferedReader reader = reader()) {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                if (first) { first = false; continue; }
                List<String> fields = parse(line);
                if (fields.size() < 8) continue;
                try {
                    long timestamp = Long.parseLong(fields.get(0));
                    if (timestamp < cutoff || timestamp > now + 60000L) continue;
                    String world = fields.get(1);
                    int x = Integer.parseInt(fields.get(2));
                    int z = Integer.parseInt(fields.get(3));
                    int updates = Integer.parseInt(fields.get(4));
                    double mspt = Double.parseDouble(fields.get(5));
                    double score = Double.parseDouble(fields.get(6));
                    String type = fields.get(7);
                    String key = world + '\u0000' + x + '\u0000' + z;
                    Aggregate aggregate = grouped.get(key);
                    if (aggregate == null) {
                        aggregate = new Aggregate(new ChunkCoordinate(world, x, z));
                        grouped.put(key, aggregate);
                    }
                    aggregate.samples++;
                    aggregate.totalUpdates += updates;
                    aggregate.totalEstimatedMspt += mspt;
                    aggregate.totalImpact += score;
                    aggregate.maxUpdates = Math.max(aggregate.maxUpdates, updates);
                    aggregate.maxEstimatedMspt = Math.max(aggregate.maxEstimatedMspt, mspt);
                    if (timestamp >= aggregate.lastSeen) {
                        aggregate.lastSeen = timestamp;
                        aggregate.lastDetectorType = type;
                    }
                } catch (RuntimeException malformed) {

                }
            }
        }
        List<Aggregate> result = new ArrayList<Aggregate>(grouped.values());
        Collections.sort(result, new Comparator<Aggregate>() {
            @Override public int compare(Aggregate a, Aggregate b) {
                int score = Double.compare(b.totalImpact, a.totalImpact);
                if (score != 0) return score;
                return Double.compare(b.totalEstimatedMspt, a.totalEstimatedMspt);
            }
        });
        if (result.size() > Math.max(1, limit)) {
            return new ArrayList<Aggregate>(result.subList(0, Math.max(1, limit)));
        }
        return result;
    }

    public synchronized void exportTop(int hours, int limit, File destination, long now) throws IOException {
        List<Aggregate> rows = top(hours, limit, now);
        File parent = destination.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Cannot create " + parent.getAbsolutePath());
        }
        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(destination, false), StandardCharsets.UTF_8))) {
            writer.write("world,chunk_x,chunk_z,samples,avg_updates_per_second,max_updates_per_second,avg_estimated_mspt,max_estimated_mspt,total_impact,last_seen,detector_type");
            writer.newLine();
            for (Aggregate row : rows) {
                writer.write(csv(row.coord.world()) + "," + row.coord.x() + "," + row.coord.z()
                        + "," + row.samples + "," + number(row.averageUpdates()) + "," + row.maxUpdates
                        + "," + number(row.averageEstimatedMspt()) + "," + number(row.maxEstimatedMspt)
                        + "," + number(row.totalImpact) + "," + row.lastSeen + "," + csv(row.lastDetectorType));
                writer.newLine();
            }
        }
    }

    public synchronized int pruneBefore(long cutoffTimestamp) throws IOException {
        if (!file.isFile()) return 0;
        File temporary = new File(file.getParentFile(), file.getName() + ".tmp");
        int removed = 0;
        try (BufferedReader reader = reader();
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                     new FileOutputStream(temporary, false), StandardCharsets.UTF_8))) {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                if (first) {
                    writer.write(HEADER);
                    writer.newLine();
                    first = false;
                    continue;
                }
                List<String> fields = parse(line);
                try {
                    long timestamp = Long.parseLong(fields.get(0));
                    if (timestamp < cutoffTimestamp) {
                        removed++;
                        continue;
                    }
                } catch (RuntimeException malformed) {
                    removed++;
                    continue;
                }
                writer.write(line);
                writer.newLine();
            }
            if (first) {
                writer.write(HEADER);
                writer.newLine();
            }
        }
        try {
            java.nio.file.Files.move(temporary.toPath(), file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
            java.nio.file.Files.move(temporary.toPath(), file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        return removed;
    }

    public void setRetentionDays(int days) {
        retentionDays = Math.max(0, Math.min(3650, days));
    }

    public int retentionDays() { return retentionDays; }

    public File file() { return file; }

    private BufferedWriter writer(boolean append) throws IOException {
        return new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file, append), StandardCharsets.UTF_8));
    }

    private BufferedReader reader() throws IOException {
        return new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
    }

    private static String number(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return "0";
        return String.format(java.util.Locale.US, "%.4f", value);
    }

    private static String csv(String value) {
        if (value == null) value = "";
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static List<String> parse(String line) {
        List<String> result = new ArrayList<String>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    field.append('"'); i++;
                } else quoted = !quoted;
            } else if (c == ',' && !quoted) {
                result.add(field.toString()); field.setLength(0);
            } else field.append(c);
        }
        result.add(field.toString());
        return result;
    }

    public static final class Aggregate {
        public final ChunkCoordinate coord;
        public int samples;
        public long totalUpdates;
        public double totalEstimatedMspt;
        public double totalImpact;
        public int maxUpdates;
        public double maxEstimatedMspt;
        public long lastSeen;
        public String lastDetectorType = "none";

        private Aggregate(ChunkCoordinate coord) { this.coord = coord; }
        public double averageUpdates() { return samples == 0 ? 0 : (double) totalUpdates / samples; }
        public double averageEstimatedMspt() { return samples == 0 ? 0 : totalEstimatedMspt / samples; }
    }
}
