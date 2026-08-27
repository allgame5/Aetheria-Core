package io.papermc.paper.discord;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.server.MinecraftServer;

/**
 * Lightweight, fully asynchronous Discord webhook integration.
 *
 * <p>All outbound HTTP traffic is dispatched to a dedicated single-thread daemon executor,
 * so nothing in this class ever blocks the main server tick loop.</p>
 *
 * <p>Drop the webhook URL below to enable notifications.</p>
 */
public final class DiscordWebhookManager {

    /** Set this to your Discord webhook URL to enable the integration. */
    public static final String WEBHOOK_URL = ""; // TODO: insert your webhook URL here

    /** The supported webhook notification event types and their embed colors. */
    public static final class EventType {
        public static final EventType STARTUP = new EventType("Startup", 0x00FF00);
        public static final EventType SHUTDOWN = new EventType("Shutdown", 0xFF0000);
        public static final EventType CRASH = new EventType("Crash", 0x8B0000);
        public static final EventType LOW_TPS = new EventType("Low TPS", 0xFFFF00);
        public static final EventType ADMIN_ACTION = new EventType("Admin Action", 0x0000FF);

        private final String name;
        private final int color;

        private EventType(final String name, final int color) {
            this.name = name;
            this.color = color;
        }

        public String name() {
            return this.name;
        }

        public int color() {
            return this.color;
        }
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build();

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        final Thread thread = new Thread(runnable, "Aetheria-Discord-Webhook");
        thread.setDaemon(true);
        return thread;
    });

    private static final AtomicBoolean SHUT_DOWN = new AtomicBoolean(false);

    private DiscordWebhookManager() {
    }

    /**
     * Sends a webhook notification with the default server title.
     *
     * @param type    the event type (controls the embed colour)
     * @param message the message body
     */
    public static void send(final EventType type, final String message) {
        send(type, serverName(), message);
    }

    /**
     * Queues a webhook embed. Returns immediately; the HTTP request runs off-thread.
     *
     * @param type  the event type (controls the embed colour)
     * @param title the embed title
     * @param body  the embed description
     */
    public static void send(final EventType type, final String title, final String body) {
        if (WEBHOOK_URL.isEmpty() || SHUT_DOWN.get()) {
            return;
        }
        EXECUTOR.execute(() -> post(type, title, body));
    }

    private static void post(final EventType type, final String title, final String body) {
        final String payload = "{\"embeds\":[{"
            + "\"title\":\"" + escape(title) + "\","
            + "\"description\":\"" + escape(body) + "\","
            + "\"color\":" + type.color()
            + "}]}";

        final HttpRequest request = HttpRequest.newBuilder(URI.create(WEBHOOK_URL))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(payload))
            .build();

        try {
            HTTP.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (IOException | InterruptedException ignored) {
            // Non-fatal: do not let webhook errors propagate into the server.
        }
    }

    private static String serverName() {
        return MinecraftServer.getServer() != null
            ? MinecraftServer.getServer().getServerModName()
            : "Aetheria Core";
    }

    private static String escape(final String value) {
        return value == null ? "" : value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n");
    }

    /** Gracefully shuts the executor down during server stop. */
    public static void shutdown() {
        if (SHUT_DOWN.compareAndSet(false, true)) {
            EXECUTOR.shutdown();
        }
    }
}