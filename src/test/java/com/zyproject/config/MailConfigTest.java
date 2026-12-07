package com.zyproject.config;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MailConfigTest {
    private final Map<String, String> properties = new HashMap<>();
    private final Map<String, String> environment = new HashMap<>();

    @Test
    void nothingIsNeededAndTheUsualServerIsGuessed() {
        MailConfig mail = MailConfig.from(properties, environment);

        assertEquals("", mail.host());
        assertEquals(587, mail.port());
        assertEquals("", mail.user());
        assertEquals("", mail.password());
        assertEquals("", mail.from());
        assertEquals(MailConfig.Security.STARTTLS, mail.security());
    }

    @Test
    void eachValueComesFromItsPropertyAndThenFromItsVariable() {
        environment.put("BLOG_MAIL_HOST", "mail.example.com");
        environment.put("BLOG_MAIL_PASSWORD", "from-the-environment");
        MailConfig fromEnvironment = MailConfig.from(properties, environment);

        assertEquals("mail.example.com", fromEnvironment.host());
        assertEquals("from-the-environment", fromEnvironment.password());

        properties.put("blog.mail.host", "smtp.example.org");
        properties.put("blog.mail.port", "2525");
        properties.put("blog.mail.user", "mailer");
        properties.put("blog.mail.password", "a-secret");
        properties.put("blog.mail.from", "blog@example.org");
        MailConfig fromProperties = MailConfig.from(properties, environment);

        assertEquals("smtp.example.org", fromProperties.host());
        assertEquals(2525, fromProperties.port());
        assertEquals("mailer", fromProperties.user());
        assertEquals("a-secret", fromProperties.password());
        assertEquals("blog@example.org", fromProperties.from());
    }

    @Test
    void thePortFollowsTheKindOfProtectionUnlessOneIsNamed() {
        properties.put("blog.mail.security", "SSL");
        assertEquals(465, MailConfig.from(properties, environment).port());
        assertEquals(MailConfig.Security.SSL, MailConfig.from(properties, environment).security());

        properties.put("blog.mail.security", "none");
        assertEquals(25, MailConfig.from(properties, environment).port());

        properties.put("blog.mail.security", "StartTLS");
        properties.put("blog.mail.port", "5870");
        MailConfig named = MailConfig.from(properties, environment);

        assertEquals(MailConfig.Security.STARTTLS, named.security());
        assertEquals(5870, named.port());
    }

    @Test
    void mistakesAreNamed() {
        properties.put("blog.mail.security", "tls");
        IllegalArgumentException kind = assertThrows(IllegalArgumentException.class,
                () -> MailConfig.from(properties, environment));

        assertTrue(kind.getMessage().contains("blog.mail.security (or BLOG_MAIL_SECURITY)"), kind.getMessage());
        assertTrue(kind.getMessage().contains("\"tls\""), kind.getMessage());

        properties.put("blog.mail.security", "starttls");
        properties.put("blog.mail.port", "70000");
        IllegalArgumentException port = assertThrows(IllegalArgumentException.class,
                () -> MailConfig.from(properties, environment));

        assertTrue(port.getMessage().contains("blog.mail.port (or BLOG_MAIL_PORT)"), port.getMessage());
    }

    @Test
    void signUpIsToldWhatIsMissingForItsLetters() {
        MailConfig empty = MailConfig.from(properties, environment);

        IllegalArgumentException nothing = assertThrows(IllegalArgumentException.class, empty::requireForSignUp);
        assertTrue(nothing.getMessage().contains("blog.mail.host"), nothing.getMessage());
        assertTrue(nothing.getMessage().contains("BLOG_MAIL_HOST"), nothing.getMessage());
        assertTrue(nothing.getMessage().contains("blog.mail.from"), nothing.getMessage());
        assertTrue(nothing.getMessage().contains("blog.site.sign-up"), nothing.getMessage());

        for (String notAnAddress : new String[]{"", "noreply", "@example.org", "a@", "a b@example.org",
                "a@example", "a b@example.org\r\nBcc: x@y.org", "博客 <blog@example.org>", "a@b@c.org"}) {
            MailConfig noSender = new MailConfig("smtp.example.org", 587, "", "", notAnAddress,
                    MailConfig.Security.STARTTLS);
            IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                    noSender::requireForSignUp, notAnAddress);
            assertTrue(refused.getMessage().contains("blog.mail.from"), refused.getMessage());
            assertFalse(refused.getMessage().contains("blog.mail.host"), refused.getMessage());
        }
        // Each is named on its own, so that the one that is missing is set and nothing else is looked for.
        MailConfig noServer = new MailConfig("", 587, "", "", "blog@example.org", MailConfig.Security.STARTTLS);
        assertTrue(assertThrows(IllegalArgumentException.class, noServer::requireForSignUp).getMessage()
                .contains("blog.mail.host"));
        assertFalse(assertThrows(IllegalArgumentException.class, noServer::requireForSignUp).getMessage()
                .contains("blog.mail.from"));

        MailConfig whole = new MailConfig("smtp.example.org", 587, "mailer", "a-secret", "blog@example.org",
                MailConfig.Security.STARTTLS);
        whole.requireForSignUp();
    }

    @Test
    void thePasswordStaysOutOfWhatMayBeWrittenToALog() {
        MailConfig mail = new MailConfig("smtp.example.org", 587, "mailer", "a-secret", "blog@example.org",
                MailConfig.Security.STARTTLS);

        assertFalse(mail.toString().contains("a-secret"), mail.toString());
        assertTrue(mail.toString().contains("smtp.example.org"), mail.toString());
    }
}
