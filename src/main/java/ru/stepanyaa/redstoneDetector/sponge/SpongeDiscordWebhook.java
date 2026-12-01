package ru.stepanyaa.redstoneDetector.sponge;

import ru.stepanyaa.redstoneDetector.DiscordWebhookQueue;

import java.util.logging.Logger;

public final class SpongeDiscordWebhook {
    private final SpongeDetector detector;
    private final DiscordWebhookQueue queue;

    public SpongeDiscordWebhook(SpongeDetector detector, Logger logger) {
        this.detector = detector;
        this.queue = new DiscordWebhookQueue(logger, "RedstoneDetector-Sponge-Discord");
    }

    public void send(String message) {
        SpongeYaml config = detector.config().config();
        if (!config.getBoolean("discord.enabled", false)) {
            return;
        }
        String endpoint = config.getString("discord.webhook-url", "").trim();
        if (!endpoint.startsWith("https://")) {
            return;
        }
        queue.send(endpoint, message);
    }

    public void shutdown() {
        queue.close();
    }
}
