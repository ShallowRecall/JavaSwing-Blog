package com.zyproject.config;

import com.zyproject.domain.EmailAddress;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The server the site hands its letters to. Each value comes from its blog.mail.* system property, then its
 * BLOG_MAIL_* environment variable, and then the default. Nothing here is needed until sign-up asks for an
 * address, so an absent server is refused only where a letter is about to be sent; see {@link #requireForSignUp()}.
 */
public record MailConfig(String host, int port, String user, String password, String from, Security security) {
    public MailConfig {
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Invalid configuration: blog.mail.port (or BLOG_MAIL_PORT) must be "
                    + "between 1 and 65535: " + port);
        }
        host = host == null ? "" : host.strip();
        user = user == null ? "" : user.strip();
        password = password == null ? "" : password;
        from = from == null ? "" : from.strip();
    }

    /** How the way to the server is protected. Each kind has the port its servers usually listen on. */
    public enum Security {
        /** No protection at all, for a server that only this machine can reach. */
        NONE(25),
        /** The connection becomes TLS after the first greeting, and nothing is sent when the server cannot. */
        STARTTLS(587),
        /** The connection is TLS from its first byte. */
        SSL(465);

        private final int usualPort;

        Security(int usualPort) {
            this.usualPort = usualPort;
        }

        /** The port the servers of this kind usually listen on, for a configuration that names none. */
        public int usualPort() {
            return usualPort;
        }

        /** The kind of its name, in any case, or null for a name that is none of them. */
        static Security named(String name) {
            for (Security security : values()) {
                if (security.name().equalsIgnoreCase(name)) {
                    return security;
                }
            }
            return null;
        }
    }

    public static MailConfig fromSystemProperties() {
        return from(System.getProperties(), System.getenv());
    }

    static MailConfig from(Map<?, ?> properties, Map<String, String> environment) {
        String named = Settings.value(properties, environment, "blog.mail.security", "BLOG_MAIL_SECURITY",
                Security.STARTTLS.name());
        Security security = Security.named(named);
        if (security == null) {
            throw new IllegalArgumentException("Invalid configuration: blog.mail.security (or BLOG_MAIL_SECURITY) "
                    + "is not none, starttls or ssl: \"" + named + "\"");
        }
        return new MailConfig(
                Settings.value(properties, environment, "blog.mail.host", "BLOG_MAIL_HOST", ""),
                Settings.intValue(properties, environment, "blog.mail.port", "BLOG_MAIL_PORT", security.usualPort()),
                Settings.value(properties, environment, "blog.mail.user", "BLOG_MAIL_USER", ""),
                Settings.value(properties, environment, "blog.mail.password", "BLOG_MAIL_PASSWORD", ""),
                Settings.value(properties, environment, "blog.mail.from", "BLOG_MAIL_FROM", ""),
                security);
    }

    /**
     * That a letter can be handed to a server, which sign-up needs when it asks for an address: a server and
     * an address to send from. Says what is missing, as the person starting the site can set it right.
     */
    public void requireForSignUp() {
        if (host.isEmpty() || !EmailAddress.isAddress(from)) {
            List<String> missing = new ArrayList<>();
            if (host.isEmpty()) {
                missing.add("发信服务器 blog.mail.host（或 BLOG_MAIL_HOST）");
            }
            if (!EmailAddress.isAddress(from)) {
                missing.add(from.isEmpty() ? "发件地址 blog.mail.from（或 BLOG_MAIL_FROM）"
                        : "一个邮箱地址作为发件地址 blog.mail.from（或 BLOG_MAIL_FROM）：现在写的是“" + from + "”，"
                        + "要写成“名字@域名”的样子");
            }
            throw new IllegalArgumentException("网站设置 blog.site.sign-up（或 BLOG_SITE_SIGN_UP）为 verified 时，"
                    + "注册要发确认邮件，所以还需要：" + String.join("，以及", missing) + "。");
        }
    }

    /** The password stays out of what may be written to a log. */
    @Override
    public String toString() {
        return "MailConfig[host=" + host + ", port=" + port + ", user=" + user + ", from=" + from + ", security="
                + security + "]";
    }
}
