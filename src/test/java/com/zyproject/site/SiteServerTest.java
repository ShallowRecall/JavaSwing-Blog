package com.zyproject.site;

import com.sun.net.httpserver.HttpHandler;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.BindException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SiteServerTest {
    private static final HttpHandler NOTHING = exchange -> exchange.close();

    @Test
    void aPortThatAlreadyHasAServerIsReportedInsteadOfShared() throws IOException {
        try (SiteServer first = SiteServer.start(new SiteConfig("127.0.0.1", 0, "博客", ""), 1, NOTHING)) {
            assertEquals("http://127.0.0.1:" + first.port(), first.url());

            assertThrows(BindException.class,
                    () -> SiteServer.start(new SiteConfig("127.0.0.1", first.port(), "博客", ""), 1, NOTHING));
        }
    }
}
