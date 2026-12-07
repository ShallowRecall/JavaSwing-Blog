package com.zyproject.site;

import com.zyproject.config.Settings;

import java.util.Map;

/**
 * Where the public site listens and what it is called. Each value comes from its blog.site.* system property,
 * then its BLOG_SITE_* environment variable, and then the default.
 */
public record SiteConfig(String bindAddress, int port, String title, String description) {
    public SiteConfig {
        if (bindAddress == null || bindAddress.isBlank()) {
            throw new IllegalArgumentException("bindAddress is required");
        }
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("port must be between 0 and 65535");
        }
        title = title == null || title.isBlank() ? "JavaSwing Blog" : title.strip();
        description = description == null ? "" : description.strip();
    }

    public static SiteConfig fromSystemProperties() {
        return from(System.getProperties(), System.getenv());
    }

    static SiteConfig from(Map<?, ?> properties, Map<String, String> environment) {
        return new SiteConfig(
                Settings.value(properties, environment, "blog.site.bind", "BLOG_SITE_BIND", "127.0.0.1"),
                Settings.intValue(properties, environment, "blog.site.port", "BLOG_SITE_PORT", 8080),
                Settings.value(properties, environment, "blog.site.title", "BLOG_SITE_TITLE", "JavaSwing Blog"),
                Settings.value(properties, environment, "blog.site.description", "BLOG_SITE_DESCRIPTION",
                        "记录、思考与分享"));
    }

    /** Where a browser on this machine finds the site that listens on the given port. */
    public String url(int listeningPort) {
        String host = bindAddress;
        if (host.equals("0.0.0.0") || host.equals("::") || host.equals("[::]")) {
            host = "localhost";
        } else if (host.contains(":") && !host.startsWith("[")) {
            host = "[" + host + "]";
        }
        return "http://" + host + ":" + listeningPort;
    }
}
