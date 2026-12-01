package ru.stepanyaa.redstoneDetector.sponge;

import ru.stepanyaa.redstoneDetector.ActivityAnalyzer;
import ru.stepanyaa.redstoneDetector.ChunkCoordinate;
import ru.stepanyaa.redstoneDetector.ChunkData;
import ru.stepanyaa.redstoneDetector.core.ChunkScan;
import ru.stepanyaa.redstoneDetector.core.DetectorEngine;
import ru.stepanyaa.redstoneDetector.core.EngineSettings;
import ru.stepanyaa.redstoneDetector.core.LagSignal;
import ru.stepanyaa.redstoneDetector.history.MetricHistoryStore;

import java.io.IOException;

import java.io.File;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public final class SpongeDetector {

    private final Logger logger;
    private final Object pluginContainer;
    private final File dataFolder;
    private final SpongePlayerHistory playerHistory = new SpongePlayerHistory();
    private final SpongeClaimHook claimHook;
    private final SpongeLuckPermsHook luckPermsHook;
    private final SpongeChunkMarkStore chunkMarks;
    private final SpongeMarkerManager markers;
    private final SpongeSparkProfiler sparkProfiler;
    private final SpongeDiscordWebhook discordWebhook;
    private final MetricHistoryStore metricHistory;
    private volatile long nextMetricSnapshotAt;
    private volatile boolean discordLowTpsActive;
    private final Set<java.util.UUID> notifyPlayers = Collections.newSetFromMap(
            new ConcurrentHashMap<java.util.UUID, Boolean>());
    private final File notificationFile;

    private final SpongeConfig config;
    private final SpongeMessages messages;
    private final SpongeScheduler scheduler;
    private final SpongeWorldAccess worlds;
    private final SpongeGuiManager gui;
    private final SpongeTpsMonitor tpsMonitor;
    private final SpongeScanManager scanManager;
    private final SpongeUpdateChecker updateChecker;
    private final SpongeFreezeManager freezeManager;

    private DetectorEngine engine;

    private final Map<ChunkCoordinate, Integer> lagStreaks =
            new ConcurrentHashMap<ChunkCoordinate, Integer>();
    private final Map<ChunkCoordinate, Integer> manualThrottleFactors =
            new ConcurrentHashMap<ChunkCoordinate, Integer>();
    private final Map<ChunkCoordinate, Integer> throttleCounters =
            new ConcurrentHashMap<ChunkCoordinate, Integer>();

    private final Set<ChunkCoordinate> stopped =
            Collections.newSetFromMap(new ConcurrentHashMap<ChunkCoordinate, Boolean>());

    private final Map<ChunkCoordinate, Long> stoppedSince =
            new ConcurrentHashMap<ChunkCoordinate, Long>();

    private volatile boolean globalStop;

    private volatile boolean manualGlobalStop;

    private volatile long globalStopSince;

    private volatile int healthySeconds;

    private volatile long manualReleaseAt;

    private final Map<ChunkCoordinate, Long> freezeActionAt =
            new ConcurrentHashMap<ChunkCoordinate, Long>();

    private volatile long lastAutoScan;

    private int worldCursor;
    private int chunkCursor;
    private boolean running;

    public SpongeDetector(Object pluginContainer, File folder, Logger logger)
            throws ReflectiveOperationException {
        this(pluginContainer, folder, logger, "1.4.0");
    }

    public SpongeDetector(Object pluginContainer, File folder, Logger logger, String version)
            throws ReflectiveOperationException {
        this.pluginContainer = pluginContainer;
        this.logger = logger;
        this.dataFolder = folder;
        this.notificationFile = new File(folder, "notifications.properties");
        loadNotificationPreferences();
        this.config = new SpongeConfig(folder, logger, version);
        this.chunkMarks = new SpongeChunkMarkStore(folder);
        this.claimHook = new SpongeClaimHook(this, logger);
        this.luckPermsHook = new SpongeLuckPermsHook(logger);
        this.markers = new SpongeMarkerManager(this, logger);
        this.sparkProfiler = new SpongeSparkProfiler(this, logger);
        this.discordWebhook = new SpongeDiscordWebhook(this, logger);
        MetricHistoryStore history;
        try {
            history = new MetricHistoryStore(folder);
        } catch (IOException failure) {
            logger.warning("Chunk metric history is unavailable: " + failure.getMessage());
            history = null;
        }
        this.metricHistory = history;
        this.messages = new SpongeMessages(config, logger);
        this.scheduler = new SpongeScheduler(pluginContainer, logger);
        this.worlds = new SpongeWorldAccess(config, scheduler, logger);
        this.gui = new SpongeGuiManager(this, pluginContainer, logger);
        this.tpsMonitor = new SpongeTpsMonitor(scheduler, logger);
        this.scanManager = new SpongeScanManager(this, logger);
        this.updateChecker = new SpongeUpdateChecker(scheduler, messages, config.version(), logger);
        this.freezeManager = new SpongeFreezeManager(this, logger);
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;

        reloadFiles();
        new SpongeEvents(this, pluginContainer, logger).register();
        try {
            SpongePreEvents.register(this, pluginContainer, logger);
        } catch (Throwable noPreEvent) {
            logger.info("Early block change listener unavailable on this API: "
                    + SpongeApi.describe(noPreEvent));
        }
        new SpongePlayerEvents(this, pluginContainer, logger).register();
        tpsMonitor.start();

        scheduler.timer(20L, 20L, new Runnable() {
            @Override
            public void run() {
                everySecond();
            }
        });
        scheduler.timer(20L, 20L, new Runnable() {
            @Override
            public void run() {
                scanSlice();
            }
        });
        final long refreshTicks = Math.max(5, engine.settings().guiRefreshTicks);
        scheduler.timer(refreshTicks, refreshTicks, new Runnable() {
            @Override
            public void run() {
                gui.refreshOpenScreens();
            }
        });
        scheduler.timer(20L * 60 * 30, 20L * 60 * 30, new Runnable() {
            @Override
            public void run() {
                int removed = engine.prune();
                if (removed > 0) {
                    logger.info("Dropped " + removed + " stale chunk records.");
                }
            }
        });

        if (config.updateCheckEnabled()) {
            updateChecker.check();
        }

        SpongeLog.banner(logger, "RedstoneDetector " + config.version() + " on Sponge",
                "Language: " + messages.serverLanguage()
                        + (messages.perPlayerLanguage() ? " (client language per player)" : ""),
                "Scan budget: " + engine.settings().chunksPerTick + " chunk(s) per tick",
                "Tracking floor: " + config.minTrackedMechanisms() + " mechanisms / "
                        + config.minTrackedEntities() + " entities");
    }

    public void reloadFiles() {
        config.reload();
        if (metricHistory != null) metricHistory.setRetentionDays(
                config.config().getInt("reports.history-retention-days", 30));
        messages.reload();
        EngineSettings settings = config.settings();
        if (engine == null) {
            engine = new DetectorEngine(settings);
        } else {
            EngineSettings live = engine.settings();
            live.maxRedstone = settings.maxRedstone;
            live.maxEntities = settings.maxEntities;
            live.criticalTps = settings.criticalTps;
            live.intelligentFreeze = settings.intelligentFreeze;
            live.updateScoreThreshold = settings.updateScoreThreshold;
            live.autoFreezeUpdatesPerSec = settings.autoFreezeUpdatesPerSec;
            live.lowTpsFreezeUpdatesPerSec = settings.lowTpsFreezeUpdatesPerSec;
            live.autoUnfreezeSeconds = settings.autoUnfreezeSeconds;
            live.serverMsptThreshold = settings.serverMsptThreshold;
            live.chunkMsptThreshold = settings.chunkMsptThreshold;
            live.sustainedLagSeconds = settings.sustainedLagSeconds;
            live.baselineMspt = settings.baselineMspt;
            live.culpritMinUpdatesPerSec = settings.culpritMinUpdatesPerSec;
            live.culpritMinMechanisms = settings.culpritMinMechanisms;
            live.globalFreezeAfterSeconds = settings.globalFreezeAfterSeconds;
            live.globalFreezeEnabled = settings.globalFreezeEnabled;
            live.chunksPerTick = settings.chunksPerTick;
            live.chunkDataRetentionHours = settings.chunkDataRetentionHours;
        }

        sweepIdle(true);
    }

    public void stop() {
        running = false;
        discordWebhook.shutdown();
        try {
            freezeManager.shutdown();
        } catch (Throwable failure) {
            logger.warning("Could not restore suspended chunks on shutdown: "
                    + SpongeApi.describe(failure));
        }
        try {
            gui.closeAll();
        } catch (Throwable ignored) {
            logger.fine("No open interfaces to close.");
        }
        stopped.clear();
        stoppedSince.clear();
        freezeActionAt.clear();
        lagStreaks.clear();
        if (engine != null) {
            engine.sculkDetector().clear();
            engine.trapdoorDetector().clear();
        }
        markers.clear();
        manualThrottleFactors.clear();
        throttleCounters.clear();
        scheduler.cancelAll();
        logger.info("RedstoneDetector stopped.");
    }

    public SpongeFreezeManager freezes() {
        return freezeManager;
    }

    public void clearSuppression(ChunkCoordinate coord) {
        if (coord != null) {
            stopped.remove(coord);
            stoppedSince.remove(coord);
        }
    }

    public DetectorEngine engine() {
        return engine;
    }

    public SpongeMessages messages() {
        return messages;
    }

    public SpongeConfig config() {
        return config;
    }

    public SpongeScheduler scheduler() {
        return scheduler;
    }

    public SpongeWorldAccess worlds() {
        return worlds;
    }

    public SpongeGuiManager gui() {
        return gui;
    }

    public SpongeScanManager scans() {
        return scanManager;
    }

    public SpongePlayerHistory playerHistory() { return playerHistory; }
    public SpongeClaimHook claimHook() { return claimHook; }
    public SpongeChunkMarkStore chunkMarks() { return chunkMarks; }
    public SpongeMarkerManager markers() { return markers; }
    public SpongeSparkProfiler sparkProfiler() { return sparkProfiler; }
    public SpongeDiscordWebhook discord() { return discordWebhook; }
    public MetricHistoryStore metricHistory() { return metricHistory; }
    public File dataFolder() { return dataFolder; }

    public void setNotifications(java.util.UUID player, boolean enabled) {
        if (player == null) return;
        if (enabled) notifyPlayers.add(player); else notifyPlayers.remove(player);
        saveNotificationPreferences();
    }

    public boolean notificationsEnabled(java.util.UUID player) {
        return player != null && notifyPlayers.contains(player);
    }

    public void notifyStaff(String message) {
        for (Object player : SpongeViewers.onlinePlayers()) {
            java.util.UUID id = SpongeViewers.uniqueId(player);
            if (!notifyPlayers.contains(id)) continue;
            SpongeApi.send(SpongeViewers.audience(player), "&8[&cRedstoneDetector&8] &f" + message);
        }
    }

    public void notifyStaffLocalized(java.util.function.Function<Object, String> messageFactory) {
        for (Object player : SpongeViewers.onlinePlayers()) {
            java.util.UUID id = SpongeViewers.uniqueId(player);
            if (!notifyPlayers.contains(id)) continue;
            String message = messageFactory.apply(player);
            SpongeApi.send(SpongeViewers.audience(player), "&8[&cRedstoneDetector&8] &f" + message);
        }
    }

    public void promptNotificationOptIn(Object player) {
        java.util.UUID id = SpongeViewers.uniqueId(player);
        if (id == null || notificationsEnabled(id)) return;
        String message = messages.get(player, "notifications.join_prompt_sponge",
                "&8[&cRedstoneDetector&8] &eChat alerts are disabled. Type &f/rd notify on &eto enable.");
        SpongeApi.send(SpongeViewers.audience(player), message);
    }

    private void loadNotificationPreferences() {
        if (!notificationFile.isFile()) return;
        java.util.Properties properties = new java.util.Properties();
        try (java.io.FileInputStream input = new java.io.FileInputStream(notificationFile)) {
            properties.load(input);
            for (String value : properties.stringPropertyNames()) {
                try { notifyPlayers.add(java.util.UUID.fromString(value)); }
                catch (IllegalArgumentException ignored) { }
            }
        } catch (IOException failure) {
            logger.warning("Could not load notification preferences: " + failure.getMessage());
        }
    }

    private void saveNotificationPreferences() {
        java.util.Properties properties = new java.util.Properties();
        for (java.util.UUID id : notifyPlayers) properties.setProperty(id.toString(), "true");
        try (java.io.FileOutputStream output = new java.io.FileOutputStream(notificationFile)) {
            properties.store(output, "RedstoneDetector per-player notifications");
        } catch (IOException failure) {
            logger.warning("Could not save notification preferences: " + failure.getMessage());
        }
    }

    public SpongeUpdateChecker updates() {
        return updateChecker;
    }

    public String version() {
        return config.version();
    }

    private static String round(double value) {
        return String.format(java.util.Locale.US, "%.2f", value);
    }

    private void everySecond() {
        try {
            engine.setServerLoad(tps(), mspt());
            boolean lowTps = tps() < engine.settings().criticalTps || mspt() >= engine.settings().serverMsptThreshold;
            if (lowTps && !discordLowTpsActive) {
                discordLowTpsActive = true;
                String alert = "⚠️ RedstoneDetector: TPS " + round(tps()) + ", MSPT " + round(mspt());
                discordWebhook.send(alert);
                notifyStaff(alert);
            } else if (!lowTps && discordLowTpsActive) {
                discordLowTpsActive = false;
                String alert = "✅ RedstoneDetector: TPS recovered to " + round(tps()) + ", MSPT " + round(mspt());
                discordWebhook.send(alert);
                notifyStaff(alert);
            }
            engine.tickSecond();
            estimateChunkCost();
            handleDetections();
            freezeManager.tick();
            sweepIdle(false);

            if (engine.settings().intelligentFreeze) {
                manageFreezes();
            }
            enforceStops();
            manageGlobalStop();
            maybeAutoScan();
            long now = System.currentTimeMillis();
            if (metricHistory != null && now >= nextMetricSnapshotAt) {
                nextMetricSnapshotAt = now + 60000L;
                try {
                    metricHistory.recordSnapshot(engine.chunks(), now);
                } catch (IOException failure) {
                    logger.warning("Could not append Sponge chunk metric history: " + failure.getMessage());
                }
            }
            playerHistory.prune();
        } catch (Throwable failure) {
            logger.warning("Second tick failed: " + failure);
        }
    }

    private void estimateChunkCost() {
        EngineSettings settings = engine.settings();
        int minUpdates = config.costEstimateMinUpdatesPerSec();
        double overhead = Math.max(0.0, engine.serverMspt() - settings.baselineMspt);
        boolean charge = engine.isLagging() && overhead > 0.0;

        long busyTotal = 0L;
        if (charge) {
            for (ChunkData data : engine.chunks().values()) {
                if (data.updatesPerSec >= minUpdates) {
                    busyTotal += data.updatesPerSec;
                }
            }
            charge = busyTotal > 0L;
        }

        int sustained = Math.max(1, settings.sustainedLagSeconds);
        for (Map.Entry<ChunkCoordinate, ChunkData> entry : engine.chunks().entrySet()) {
            ChunkCoordinate coord = entry.getKey();
            ChunkData data = entry.getValue();

            double cost = 0.0;
            if (charge && data.updatesPerSec >= minUpdates) {
                cost = overhead * data.updatesPerSec / busyTotal;
            }
            data.msptContribution = cost;

            int streak;
            if (cost >= settings.chunkMsptThreshold) {
                Integer previous = lagStreaks.get(coord);
                streak = (previous == null ? 0 : previous.intValue()) + 1;
                lagStreaks.put(coord, Integer.valueOf(streak));
            } else {
                streak = 0;
                lagStreaks.remove(coord);
            }
            data.lagStreak = Math.min(streak, sustained * 10);

            ActivityAnalyzer.computeScores(data, settings.maxRedstone, settings.maxEntities,
                    settings.updateScoreThreshold);
        }
    }

    private void handleDetections() {
        EngineSettings settings = engine.settings();
        List<LagSignal> signals = engine.tickDetectors();
        if (signals.isEmpty()) {
            return;
        }
        Set<ChunkCoordinate> candidates = new LinkedHashSet<ChunkCoordinate>();
        for (int index = 0; index < signals.size(); index++) {
            LagSignal signal = signals.get(index);
            ChunkCoordinate coord = signal.coord();
            if (settings.debugLogging) {
                logger.info("Detector signal " + signal + " at " + coord);
            }
            if (!settings.intelligentFreeze || engine.isFrozen(coord)
                    || freezeManager.isSuspended(coord) || !isAutoFreezeAllowed(coord) || !canActOn(coord)) {
                continue;
            }
            int radius = Math.max(0, settings.freezeRadius);
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    ChunkCoordinate candidate = new ChunkCoordinate(coord.world(),
                            coord.x() + dx, coord.z() + dz);
                    if ((dx == 0 && dz == 0) || isAutoFreezeAllowed(candidate)) {
                        candidates.add(candidate);
                    }
                }
            }
        }
        if (!candidates.isEmpty()) {
            int affected = freezeManager.freezeBatch(new java.util.ArrayList<ChunkCoordinate>(candidates),
                    "intelligent_detector", "detector signals");
            if (affected > 0 && settings.debugLogging) {
                logger.fine("Froze " + affected + " chunk(s) across " + signals.size()
                        + " detector signal(s).");
            }
        }
    }

    private int sweepIdle(boolean force) {
        int forgetAfter = config.forgetIdleAfterSeconds();
        if (forgetAfter <= 0 && !force) {
            return 0;
        }
        long cutoff = System.currentTimeMillis() - Math.max(1, forgetAfter) * 1000L;
        int minMechanisms = config.minTrackedMechanisms();
        int minEntities = config.minTrackedEntities();
        int minUpdates = config.costEstimateMinUpdatesPerSec();

        int removed = 0;
        Iterator<Map.Entry<ChunkCoordinate, ChunkData>> cursor =
                engine.chunks().entrySet().iterator();
        while (cursor.hasNext()) {
            Map.Entry<ChunkCoordinate, ChunkData> entry = cursor.next();
            ChunkCoordinate coord = entry.getKey();
            ChunkData data = entry.getValue();

            if (isProtected(coord)) {
                continue;
            }
            if (data.updatesPerSec >= minUpdates || data.msptContribution > 0.0) {
                continue;
            }
            boolean sizeable = data.redstoneCount.get() >= minMechanisms
                    || data.entityCount.get() >= minEntities;
            if (sizeable) {
                continue;
            }
            if (!force && data.lastActivity > cutoff) {
                continue;
            }
            cursor.remove();
            lagStreaks.remove(coord);
            removed++;
        }
        return removed;
    }

    private boolean isProtected(ChunkCoordinate coord) {
        return engine.isFrozen(coord) || stopped.contains(coord) || worlds.hasBackup(coord);
    }

    private void enforceStops() {
        int graceSeconds = config.hardStopAfterSeconds();
        if (graceSeconds <= 0 || stopped.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        long grace = graceSeconds * 1000L;

        int budget = 1;
        for (ChunkCoordinate coord : stopped) {
            if (budget <= 0) {
                return;
            }
            Long since = stoppedSince.get(coord);
            if (since == null) {
                stoppedSince.put(coord, Long.valueOf(now));
                continue;
            }
            if (now - since.longValue() < grace || worlds.hasBackup(coord)) {
                continue;
            }
            ChunkData data = engine.peek(coord);
            if (data == null || data.updatesPerSec <= 0) {
                continue;
            }
            budget--;
            final ChunkCoordinate target = coord;
            worlds.runAtChunk(target, new Runnable() {
                @Override
                public void run() {
                    int cleared = worlds.removeRedstone(target);
                    logger.warning("Stop at " + target + " kept ticking, removed " + cleared
                            + " mechanism blocks. They return on resume.");
                }
            });
        }
    }

    public void setThrottle(ChunkCoordinate coord, int factor) {
        if (coord == null) return;
        if (factor <= 1) manualThrottleFactors.remove(coord);
        else manualThrottleFactors.put(coord, Integer.valueOf(Math.max(2, Math.min(4, factor))));
        throttleCounters.remove(coord);
    }

    public boolean clearThrottle(ChunkCoordinate coord) {
        if (coord == null) return false;
        throttleCounters.remove(coord);
        return manualThrottleFactors.remove(coord) != null;
    }

    public int throttleFactor(ChunkCoordinate coord) {
        Integer manual = manualThrottleFactors.get(coord);
        int factor = manual == null ? 1 : manual.intValue();
        SpongeYaml yaml = config.config();
        if (yaml.getBoolean("throttle.auto.enabled", false)) {
            ChunkData data = engine.peek(coord);
            double tpsLimit = yaml.getDouble("throttle.auto.tps-below", 15.0);
            int hopperLimit = yaml.getInt("throttle.auto.hopper-updates-per-second", 120);
            int autoFactor = yaml.getInt("throttle.auto.factor", 2);
            if (data != null && tps() <= tpsLimit && data.hopperPerSec >= hopperLimit) {
                factor = Math.max(factor, autoFactor);
            }
        }
        return factor;
    }

    public boolean shouldThrottleTransfer(ChunkCoordinate coord) {
        int factor = throttleFactor(coord);
        if (factor <= 1) return false;
        Integer previous = throttleCounters.get(coord);
        int next = previous == null ? 1 : previous.intValue() + 1;
        if (next >= Integer.MAX_VALUE - 1000) next = 1;
        throttleCounters.put(coord, Integer.valueOf(next));
        return next % factor != 0;
    }

    public boolean isAutoFreezeAllowed(ChunkCoordinate coord) {
        SpongeYaml yaml = config.config();
        if (yaml.getStringList("protection.whitelisted-chunks").contains(coord.toString())) return false;
        List<String> owners = claimHook.owners(coord);
        List<String> white = yaml.getStringList("protection.whitelisted-owners");
        for (String owner : owners) {
            for (String protectedOwner : white) {
                if (owner.equalsIgnoreCase(protectedOwner)) return false;
            }
        }
        if (ru.stepanyaa.redstoneDetector.core.ClaimProtection.skipForeignOnly(
                yaml.getBoolean("protection.only-foreign-farms", false),
                owners, yaml.getStringList("protection.own-owners"))) return false;
        if (!yaml.getBoolean("luckperms.enabled", false)) return true;
        ChunkData data = engine.peek(coord);
        if (data == null) return true;
        if (owners.isEmpty()) owners = Collections.singletonList("default");
        for (String owner : owners) {
            String group = "default";
            if (!owner.equalsIgnoreCase("default")) {
                String resolved = luckPermsHook.primaryGroup(owner, coord.world());
                if (resolved != null && !resolved.trim().isEmpty()) group = resolved;
            }
            String base = "luckperms.group-thresholds." + group + ".";
            if (!yaml.contains(base + "min-updates-per-second")) base = "luckperms.group-thresholds.default.";
            int minUpdates = yaml.getInt(base + "min-updates-per-second", 0);
            int minMechanisms = yaml.getInt(base + "min-mechanisms", 0);
            double minMspt = yaml.getDouble(base + "min-mspt", 0.0);
            if (data.updatesPerSec < minUpdates || data.redstoneCount.get() < minMechanisms
                    || data.msptContribution < minMspt) return false;
        }
        return true;
    }

    private boolean canActOn(ChunkCoordinate coord) {
        long cooldown = config.freezeActionCooldownSeconds() * 1000L;
        Long last = freezeActionAt.get(coord);
        if (last != null && System.currentTimeMillis() - last.longValue() < cooldown) {
            return false;
        }
        freezeActionAt.put(coord, Long.valueOf(System.currentTimeMillis()));
        return true;
    }

    private void manageFreezes() {
        if (engine.settings().autoUnfreezeEnabled) {
            List<ChunkCoordinate> released = new java.util.ArrayList<ChunkCoordinate>();
            for (ChunkCoordinate coord : engine.releasable()) {
                if (!canActOn(coord)) {
                    continue;
                }
                if (freezeManager.releaseSilently(coord)) {
                    released.add(coord);
                    continue;
                }
                final ChunkCoordinate target = coord;
                engine.clearFrozen(target);
                worlds.runAtChunk(target, new Runnable() {
                    @Override
                    public void run() {
                        int restored = worlds.restoreRedstone(target);
                        if (restored > 0) {
                            logger.info("Restored " + restored + " blocks in " + target);
                        }
                    }
                });
            }
            freezeManager.announceReleased(released);
        }

        if (!engine.isLagging() || scanManager.isRunning()) {
            return;
        }
        List<ChunkCoordinate> culprits = engine.culprits();
        int budget = Math.min(1, culprits.size());
        for (int index = 0; index < budget; index++) {
            ChunkCoordinate target = culprits.get(index);
            if (!isAutoFreezeAllowed(target) || !canActOn(target)) {
                continue;
            }
            freezeManager.freeze(target, "lag_watchdog", "sustained_chunk_cost");
        }
    }

    private void manageGlobalStop() {
        if (manualGlobalStop) {

            return;
        }
        if (!engine.settings().globalFreezeEnabled) {
            globalStop = false;
            return;
        }
        long now = System.currentTimeMillis();
        if (!engine.isLagging()) {
            healthySeconds++;
            boolean held = now - globalStopSince >= config.globalFreezeMinSeconds() * 1000L;

            if (globalStop && held && healthySeconds >= 5) {
                globalStop = false;
                logger.info(SpongeLog.strip(messages.get("cmd.freeze.off",
                        "&aGlobal redstone freeze &2DISABLED&a.")));
            }
            return;
        }
        healthySeconds = 0;
        if (now - manualReleaseAt < 30000L) {

            return;
        }
        if (!globalStop && engine.shouldFreezeGlobally()) {
            globalStop = true;
            globalStopSince = now;
            logger.warning(SpongeLog.strip(messages.get("cmd.freeze.on",
                    "&aGlobal redstone freeze &cENABLED&a.")));
        }
    }

    private void maybeAutoScan() {
        if (!config.scanOnLowTps() || scanManager.isRunning() || !engine.isLagging()) {
            return;
        }

        if (globalStop()) {
            return;
        }
        long now = System.currentTimeMillis();
        long cooldown = config.forcedScanCooldownSeconds() * 1000L;
        if (now - lastAutoScan < cooldown
                || now - scanManager.lastScanTime() < cooldown) {
            return;
        }
        lastAutoScan = now;
        logger.info(SpongeLog.strip(messages.get("chunk.scan_forced",
                "Forced scanning of all chunks due to low TPS")));
        scanManager.start(null);
    }

    private void scanSlice() {
        if (scanManager.isRunning()) {
            return;
        }
        if (globalStop()) {

            return;
        }
        try {
            List<String> names = worlds.worldNames();
            if (names.isEmpty()) {
                return;
            }
            if (worldCursor >= names.size()) {
                worldCursor = 0;
            }
            String worldName = names.get(worldCursor);
            List<ChunkCoordinate> chunks = worlds.loadedChunks(worldName);
            if (chunks.isEmpty()) {
                worldCursor++;
                chunkCursor = 0;
                return;
            }
            int budget = Math.max(1, engine.settings().chunksPerTick);
            for (int done = 0; done < budget; done++) {
                if (chunkCursor >= chunks.size()) {
                    chunkCursor = 0;
                    worldCursor++;
                    return;
                }
                scanAndTrack(chunks.get(chunkCursor++));
            }
        } catch (Throwable failure) {
            logger.warning("Scan cycle failed: " + failure);
        }
    }

    public boolean scanAndTrack(ChunkCoordinate coord) {
        if (coord == null) {
            return false;
        }
        ChunkScan scan = worlds.scanChunk(coord);
        if (!worthTracking(coord, scan)) {
            forget(coord);
            return false;
        }
        engine.applyScan(coord, scan);
        EngineSettings settings = engine.settings();
        ActivityAnalyzer.computeScores(engine.data(coord), settings.maxRedstone,
                settings.maxEntities, settings.updateScoreThreshold);
        return engine.isSuspicious(coord);
    }

    private boolean worthTracking(ChunkCoordinate coord, ChunkScan scan) {
        if (isProtected(coord)) {
            return true;
        }
        if (scan.redstoneTotal >= config.minTrackedMechanisms()) {
            return true;
        }
        if (scan.entityTotal >= config.minTrackedEntities()) {
            return true;
        }
        ChunkData data = engine.peek(coord);
        return data != null
                && (data.updatesPerSec >= config.costEstimateMinUpdatesPerSec()
                    || data.msptContribution > 0.0);
    }

    public boolean forget(ChunkCoordinate coord) {
        if (coord == null || isProtected(coord)) {
            return false;
        }
        lagStreaks.remove(coord);
        return engine.chunks().remove(coord) != null;
    }

    public int scanEverything() {
        int scanned = 0;
        for (String worldName : worlds.worldNames()) {
            for (ChunkCoordinate coord : worlds.loadedChunks(worldName)) {
                scanAndTrack(coord);
                scanned++;
            }
        }
        return scanned;
    }

    public void stopRedstone(ChunkCoordinate coord) {
        if (coord != null) {
            stopped.add(coord);
            stoppedSince.put(coord, Long.valueOf(System.currentTimeMillis()));
        }
    }

    public void resumeRedstone(ChunkCoordinate coord) {
        if (coord == null) {
            return;
        }
        stopped.remove(coord);
        stoppedSince.remove(coord);
        if (freezeManager.release(coord)) {
            return;
        }
        if (worlds.hasBackup(coord)) {
            final ChunkCoordinate target = coord;
            worlds.runAtChunk(target, new Runnable() {
                @Override
                public void run() {
                    int restored = worlds.restoreRedstone(target);
                    logger.info("Resumed " + target + ": restored " + restored + " blocks.");
                }
            });
        }
    }

    public boolean isStopped(ChunkCoordinate coord) {
        return coord != null && stopped.contains(coord);
    }

    public List<ChunkCoordinate> stoppedChunks() {
        return new java.util.ArrayList<ChunkCoordinate>(stopped);
    }

    public boolean globalStop() {
        return manualGlobalStop || globalStop;
    }

    public void setGlobalStop(boolean value) {
        manualGlobalStop = value;
        if (value) {
            globalStopSince = System.currentTimeMillis();
        } else {
            globalStop = false;

            manualReleaseAt = System.currentTimeMillis();
        }
        logger.info(SpongeLog.strip(messages.get(value ? "cmd.freeze.on" : "cmd.freeze.off",
                value ? "&aGlobal redstone freeze &cENABLED&a."
                        : "&aGlobal redstone freeze &2DISABLED&a.")));
    }

    public boolean isSuppressed(ChunkCoordinate coord) {
        return globalStop() || isStopped(coord);
    }

    public int freezeCulprits() {
        List<ChunkCoordinate> targets = engine.culprits();
        if (targets.isEmpty()) {
            targets = busiestChunks();
        }
        List<ChunkCoordinate> eligible = new java.util.ArrayList<ChunkCoordinate>();
        for (ChunkCoordinate coord : targets) {
            if (isAutoFreezeAllowed(coord)) {
                eligible.add(coord);
            }
        }
        return freezeManager.freezeBatch(eligible, "smart_freeze", "manual_request");
    }

    private List<ChunkCoordinate> busiestChunks() {
        EngineSettings settings = engine.settings();
        int minUpdates = Math.max(20, settings.culpritMinUpdatesPerSec / 4);
        int minMechanisms = Math.max(config.minTrackedMechanisms(),
                settings.culpritMinMechanisms / 4);

        List<ChunkCoordinate> found = new java.util.ArrayList<ChunkCoordinate>();
        for (Map.Entry<ChunkCoordinate, ChunkData> entry : engine.chunks().entrySet()) {
            ChunkCoordinate coord = entry.getKey();
            final ChunkData data = entry.getValue();
            if (engine.isFrozen(coord) || data.clearedByAdmin || !data.scanned) {
                continue;
            }
            boolean busy = data.updatesPerSec >= minUpdates;
            boolean mechanical = data.redstoneCount.get() >= minMechanisms;
            if (busy && mechanical) {
                found.add(coord);
            }
        }

        final Map<ChunkCoordinate, ChunkData> snapshot = engine.chunks();
        java.util.Collections.sort(found, new java.util.Comparator<ChunkCoordinate>() {
            @Override
            public int compare(ChunkCoordinate left, ChunkCoordinate right) {
                return Double.compare(score(snapshot.get(right)), score(snapshot.get(left)));
            }

            private double score(ChunkData data) {
                return data == null ? 0.0
                        : data.msptContribution * 1000.0 + data.updatesPerSec;
            }
        });
        return found.size() > 3 ? found.subList(0, 3) : found;
    }

    public double tps() {
        return tpsMonitor.tps();
    }

    public double mspt() {
        return tpsMonitor.mspt();
    }

    public SpongeTpsMonitor tpsMonitor() {
        return tpsMonitor;
    }

    public Map<ChunkCoordinate, ChunkData> chunks() {
        return engine.chunks();
    }
}
