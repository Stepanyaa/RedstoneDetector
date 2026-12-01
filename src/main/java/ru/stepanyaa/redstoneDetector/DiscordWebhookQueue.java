package ru.stepanyaa.redstoneDetector;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DiscordWebhookQueue {
    private static final int MAX_PENDING = 128;
    private static final long MIN_INTERVAL_MILLIS = 1100L;
    private static final long MAX_RETRY_MILLIS = 120000L;
    private static final Pattern RETRY_AFTER_PATTERN =
            Pattern.compile("\\\"retry_after\\\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)");

    private final Logger logger;
    private final ArrayDeque<PendingMessage> queue = new ArrayDeque<PendingMessage>();
    private final ExecutorService executor;
    private boolean workerRunning;
    private boolean closed;
    private long lastWarningAt;
    private long lastRequestAt;

    public DiscordWebhookQueue(Logger logger, String threadName) {
        this.logger = logger;
        this.executor = Executors.newSingleThreadExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable task) {
                Thread thread = new Thread(task, threadName);
                thread.setDaemon(true);
                return thread;
            }
        });
    }

    public void send(String endpoint, String message) {
        if (endpoint == null || !endpoint.trim().startsWith("https://")
                || message == null || message.trim().isEmpty()) {
            return;
        }
        synchronized (this) {
            if (closed) {
                return;
            }
            for (PendingMessage pending : queue) {
                if (pending.endpoint.equals(endpoint) && pending.message.equals(message)) {
                    return;
                }
            }
            if (queue.size() >= MAX_PENDING) {
                warnLimited("Discord notification queue is full; additional messages are being dropped.");
                return;
            }
            queue.addLast(new PendingMessage(endpoint, message));
            if (!workerRunning) {
                workerRunning = true;
                executor.execute(new Runnable() {
                    @Override
                    public void run() {
                        drain();
                    }
                });
            }
        }
    }

    public void close() {
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            queue.clear();
        }
        executor.shutdownNow();
    }

    private void drain() {
        long retryDelay = 2000L;
        while (true) {
            PendingMessage pending;
            synchronized (this) {
                if (closed) {
                    workerRunning = false;
                    return;
                }
                pending = queue.pollFirst();
                if (pending == null) {
                    workerRunning = false;
                    return;
                }
            }

            long wait = lastRequestAt + MIN_INTERVAL_MILLIS - System.currentTimeMillis();
            if (!sleep(Math.max(0L, wait))) {
                finishWorker();
                return;
            }

            DeliveryResult result = post(pending.endpoint, pending.message);
            lastRequestAt = System.currentTimeMillis();
            if (result.status == 429) {
                requeueFirst(pending);
                long delay = result.retryAfterMillis > 0L
                        ? Math.min(MAX_RETRY_MILLIS, result.retryAfterMillis)
                        : retryDelay;
                warnLimited("Discord rate limit reached (HTTP 429); queued notifications will resume in "
                        + Math.max(1L, delay / 1000L) + " second(s).");
                if (!sleep(delay)) {
                    finishWorker();
                    return;
                }
                retryDelay = Math.min(MAX_RETRY_MILLIS, Math.max(2000L, delay * 2L));
                continue;
            }

            if (result.status >= 500 || result.status < 0) {
                requeueFirst(pending);
                warnLimited("Discord webhook temporarily unavailable (HTTP " + result.status
                        + "); retrying queued notifications.");
                if (!sleep(retryDelay)) {
                    finishWorker();
                    return;
                }
                retryDelay = Math.min(MAX_RETRY_MILLIS, retryDelay * 2L);
                continue;
            }

            if (result.status < 200 || result.status >= 300) {
                warnLimited("Discord webhook returned HTTP " + result.status + ".");
            } else {
                retryDelay = 2000L;
            }
        }
    }

    private DeliveryResult post(String endpoint, String message) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(endpoint).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            byte[] body = ("{\"content\":\"" + escape(message) + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }
            int status = connection.getResponseCode();
            long retryAfter = parseRetryAfter(connection.getHeaderField("Retry-After"));
            if (status == 429 && retryAfter <= 0L) {
                retryAfter = readRetryAfterBody(connection.getErrorStream());
            }
            return new DeliveryResult(status, retryAfter);
        } catch (Exception failure) {
            return new DeliveryResult(-1, 0L);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private long readRetryAfterBody(InputStream input) {
        if (input == null) {
            return 0L;
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            StringBuilder body = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null && body.length() < 4096) {
                body.append(line);
            }
            Matcher matcher = RETRY_AFTER_PATTERN.matcher(body);
            if (matcher.find()) {
                return (long) Math.ceil(Double.parseDouble(matcher.group(1)) * 1000.0);
            }
        } catch (Exception ignored) {
        }
        return 0L;
    }

    private long parseRetryAfter(String header) {
        if (header == null || header.trim().isEmpty()) {
            return 0L;
        }
        try {
            double seconds = Double.parseDouble(header.trim());
            return Math.max(1000L, (long) Math.ceil(seconds * 1000.0));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private void requeueFirst(PendingMessage pending) {
        synchronized (this) {
            if (!closed && queue.size() < MAX_PENDING) {
                queue.addFirst(pending);
            } else if (!closed) {
                warnLimited("Discord notification queue is full; a retrying message was dropped.");
            }
        }
    }

    private void finishWorker() {
        synchronized (this) {
            workerRunning = false;
            if (!closed && !queue.isEmpty()) {
                workerRunning = true;
                executor.execute(new Runnable() {
                    @Override
                    public void run() {
                        drain();
                    }
                });
            }
        }
    }

    private boolean sleep(long millis) {
        if (millis <= 0L) {
            return true;
        }
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private synchronized void warnLimited(String message) {
        long now = System.currentTimeMillis();
        if (now - lastWarningAt < 60000L) {
            return;
        }
        lastWarningAt = now;
        logger.warning(message);
    }

    private static String escape(String value) {
        StringBuilder escaped = new StringBuilder(value.length() + 16);
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '\\': escaped.append("\\\\"); break;
                case '"': escaped.append("\\\""); break;
                case '\n': escaped.append("\\n"); break;
                case '\r': escaped.append("\\r"); break;
                case '\t': escaped.append("\\t"); break;
                default:
                    if (character < 0x20) escaped.append(' ');
                    else escaped.append(character);
            }
        }
        return escaped.toString();
    }

    private static final class PendingMessage {
        private final String endpoint;
        private final String message;

        private PendingMessage(String endpoint, String message) {
            this.endpoint = endpoint;
            this.message = message;
        }
    }

    private static final class DeliveryResult {
        private final int status;
        private final long retryAfterMillis;

        private DeliveryResult(int status, long retryAfterMillis) {
            this.status = status;
            this.retryAfterMillis = retryAfterMillis;
        }
    }
}
