package com.zyproject.site;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/**
 * The stylesheet and the icons, read from the application's resources once at startup. The icon comes as a
 * drawing and as a picture: Chrome draws no SVG icon and asks for /favicon.ico on every page instead.
 */
public final class Assets {
    private final Reply stylesheet;
    private final Reply picture;
    private final Reply drawing;

    private Assets(Reply stylesheet, Reply picture, Reply drawing) {
        this.stylesheet = stylesheet;
        this.picture = picture;
        this.drawing = drawing;
    }

    public static Assets load() {
        return new Assets(
                Reply.asset("text/css; charset=utf-8", read("/site/site.css")),
                Reply.asset("image/png", read("/site/favicon.png")),
                Reply.asset("image/svg+xml", read("/site/favicon.svg")));
    }

    Reply stylesheet() {
        return stylesheet;
    }

    /** The icon as a PNG, which every browser shows, also when it asks for /favicon.ico. */
    Reply picture() {
        return picture;
    }

    /** The icon as an SVG drawing, for the browsers that show one. */
    Reply drawing() {
        return drawing;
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
