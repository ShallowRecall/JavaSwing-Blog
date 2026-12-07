package com.zyproject.site;

import com.zyproject.config.Settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Where the public site listens, what it is called, and whether a reverse proxy in front of it is believed about
 * where each request comes from, and which proxies may stand in front of that one. Each value comes from its
 * blog.site.* system property, then its BLOG_SITE_* environment variable, and then the default.
 */
public record SiteConfig(String bindAddress, int port, String title, String description, boolean trustProxy,
                         List<AddressRange> trustedProxies) {
    public SiteConfig {
        if (bindAddress == null || bindAddress.isBlank()) {
            throw new IllegalArgumentException("bindAddress is required");
        }
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("port must be between 0 and 65535");
        }
        title = title == null || title.isBlank() ? "JavaSwing Blog" : title.strip();
        description = description == null ? "" : description.strip();
        trustedProxies = trustedProxies == null ? List.of() : List.copyOf(trustedProxies);
    }

    /** A site reached directly: nobody is in front of it who could be believed about where a request comes from. */
    public SiteConfig(String bindAddress, int port, String title, String description) {
        this(bindAddress, port, title, description, false, List.of());
    }

    /** A site behind one trusted proxy, which nothing stands in front of. */
    public SiteConfig(String bindAddress, int port, String title, String description, boolean trustProxy) {
        this(bindAddress, port, title, description, trustProxy, List.of());
    }

    public static SiteConfig fromSystemProperties() {
        return from(System.getProperties(), System.getenv());
    }

    static SiteConfig from(Map<?, ?> properties, Map<String, String> environment) {
        boolean trustProxy = Settings.booleanValue(properties, environment, "blog.site.trust-proxy",
                "BLOG_SITE_TRUST_PROXY", false);
        return new SiteConfig(
                Settings.value(properties, environment, "blog.site.bind", "BLOG_SITE_BIND", "127.0.0.1"),
                Settings.intValue(properties, environment, "blog.site.port", "BLOG_SITE_PORT", 8080),
                Settings.value(properties, environment, "blog.site.title", "BLOG_SITE_TITLE", "JavaSwing Blog"),
                Settings.value(properties, environment, "blog.site.description", "BLOG_SITE_DESCRIPTION",
                        "记录、思考与分享"),
                trustProxy,
                trustedProxies(properties, environment, trustProxy));
    }

    /**
     * The proxies that may stand in front of the trusted one, from a comma-separated list of addresses and ranges.
     * Only a trusted proxy writes the list these are stepped over in, so naming them without one is refused rather
     * than ignored.
     */
    private static List<AddressRange> trustedProxies(Map<?, ?> properties, Map<String, String> environment,
                                                     boolean trustProxy) {
        String value = Settings.value(properties, environment, "blog.site.trusted-proxies",
                "BLOG_SITE_TRUSTED_PROXIES", "");
        if (value.isEmpty()) {
            return List.of();
        }
        if (!trustProxy) {
            throw new IllegalArgumentException("Invalid configuration: blog.site.trusted-proxies (or "
                    + "BLOG_SITE_TRUSTED_PROXIES) names the proxies in front of the reverse proxy, so it needs "
                    + "blog.site.trust-proxy (or BLOG_SITE_TRUST_PROXY) to be true");
        }
        List<AddressRange> ranges = new ArrayList<>();
        for (String entry : value.split(",", -1)) {
            AddressRange range = AddressRange.parse(entry);
            if (range == null) {
                throw new IllegalArgumentException("Invalid address configuration: blog.site.trusted-proxies (or "
                        + "BLOG_SITE_TRUSTED_PROXIES) has an entry that is not an address or a range: \""
                        + entry.strip() + "\"");
            }
            ranges.add(range);
        }
        return ranges;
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
