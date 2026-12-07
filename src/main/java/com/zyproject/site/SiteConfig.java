package com.zyproject.site;

import com.zyproject.config.Settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Where the public site listens, what it is called, whether a reverse proxy in front of it is believed about
 * where each request comes from, which proxies may stand in front of that one, who may make an account, and
 * where visitors reach the site. Each value comes from its blog.site.* system property, then its BLOG_SITE_*
 * environment variable, and then the default.
 */
public record SiteConfig(String bindAddress, int port, String title, String description, boolean trustProxy,
                         List<AddressRange> trustedProxies, SignUpMode signUp, String publicUrl) {
    /**
     * An address visitors reach a site at, and nothing more: a scheme, a host, and a port. No user, no path and
     * no query, because it is the first part of a link and not a page.
     */
    private static final Pattern ORIGIN = Pattern.compile(
            "(?:https?://)(?:[A-Za-z0-9.-]+|\\[[0-9A-Fa-f:]+])(?::([0-9]{1,5}))?");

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
        signUp = signUp == null ? SignUpMode.OPEN : signUp;
        publicUrl = publicUrl == null ? "" : publicUrl.strip().replaceAll("/+$", "");
        Matcher origin = ORIGIN.matcher(publicUrl);
        if (!publicUrl.isEmpty() && (!origin.matches() || portTooLarge(origin.group(1)))) {
            throw new IllegalArgumentException("Invalid configuration: blog.site.url (or BLOG_SITE_URL) is not the "
                    + "whole address visitors reach the site at, such as https://blog.example.com: \"" + shown(publicUrl)
                    + "\"");
        }
    }

    /**
     * The address as it may be repeated in a message. What stands before an @ in it may be a name and a secret,
     * which then stays out.
     */
    private static String shown(String address) {
        int scheme = address.indexOf("://");
        int at = address.lastIndexOf('@');
        return scheme < 0 || at < scheme ? address : address.substring(0, scheme + 3) + "…" + address.substring(at);
    }

    private static boolean portTooLarge(String port) {
        return port != null && Integer.parseInt(port) > 65535;
    }

    /** A site reached directly: nobody is in front of it who could be believed about where a request comes from. */
    public SiteConfig(String bindAddress, int port, String title, String description) {
        this(bindAddress, port, title, description, false, List.of());
    }

    /** A site behind one trusted proxy, which nothing stands in front of. */
    public SiteConfig(String bindAddress, int port, String title, String description, boolean trustProxy) {
        this(bindAddress, port, title, description, trustProxy, List.of());
    }

    /** A site where anybody may make an account, as {@link SignUpMode#OPEN} says. */
    public SiteConfig(String bindAddress, int port, String title, String description, boolean trustProxy,
                      List<AddressRange> trustedProxies) {
        this(bindAddress, port, title, description, trustProxy, trustedProxies, SignUpMode.OPEN);
    }

    /** A site that sends no letters, so that nobody has to say where the visitors reach it. */
    public SiteConfig(String bindAddress, int port, String title, String description, boolean trustProxy,
                      List<AddressRange> trustedProxies, SignUpMode signUp) {
        this(bindAddress, port, title, description, trustProxy, trustedProxies, signUp, "");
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
                trustedProxies(properties, environment, trustProxy),
                signUp(properties, environment),
                Settings.value(properties, environment, "blog.site.url", "BLOG_SITE_URL", ""));
    }

    /**
     * Who may make an account, from blog.site.sign-up: open, verified or closed. Anything else is refused rather
     * than read as one of them, because the difference is who gets an account.
     */
    private static SignUpMode signUp(Map<?, ?> properties, Map<String, String> environment) {
        String value = Settings.value(properties, environment, "blog.site.sign-up", "BLOG_SITE_SIGN_UP",
                SignUpMode.OPEN.name());
        SignUpMode mode = SignUpMode.named(value);
        if (mode == null) {
            throw new IllegalArgumentException("Invalid configuration: blog.site.sign-up (or BLOG_SITE_SIGN_UP) "
                    + "is not open, verified or closed: \"" + value + "\"");
        }
        return mode;
    }

    /**
     * That a letter can say where the site is, which sign-up needs when it asks for an address. The link in a
     * letter is made of blog.site.url and never of the host a request names, because whoever sends a request
     * names its host. Says what is missing, as the person starting the site can set it right.
     */
    public void requireUrlForSignUp() {
        if (signUp == SignUpMode.VERIFIED && publicUrl.isEmpty()) {
            throw new IllegalArgumentException("网站设置 blog.site.sign-up（或 BLOG_SITE_SIGN_UP）为 verified 时，"
                    + "确认邮件里的链接要用网站的地址：请设置 blog.site.url（或 BLOG_SITE_URL），"
                    + "例如 https://blog.example.com。");
        }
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
