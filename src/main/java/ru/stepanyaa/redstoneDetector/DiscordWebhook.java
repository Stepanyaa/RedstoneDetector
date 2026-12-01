package ru.stepanyaa.redstoneDetector;

public final class DiscordWebhook {
    private final RedstoneDetector plugin;
    private final DiscordWebhookQueue queue;

    public DiscordWebhook(RedstoneDetector plugin) {
        this.plugin = plugin;
        this.queue = new DiscordWebhookQueue(plugin.getLogger(), "RedstoneDetector-Discord");
    }

    public void send(String message) {
        if (!plugin.getConfig().getBoolean("discord.enabled", false)) {
            return;
        }
        String endpoint = plugin.getConfig().getString("discord.webhook-url", "");
        if (endpoint == null || endpoint.trim().isEmpty()) {
            return;
        }
        if (!endpoint.trim().startsWith("https://")) {
            return;
        }
        queue.send(endpoint.trim(), message);
    }

    public void shutdown() {
        queue.close();
    }
}
