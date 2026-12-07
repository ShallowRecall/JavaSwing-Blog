package com.zyproject.site;

import org.junit.jupiter.api.Test;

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
    void urlNamesThisMachineWhenTheSiteListensEverywhere() {
        assertEquals("http://localhost:8080", new SiteConfig("0.0.0.0", 8080, "博客", "").url(8080));
        assertEquals("http://[::1]:8080", new SiteConfig("::1", 8080, "博客", "").url(8080));
        assertEquals("http://127.0.0.1:9000", new SiteConfig("127.0.0.1", 0, "博客", "").url(9000));
    }
}
