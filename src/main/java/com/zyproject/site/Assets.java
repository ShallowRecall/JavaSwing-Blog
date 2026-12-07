package com.zyproject.site;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/** The stylesheet and the icon, read from the application's resources once at startup. */
public final class Assets {
    private final Reply stylesheet;
    private final Reply icon;

    private Assets(Reply stylesheet, Reply icon) {
        this.stylesheet = stylesheet;
        this.icon = icon;
    }

    public static Assets load() {
        return new Assets(
                Reply.asset("text/css; charset=utf-8", read("/site/site.css")),
                Reply.asset("image/svg+xml", read("/site/favicon.svg")));
    }

    Reply stylesheet() {
        return stylesheet;
    }

    Reply icon() {
        return icon;
    }

    private static byte[] read(String resource) {
        try (InputStream in = Assets.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("The site resource " + resource + " is missing");
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("The site resource " + resource + " cannot be read", e);
        }
    }
}
