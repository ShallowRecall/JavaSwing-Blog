package com.zyproject.ui;

import javax.swing.ImageIcon;
import java.net.URL;

/** Loads assets from the application classpath, independent of the launch directory. */
public final class ResourceLoader {
    private ResourceLoader() {
    }

    public static URL resource(String path) {
        String normalized = path.startsWith("/") ? path.substring(1) : path;
        return Thread.currentThread().getContextClassLoader().getResource(normalized);
    }

    public static ImageIcon icon(String path) {
        URL url = resource(path);
        return url == null ? null : new ImageIcon(url);
    }
}
