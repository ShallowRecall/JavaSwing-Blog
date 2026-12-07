package com.zyproject.site;

import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/** The JDK's own HTTP server with the site's handler on every path. */
public final class SiteServer implements AutoCloseable {
    private final SiteConfig config;
    private final HttpServer server;
    private final ExecutorService workers;

    private SiteServer(SiteConfig config, HttpServer server, ExecutorService workers) {
        this.config = config;
        this.server = server;
        this.workers = workers;
    }

    /** Starts listening. Port 0 in the configuration asks the system for a free port; see {@link #port()}. */
    public static SiteServer start(SiteConfig config, int workerCount, HttpHandler handler) throws IOException {
        InetAddress address = InetAddress.getByName(config.bindAddress());
        HttpServer server = HttpServer.create(new InetSocketAddress(address, config.port()), 128);
        AtomicInteger sequence = new AtomicInteger();
        ThreadFactory naming = work -> {
            Thread thread = new Thread(work, "site-worker-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        ExecutorService workers = Executors.newFixedThreadPool(workerCount, naming);
        server.createContext("/", handler);
        server.setExecutor(workers);
        server.start();
        return new SiteServer(config, server, workers);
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
    }
}
