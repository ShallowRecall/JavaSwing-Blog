package com.zyproject.site;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.zyproject.SiteApplication;
import com.zyproject.TestDatabase;
import jakarta.mail.Message;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The site started the way a visitor meets it, through SiteApplication.main: it reads its settings, refuses to
 * start without what its letters need, and over the database of the tests it signs a reader in by letter.
 */
@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class SiteApplicationIT {
    private static final String WHERE = "https://blog.example.org";
    private static final String SENDER = "blog@example.org";
    private static final String SECRET = "a-password-for-an-account-that-only-exists-here";
    private static final String CONFIRM_BUTTON = "<button class=\"button\" type=\"submit\">确认邮箱并登录</button>";
    private static final Pattern LINK = Pattern.compile(Pattern.quote(WHERE + "/verify?token=") + "([A-Za-z0-9_-]{43})");
    /**
     * The ports the sites of these tests listen on, one for each test: a site started through main is stopped
     * only when the Java that runs it ends.
     */
    private static final int SMTP_PORT = 18149;
    private static final int VERIFIED_PORT = 18150;
    private static final int OPEN_PORT = 18151;
    private static final int CLOSED_PORT = 18152;

    /** What each property held before a test set it. */
    private final Map<String, String> before = new HashMap<>();
    private final PrintStream err = System.err;
    /** What the site says when it cannot start. */
    private final ByteArrayOutputStream said = new ByteArrayOutputStream();
    private final List<Thread> started = new ArrayList<>();

    @BeforeEach
    void keepWhatTheSiteSays() {
        System.setErr(new PrintStream(said, true, StandardCharsets.UTF_8));
    }

    @AfterEach
    void stopTheSitesAndPutTheSettingsBack() throws InterruptedException {
        for (Thread site : started) {
            site.interrupt();
        }
        for (Thread site : started) {
            site.join(10_000);
        }
        System.setErr(err);
        before.forEach((name, value) -> {
            if (value == null) {
                System.clearProperty(name);
            } else {
                System.setProperty(name, value);
            }
        });
    }

    @Test
    void aSiteThatConfirmsAddressesRefusesToStartUntilItsLettersCanBeSentAndNamed() throws Exception {
        database();
        set("blog.site.sign-up", "verified");

        startAndEnd();

        assertTrue(said().contains("无法启动网站"), said());
        assertTrue(said().contains("发信服务器 blog.mail.host"), said());
        assertTrue(said().contains("发件地址 blog.mail.from"), said());
        // The address of the site is asked for once the letters can be sent.
        assertFalse(said().contains("blog.site.url"), said());

        set("blog.mail.host", "127.0.0.1", "blog.mail.from", SENDER);
        said.reset();

        startAndEnd();

        assertTrue(said().contains("blog.site.url"), said());
        assertFalse(said().contains("blog.mail"), said());

        // What stands before the @ of an address may be a secret, which is not repeated.
        set("blog.site.url", "https://a-name:a-word@blog.example.org");
        said.reset();

        startAndEnd();

        assertTrue(said().contains("blog.site.url"), said());
        assertFalse(said().contains("a-name:a-word"), said());
    }

    @Test
    void theSiteAsItIsStartedSignsAReaderInByLetter() throws Exception {
        GreenMail mail = new GreenMail(new ServerSetup(SMTP_PORT, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));
        mail.start();
        try {
            database();
            set("blog.site.port", Integer.toString(VERIFIED_PORT), "blog.site.sign-up", "verified",
                    "blog.site.url", WHERE, "blog.mail.host", "127.0.0.1", "blog.mail.port", Integer.toString(SMTP_PORT),
                    "blog.mail.security", "none", "blog.mail.from", SENDER);
            String address = "http://127.0.0.1:" + VERIFIED_PORT;
            start(address);

            String reader = "started-" + System.nanoTime();
            Browser browser = new Browser().visits(address);
            assertEquals(200, browser.get("/register").statusCode());
            HttpResponse<String> made = browser.post("/register", "csrf", browser.formSecret(), "username", reader,
                    "password", SECRET, "confirm", SECRET, "email", reader + "@example.org");

            assertEquals(303, made.statusCode());
            assertEquals("/verify", made.headers().firstValue("Location").orElse(""));
            assertTrue(mail.waitForIncomingEmail(10_000, 1), "the letter never reached the mail server");
            MimeMessage letter = mail.getReceivedMessages()[0];
            assertEquals(reader + "@example.org", letter.getRecipients(Message.RecipientType.TO)[0].toString());
            Matcher link = LINK.matcher((String) letter.getContent());
            assertTrue(link.find(), "the letter links to the site where its settings say visitors reach it");
            String token = link.group(1);

            HttpResponse<String> page = browser.get("/verify?token=" + token);
            assertTrue(page.body().contains(CONFIRM_BUTTON), page.body());
            HttpResponse<String> confirmed = browser.post("/verify", "csrf", Browser.secretOf(page.body()), "token",
                    token);

            assertEquals(303, confirmed.statusCode());
            assertEquals("/", confirmed.headers().firstValue("Location").orElse(""));
            assertTrue(browser.body("/").contains("<span class=\"account__name\">" + reader + "</span>"));
            assertNotNull(TestDatabase.users().findByUsername(reader).orElseThrow().emailVerifiedAt());
        } finally {
            mail.stop();
        }
    }

    @Test
    void aSiteWhereAnybodyMaySignUpStartsWithoutAMailServerAndSignsAReaderInAtOnce() throws Exception {
        database();
        set("blog.site.port", Integer.toString(OPEN_PORT));
        String address = "http://127.0.0.1:" + OPEN_PORT;
        start(address);

        Browser browser = new Browser().visits(address);
        HttpResponse<String> form = browser.get("/register");
        assertEquals(200, form.statusCode());
        assertFalse(form.body().contains("name=\"email\""), form.body());
        String reader = "open-" + System.nanoTime();
        HttpResponse<String> made = browser.post("/register", "csrf", browser.formSecret(), "username", reader,
                "password", SECRET, "confirm", SECRET);

        assertEquals(303, made.statusCode());
        assertEquals("/", made.headers().firstValue("Location").orElse(""));
        assertTrue(browser.body("/").contains("<span class=\"account__name\">" + reader + "</span>"));
        assertNull(TestDatabase.users().findByUsername(reader).orElseThrow().email());
    }

    @Test
    void aSiteWhereNobodySignsUpStartsWithoutAMailServerAndOffersNoForm() throws Exception {
        database();
        set("blog.site.port", Integer.toString(CLOSED_PORT), "blog.site.sign-up", "closed");
        String address = "http://127.0.0.1:" + CLOSED_PORT;
        start(address);

        HttpResponse<String> page = new Browser().visits(address).get("/register");

        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("现在暂时不开放注册"), page.body());
        assertFalse(page.body().contains("action=\"/register\" method=\"post\""), page.body());
    }

    /** Sets the system properties in pairs of a name and a value, remembering what each held before. */
    private void set(String... pairs) {
        for (int i = 0; i < pairs.length; i += 2) {
            before.putIfAbsent(pairs[i], System.getProperty(pairs[i]));
            System.setProperty(pairs[i], pairs[i + 1]);
        }
    }

    /** Says which database the site is to use: the one the tests share. */
    private void database() {
        TestDatabase.databaseProperties().forEach((name, value) -> set(name, value));
    }

    /** What the site has said since the stream was last emptied. */
    private String said() {
        return said.toString(StandardCharsets.UTF_8);
    }

    /**
     * Starts the site on a thread of its own and returns what ended it, which is a failure while it cannot
     * start. A site that starts stays up until the test ends, when its thread is interrupted.
     */
    private void start(String address) throws Exception {
        AtomicReference<RuntimeException> ended = new AtomicReference<>();
        Thread site = new Thread(() -> {
            try {
                SiteApplication.main(new String[0]);
            } catch (RuntimeException failure) {
                ended.set(failure);
            }
        }, "the site under test");
        site.start();
        started.add(site);
        HttpClient client = HttpClient.newHttpClient();
        HttpResponse<String> home = null;
        for (long giveUp = System.nanoTime() + Duration.ofSeconds(30).toNanos();
             System.nanoTime() < giveUp && home == null && ended.get() == null; ) {
            try {
                HttpResponse<String> reply = client.send(HttpRequest.newBuilder(URI.create(address + "/")).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                if (reply.statusCode() == 200) {
                    home = reply;
                }
            } catch (IOException notListeningYet) {
                Thread.sleep(50);
            }
        }
        assertNull(ended.get(), () -> "the site could not start: " + said());
        assertNotNull(home, () -> "the site never answered: " + said());
    }

    /** Starts the site as one that cannot start, and waits for the failure that ends it. */
    private void startAndEnd() throws Exception {
        AtomicReference<RuntimeException> ended = new AtomicReference<>();
        CountDownLatch stopped = new CountDownLatch(1);
        Thread site = new Thread(() -> {
            try {
                SiteApplication.main(new String[0]);
            } catch (RuntimeException failure) {
                ended.set(failure);
            } finally {
                stopped.countDown();
            }
        }, "a site that cannot start");
        site.start();
        try {
            assertTrue(stopped.await(30, TimeUnit.SECONDS), () -> "the site did not refuse to start: " + said());
        } finally {
            site.interrupt();
            site.join(10_000);
        }
        assertNotNull(ended.get(), () -> "the site ended without saying why: " + said());
    }
}
