package ru.stepanyaa.redstoneDetector;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.logging.Logger;

public final class SQLiteChunkStore implements AutoCloseable {
    private final Connection connection;
    private final Logger logger;

    public SQLiteChunkStore(File file, Logger logger) throws Exception {
        this.logger = logger;
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IllegalStateException("Could not create database directory: " + parent);
        }
        Class.forName("org.sqlite.JDBC");
        this.connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA synchronous=NORMAL");
            statement.execute("PRAGMA busy_timeout=5000");
            statement.execute("CREATE TABLE IF NOT EXISTS chunk_data ("
                    + "world TEXT NOT NULL, chunk_x INTEGER NOT NULL, chunk_z INTEGER NOT NULL,"
                    + "redstone INTEGER NOT NULL, entities INTEGER NOT NULL,"
                    + "first_detected INTEGER NOT NULL, last_scanned INTEGER NOT NULL,"
                    + "cleared INTEGER NOT NULL, cleared_time INTEGER NOT NULL,"
                    + "PRIMARY KEY(world, chunk_x, chunk_z))");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_chunk_data_last_scanned ON chunk_data(last_scanned)");
        }
    }

    public synchronized boolean isEmpty() throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM chunk_data")) {
            return !result.next() || result.getLong(1) == 0L;
        }
    }

    public synchronized void loadInto(Map<ChunkCoordinate, ChunkData> target,
                                      long retentionCutoff) throws SQLException {
        target.clear();
        String sql = "SELECT world, chunk_x, chunk_z, redstone, entities, first_detected, "
                + "last_scanned, cleared, cleared_time FROM chunk_data WHERE last_scanned >= ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, retentionCutoff);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    ChunkCoordinate coord = new ChunkCoordinate(result.getString("world"),
                            result.getInt("chunk_x"), result.getInt("chunk_z"));
                    ChunkData data = new ChunkData();
                    data.redstoneCount.set(result.getInt("redstone"));
                    data.entityCount.set(result.getInt("entities"));
                    data.firstDetected = result.getLong("first_detected");
                    data.lastScanned = result.getLong("last_scanned");
                    data.clearedByAdmin = result.getInt("cleared") != 0;
                    data.clearedTime = result.getLong("cleared_time");
                    target.put(coord, data);
                }
            }
        }
    }

    public synchronized void saveAll(Map<ChunkCoordinate, ChunkData> data,
                                     long retentionCutoff) throws SQLException {
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try (Statement delete = connection.createStatement()) {
            delete.executeUpdate("DELETE FROM chunk_data");
            String sql = "INSERT INTO chunk_data(world, chunk_x, chunk_z, redstone, entities, "
                    + "first_detected, last_scanned, cleared, cleared_time) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement insert = connection.prepareStatement(sql)) {
                for (Map.Entry<ChunkCoordinate, ChunkData> entry : data.entrySet()) {
                    ChunkCoordinate coord = entry.getKey();
                    ChunkData chunk = entry.getValue();
                    if (chunk.lastScanned < retentionCutoff) continue;
                    insert.setString(1, coord.world());
                    insert.setInt(2, coord.x());
                    insert.setInt(3, coord.z());
                    insert.setInt(4, chunk.redstoneCount.get());
                    insert.setInt(5, chunk.entityCount.get());
                    insert.setLong(6, chunk.firstDetected);
                    insert.setLong(7, chunk.lastScanned);
                    insert.setInt(8, chunk.clearedByAdmin ? 1 : 0);
                    insert.setLong(9, chunk.clearedTime);
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            connection.commit();
        } catch (SQLException failure) {
            connection.rollback();
            throw failure;
        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }

    @Override
    public synchronized void close() {
        try {
            if (!connection.isClosed()) connection.close();
        } catch (SQLException failure) {
            logger.warning("Could not close the SQLite database: " + failure.getMessage());
        }
    }
}
