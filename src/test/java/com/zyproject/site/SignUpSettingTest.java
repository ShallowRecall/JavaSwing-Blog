package com.zyproject.site;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Who may sign up, and where the site is: the two settings a site that confirms addresses by letter needs. */
class SignUpSettingTest {
    private final Map<String, String> properties = new HashMap<>();
    private final Map<String, String> environment = new HashMap<>();

    @Test
    void anybodyMaySignUpUntilItIsSaidOtherwise() {
        assertEquals(SignUpMode.OPEN, SiteConfig.from(properties, environment).signUp());
        // The constructors that say nothing about it still work, for a site that sends no letters.
        assertEquals(SignUpMode.OPEN, new SiteConfig("127.0.0.1", 0, "博客", "").signUp());
        assertEquals(SignUpMode.OPEN, new SiteConfig("127.0.0.1", 0, "博客", "", true, List.of()).signUp());
        assertEquals("", new SiteConfig("127.0.0.1", 0, "博客", "", true, List.of(), SignUpMode.VERIFIED).publicUrl());
    }

    @Test
    void theModeComesFromItsPropertyAndThenFromItsVariableInAnyCase() {
        environment.put("BLOG_SITE_SIGN_UP", " Verified ");
        assertEquals(SignUpMode.VERIFIED, SiteConfig.from(properties, environment).signUp());

        properties.put("blog.site.sign-up", "closed");
        assertEquals(SignUpMode.CLOSED, SiteConfig.from(properties, environment).signUp());
    }

    @Test
    void aModeThatIsNoneOfThemIsRefusedNamingTheSetting() {
        properties.put("blog.site.sign-up", "verifed");

        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> SiteConfig.from(properties, environment));

        assertTrue(failure.getMessage().contains("blog.site.sign-up"), failure.getMessage());
        assertTrue(failure.getMessage().contains("BLOG_SITE_SIGN_UP"), failure.getMessage());
        assertTrue(failure.getMessage().contains("verifed"), failure.getMessage());
        assertTrue(failure.getMessage().contains("open"), failure.getMessage());
    }

    @Test
    void whereTheSiteIsComesFromItsPropertyAndThenFromItsVariable() {
        SiteConfig config = SiteConfig.from(Map.of("blog.site.url", " https://blog.example.org/ "),
                Map.of("BLOG_SITE_URL", "https://other.example.org"));

        assertEquals("https://blog.example.org", config.publicUrl());
        assertEquals("https://other.example.org",
                SiteConfig.from(Map.of(), Map.of("BLOG_SITE_URL", "https://other.example.org")).publicUrl());
        assertEquals("", SiteConfig.from(Map.of(), Map.of()).publicUrl());
    }

    @Test
    void anAddressThatIsNotWhereAVisitorReachesTheSiteIsRefused() {
        for (String notAnAddress : new String[]{"blog.example.org", "ftp://blog.example.org", "https://",
                "https://user:secret@blog.example.org", "https://blog.example.org/article/3",
                "https://blog.example.org?x=1", "https://blog.example.org#top", "https://blog example.org",
                "https://blog.example.org:70000", "https://"}) {
            IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                    () -> new SiteConfig("127.0.0.1", 0, "博客", "", false, List.of(), SignUpMode.VERIFIED,
                            notAnAddress), notAnAddress);

            assertTrue(failure.getMessage().contains("blog.site.url"), failure.getMessage());
            assertTrue(failure.getMessage().contains("BLOG_SITE_URL"), failure.getMessage());
        }
        // A name and a secret in a refused address are not repeated in what is said.
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> new SiteConfig("127.0.0.1", 0, "博客", "", false, List.of(), SignUpMode.VERIFIED,
                        "https://user:secret@blog.example.org"));

        assertTrue(!failure.getMessage().contains("secret"), failure.getMessage());
        assertTrue(!failure.getMessage().contains("user:"), failure.getMessage());
        assertTrue(failure.getMessage().contains("@blog.example.org"), failure.getMessage());

        assertEquals("http://127.0.0.1:18140", new SiteConfig("127.0.0.1", 0, "博客", "", false, List.of(),
                SignUpMode.VERIFIED, "http://127.0.0.1:18140").publicUrl());
        assertEquals("https://[::1]:8443", new SiteConfig("::1", 0, "博客", "", false, List.of(),
                SignUpMode.VERIFIED, "https://[::1]:8443/").publicUrl());
    }

    @Test
    void aSiteThatConfirmsAddressesByLetterHasToSayWhereItIs() {
        assertDoesNotThrow(new SiteConfig("127.0.0.1", 0, "博客", "", false, List.of())::requireUrlForSignUp);
        assertDoesNotThrow(new SiteConfig("127.0.0.1", 0, "博客", "", false, List.of(), SignUpMode.CLOSED)
                ::requireUrlForSignUp);

        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                new SiteConfig("127.0.0.1", 0, "博客", "", false, List.of(), SignUpMode.VERIFIED)
                        ::requireUrlForSignUp);

        assertTrue(failure.getMessage().contains("blog.site.sign-up"), failure.getMessage());
        assertTrue(failure.getMessage().contains("blog.site.url"), failure.getMessage());
        assertTrue(failure.getMessage().contains("BLOG_SITE_URL"), failure.getMessage());
        assertDoesNotThrow(new SiteConfig("127.0.0.1", 0, "博客", "", false, List.of(), SignUpMode.VERIFIED,
                "https://blog.example.org")::requireUrlForSignUp);
    }
}
