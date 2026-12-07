package com.zyproject.site;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The JDK's own HTTP server with the site's handler on every path. The body of a POST is read before the handler
 * runs, and within a time limit, so that a connection which promises a form and never sends it keeps no worker.
 */
public final class SiteServer implements AutoCloseable {
    /** The attribute under which the handler finds the bytes of a POST's body. */
    static final String BODY = "com.zyproject.site.body";
    /** No form of the site comes near this length, and a longer body is left unread. */
    private static final long BODY_LIMIT = 64 * 1024;
    private static final Duration BODY_TIMEOUT = Duration.ofSeconds(5);

    private final SiteConfig config;
    private final HttpServer server;
    private final ExecutorService workers;
    private final ScheduledExecutorService watchdog;

    private SiteServer(SiteConfig config, HttpServer server, ExecutorService workers,
                       ScheduledExecutorService watchdog) {
        this.config = config;
        this.server = server;
        this.workers = workers;
        this.watchdog = watchdog;
    }

    /** Starts listening. Port 0 in the configuration asks the system for a free port; see {@link #port()}. */
    public static SiteServer start(SiteConfig config, int workerCount, HttpHandler handler) throws IOException {
        return start(config, workerCount, BODY_TIMEOUT, handler);
    }

    static SiteServer start(SiteConfig config, int workerCount, Duration bodyTimeout, HttpHandler handler)
            throws IOException {
        InetAddress address = InetAddress.getByName(config.bindAddress());
        HttpServer server = HttpServer.create(new InetSocketAddress(address, config.port()), 128);
        AtomicInteger sequence = new AtomicInteger();
        ExecutorService workers = Executors.newFixedThreadPool(workerCount,
                work -> daemon(work, "site-worker-" + sequence.incrementAndGet()));
        ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(
                work -> daemon(work, "site-watchdog"));
        server.createContext("/", readingBodies(handler, watchdog, bodyTimeout));
        server.setExecutor(workers);
        server.start();
        return new SiteServer(config, server, workers, watchdog);
    }

    private static Thread daemon(Runnable work, String name) {
        Thread thread = new Thread(work, name);
        thread.setDaemon(true);
        return thread;
    }

    /**
     * Wraps the handler so that a POST arrives with its body already read. A body that is chunked, longer than any
     * form of this site, or misstated is left unread and the connection is closed, because waiting for the rest of
     * it would keep a worker. The other methods are left to the handler, which answers them without reading.
     */
    private static HttpHandler readingBodies(HttpHandler handler, ScheduledExecutorService watchdog, Duration limit) {
        return exchange -> {
            long length = exchange.getRequestMethod().equals("POST") ? announced(exchange.getRequestHeaders()) : 0;
            if (length == 0) {
                handler.handle(exchange);
                return;
            }
            if (length < 0) {
                exchange.close();
                return;
            }
            var stalled = watchdog.schedule(() -> exchange.close(), limit.toMillis(), TimeUnit.MILLISECONDS);
            byte[] body;
            try {
                body = exchange.getRequestBody().readNBytes((int) length);
            } finally {
                stalled.cancel(false);
            }
            if (body.length < length) {
                // The connection ended, or the watchdog closed it. Half a form cannot be read.
                exchange.close();
                return;
            }
            exchange.setAttribute(BODY, body);
            handler.handle(exchange);
        };
    }

    /** How many bytes of body a POST announces: 0 for none, and -1 for one that will not be read. */
    private static long announced(Headers headers) {
        if (headers.getFirst("Transfer-Encoding") != null) {
            return -1;
        }
        String length = headers.getFirst("Content-Length");
        if (length == null) {
            return 0;
        }
        try {
            long announced = Long.parseLong(length.trim());
            return announced >= 0 && announced <= BODY_LIMIT ? announced : -1;
        } catch (NumberFormatException misstated) {
            return -1;
        }
    }

    /** The port being listened on, which is chosen by the system when the configuration asked for 0. */
    public int port() {
        return server.getAddress().getPort();
    }

    /** Where a browser on this machine finds the site; see {@link SiteConfig#url(int)}. */
    public String url() {
        return config.url(port());
    }

    @Override
    public void close() {
        server.stop(1);
        workers.shutdownNow();
        watchdog.shutdownNow();
    }
}
