package com.zyproject.site;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SiteConfigTest {
    @Test
    void systemPropertyOverridesEnvironment() {
        SiteConfig config = SiteConfig.from(Map.of("blog.site.port", "9000", "blog.site.title", " 我的博客 "),
                Map.of("BLOG_SITE_PORT", "9090", "BLOG_SITE_TITLE", "环境里的名字"));

        assertEquals(9000, config.port());
        assertEquals("我的博客", config.title());
    }

    @Test
    void defaultsKeepTheSiteOnThisMachine() {
        SiteConfig config = SiteConfig.from(Map.of(), Map.of());

        assertEquals("127.0.0.1", config.bindAddress());
        assertEquals(8080, config.port());
        assertEquals("JavaSwing Blog", config.title());
    }

    @Test
    void portsOutsideTheRangeAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new SiteConfig("127.0.0.1", 65536, "博客", ""));
        assertThrows(IllegalArgumentException.class, () -> new SiteConfig(" ", 8080, "博客", ""));
    }

    @Test
    void aPortThatIsNotAWholeNumberNamesTheSetting() {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> SiteConfig.from(Map.of("blog.site.port", "abc"), Map.of()));

        assertTrue(failure.getMessage().contains("blog.site.port"));
        assertTrue(failure.getMessage().contains("BLOG_SITE_PORT"));
    }

    @Test
    void aProxyIsTrustedOnlyWhenThatIsAskedFor() {
        assertFalse(SiteConfig.from(Map.of(), Map.of()).trustProxy());
        assertTrue(SiteConfig.from(Map.of("blog.site.trust-proxy", " TRUE "), Map.of()).trustProxy());
        assertTrue(SiteConfig.from(Map.of(), Map.of("BLOG_SITE_TRUST_PROXY", "true")).trustProxy());
        assertFalse(SiteConfig.from(Map.of("blog.site.trust-proxy", "false"),
                Map.of("BLOG_SITE_TRUST_PROXY", "true")).trustProxy());
    }

    @Test
    void aTrustSettingThatIsNeitherTrueNorFalseNamesTheSetting() {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> SiteConfig.from(Map.of("blog.site.trust-proxy", "maybe"), Map.of()));

        assertTrue(failure.getMessage().contains("blog.site.trust-proxy"));
        assertTrue(failure.getMessage().contains("BLOG_SITE_TRUST_PROXY"));
    }

    @Test
    void trustedProxiesAreReadAsAListOfAddressesAndRanges() throws UnknownHostException {
        SiteConfig config = SiteConfig.from(Map.of("blog.site.trust-proxy", "true", "blog.site.trusted-proxies",
                " 203.0.113.0/24, 198.51.100.7,2001:db8::/32 "), Map.of());

        assertEquals(3, config.trustedProxies().size());
        assertTrue(config.trustedProxies().get(0).contains(InetAddress.getByName("203.0.113.9")));
        assertFalse(config.trustedProxies().get(0).contains(InetAddress.getByName("203.0.114.1")));
        assertTrue(config.trustedProxies().get(1).contains(InetAddress.getByName("198.51.100.7")));
        assertFalse(config.trustedProxies().get(1).contains(InetAddress.getByName("198.51.100.8")));
        assertTrue(config.trustedProxies().get(2).contains(InetAddress.getByName("2001:db8:198::5")));
        assertFalse(config.trustedProxies().get(2).contains(InetAddress.getByName("2001:db9::5")));
        // A range is of one IP version: 2001:db8::1 begins with the bytes of 32.1.13.184 and is not in its range.
        AddressRange ipv4 = AddressRange.parse("32.1.13.0/24");

        assertTrue(ipv4.contains(InetAddress.getByName("32.1.13.184")));
        assertFalse(ipv4.contains(InetAddress.getByName("2001:db8::1")));

        SiteConfig fromEnvironment = SiteConfig.from(Map.of("blog.site.trust-proxy", "true"),
                Map.of("BLOG_SITE_TRUSTED_PROXIES", "10.0.0.0/8"));

        assertTrue(fromEnvironment.trustedProxies().get(0).contains(InetAddress.getByName("10.1.2.3")));
        assertTrue(SiteConfig.from(Map.of("blog.site.trust-proxy", "true"), Map.of()).trustedProxies().isEmpty());
    }

    @Test
    void anEntryOfTheTrustedProxiesThatIsNotAnAddressOrARangeIsNamed() {
        for (String entry : List.of("cdn.example.com", "203.0.113.999", "1.2.3", "203.0.113.9/24", "203.0.113.0/33",
                "2001:db8::/129", "fe80::1%eth0", "[2001:db8::1]", "203.0.113.1:443")) {
            IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                    () -> SiteConfig.from(Map.of("blog.site.trust-proxy", "true", "blog.site.trusted-proxies", entry),
                            Map.of()), entry);

            assertTrue(failure.getMessage().contains("blog.site.trusted-proxies"), entry);
            assertTrue(failure.getMessage().contains("BLOG_SITE_TRUSTED_PROXIES"), entry);
            assertTrue(failure.getMessage().contains(entry), entry);
        }
        // One that is not an address is refused next to good ones too, here the empty one after the comma.
        IllegalArgumentException blank = assertThrows(IllegalArgumentException.class,
                () -> SiteConfig.from(Map.of("blog.site.trust-proxy", "true", "blog.site.trusted-proxies",
                        "203.0.113.0/24,"), Map.of()));

        assertTrue(blank.getMessage().contains("blog.site.trusted-proxies"));
        assertTrue(blank.getMessage().contains("\"\""));
    }

    @Test
    void trustedProxiesWithoutATrustedProxyAreRefusedNamingBothSettings() {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> SiteConfig.from(Map.of("blog.site.trusted-proxies", "203.0.113.0/24"),
                        Map.of("BLOG_SITE_TRUST_PROXY", "false")));

        assertTrue(failure.getMessage().contains("blog.site.trusted-proxies"));
        assertTrue(failure.getMessage().contains("BLOG_SITE_TRUSTED_PROXIES"));
        assertTrue(failure.getMessage().contains("blog.site.trust-proxy"));
        assertTrue(failure.getMessage().contains("BLOG_SITE_TRUST_PROXY"));
    }

    @Test
    void urlNamesThisMachineWhenTheSiteListensEverywhere() {
        assertEquals("http://localhost:8080", new SiteConfig("0.0.0.0", 8080, "博客", "").url(8080));
        assertEquals("http://[::1]:8080", new SiteConfig("::1", 8080, "博客", "").url(8080));
        assertEquals("http://127.0.0.1:9000", new SiteConfig("127.0.0.1", 0, "博客", "").url(9000));
    }
}
