package com.zyproject.site;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.zyproject.TestDatabase;
import com.zyproject.config.MailConfig;
import com.zyproject.jdbc.JdbcArticleRepository;
import com.zyproject.jdbc.JdbcCategoryRepository;
import com.zyproject.jdbc.JdbcCommentRepository;
import com.zyproject.jdbc.JdbcEmailVerificationRepository;
import com.zyproject.jdbc.JdbcLikeRepository;
import com.zyproject.jdbc.JdbcLimitRepository;
import com.zyproject.jdbc.JdbcReviewEventRepository;
import com.zyproject.jdbc.JdbcSessionRepository;
import com.zyproject.jdbc.JdbcTagRepository;
import com.zyproject.jdbc.JdbcUserRepository;
import com.zyproject.mail.SmtpMailSender;
import com.zyproject.security.Secrets;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.TaxonomyService;
import jakarta.mail.Message;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.sql.DataSource;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The sign-up that asks for an address from end to end, over the real repositories in MySQL and a mail server on
 * this machine: the form, the letter in the mailbox, the button that confirms the address, and the session it starts.
 */
@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class EmailVerificationIT {
    /** Where the mail server of the test listens, for the site alone. */
    private static final int SMTP_PORT = 18149;
    /**
     * Where the site is as its settings say: another name than the one the test reaches it by, as behind a proxy.
     * A letter may link to this alone.
     */
    private static final String WHERE = "https://blog.example.org";
    private static final String SENDER = "blog@example.org";
    private static final String CONFIRM_BUTTON = "<button class=\"button\" type=\"submit\">确认邮箱并登录</button>";
    private static final Pattern LINK = Pattern.compile(Pattern.quote(WHERE + "/verify?token=") + "([A-Za-z0-9_-]{43})");
    private static final SiteConfig CONFIG = new SiteConfig("127.0.0.1", 0, "博客", "简介", true, List.of(),
            SignUpMode.VERIFIED, WHERE);
    /** Tells the tests of this class apart by the address their visitor comes from; see start(). */
    private static final AtomicInteger VISITORS = new AtomicInteger();

    private final DataSource dataSource = TestDatabase.dataSource();
    private final JdbcUserRepository users = new JdbcUserRepository(dataSource);
    private final Browser browser = new Browser();
    private GreenMail mail;
    private SiteServer server;
    /** Where the visitor of this test comes from, as a proxy in front of the site would say. */
    private String visitorAddress;

    @BeforeEach
    void startTheMailServer() {
        visitorAddress = "203.0.113." + VISITORS.incrementAndGet();
        mail = new GreenMail(new ServerSetup(SMTP_PORT, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));
        mail.start();
    }

    @AfterEach
    void stopEverything() {
        if (server != null) {
            server.close();
        }
        mail.stop();
    }

    @Test
    void theLetterArrivesAndItsButtonSignsTheReaderIn() throws Exception {
        start();
        String reader = "letter-" + System.nanoTime();
        String address = reader + "@example.org";

        HttpResponse<String> made = signUp(reader, address);

        assertEquals(303, made.statusCode());
        assertEquals("/verify", made.headers().firstValue("Location").orElse(""));
        assertNull(users.findByUsername(reader).orElseThrow().emailVerifiedAt());
        // Still a stranger: the account waits for its letter.
        assertEquals(403, signIn(reader).statusCode());

        MimeMessage letter = theLetter();
        String token = tokenOf(letter);

        assertEquals(address, letter.getRecipients(Message.RecipientType.TO)[0].toString());
        assertEquals(SENDER, letter.getFrom()[0].toString());
        assertEquals("确认你在「博客」的邮箱", letter.getSubject());
        assertTrue(textOf(letter).contains("注册了账号 " + reader + "。"));
        assertEquals(Secrets.hash(token), theHashOf(reader), "the link is kept as its digest alone");

        HttpResponse<String> page = open(token);

        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains(CONFIRM_BUTTON), page.body());
        assertEquals(Secrets.hash(token), theHashOf(reader), "looking at the page used nothing up");

        // Started again in between, as a site is: the link lives in the database and is still good.
        restart();
        assertTrue(open(token).body().contains(CONFIRM_BUTTON));

        HttpResponse<String> confirmed = confirm(token);

        assertEquals(303, confirmed.statusCode());
        assertEquals("/", confirmed.headers().firstValue("Location").orElse(""));
        assertNotNull(users.findByUsername(reader).orElseThrow().emailVerifiedAt());
        assertEquals(0, tokensOf(reader), "the link was used up");
        assertTrue(browser.body("/").contains("<span class=\"account__name\">" + reader + "</span>"));

        assertEquals(400, confirm(token).statusCode());
    }

    @Test
    void anAddressThatHasAnAccountIsAnsweredAloneAndGetsNoSecondLetter() throws Exception {
        start();
        String address = "taken-" + System.nanoTime() + "@Example.org";

        HttpResponse<String> first = signUp("first-" + System.nanoTime(), address);
        HttpResponse<String> second = signUp("second-" + System.nanoTime(), address.toLowerCase(java.util.Locale.ROOT));

        assertEquals("/verify", first.headers().firstValue("Location").orElse(""));
        assertEquals("/verify", second.headers().firstValue("Location").orElse(""));
        // The table matches an address whatever its case, so the second account was never made.
        assertEquals(0, accountsNamedLike("second-%"));
        assertEquals(1, mail.getReceivedMessages().length);
    }

    @Test
    void aLetterAskedForAgainAfterARestartArrivesAndEndsTheOldLink() throws Exception {
        start();
        String reader = "again-" + System.nanoTime();
        String address = reader + "@example.org";
        signUp(reader, address);
        String first = tokenOf(theLetter());

        restart();
        HttpResponse<String> page = open(first);
        assertTrue(page.body().contains(CONFIRM_BUTTON), page.body());
        HttpResponse<String> asked = askAgain(address);

        assertEquals(303, asked.statusCode());
        String second = tokenOf(theLetter(2));
        assertNotEquals(first, second);
        assertTrue(open(first).body().contains("这个链接不对"));
        // The new letter's link took the old one's place, so that the account keeps one link.
        assertEquals(Secrets.hash(second), theHashOf(reader));

        assertEquals(303, confirm(second).statusCode());
        assertTrue(browser.body("/").contains("<span class=\"account__name\">" + reader + "</span>"));
    }

    @Test
    void aFormWithoutAnAddressMakesNoAccount() throws Exception {
        start();
        int before = accounts();

        assertEquals(200, browser.get("/register").statusCode());
        HttpResponse<String> sent = browser.post("/register", "csrf", browser.formSecret(),
                "username", "no-address-" + System.nanoTime(), "password", TestDatabase.PASSWORD,
                "confirm", TestDatabase.PASSWORD);

        assertEquals(400, sent.statusCode());
        assertTrue(sent.body().contains("请填写邮箱地址"), sent.body());
        assertEquals(before, accounts());
        assertEquals(0, mail.getReceivedMessages().length);
    }

    /** Starts the site over every real repository, handing its letters to the mail server of the test. */
    private void start() throws IOException {
        SmtpMailSender mailer = new SmtpMailSender(
                new MailConfig("127.0.0.1", SMTP_PORT, "", "", SENDER, MailConfig.Security.NONE));
        server = SiteServer.start(CONFIG, 2, Duration.ofSeconds(5), SiteWiring.handler(CONFIG,
                new ArticleService(new JdbcArticleRepository(dataSource)),
                new CommentService(new JdbcCommentRepository(dataSource)),
                new LikeService(new JdbcLikeRepository(dataSource)),
                new TaxonomyService(new JdbcCategoryRepository(dataSource), new JdbcTagRepository(dataSource)),
                new JdbcReviewEventRepository(dataSource), users, new JdbcSessionRepository(dataSource),
                new JdbcLimitRepository(dataSource), Instant::now, new JdbcEmailVerificationRepository(dataSource),
                mailer));
        browser.visits(server);
        // The counts of the site are kept in the database, which every test of this kind shares, and all of
        // them would come from one address and use up what it may do in an hour. So the visitor of each test
        // comes from an address of its own, the way a proxy in front of the site tells it.
        browser.forwardedFor = visitorAddress;
    }

    private void restart() throws IOException {
        server.close();
        start();
    }

    /** The one letter that reached the mail server. */
    private MimeMessage theLetter() throws Exception {
        return theLetter(1);
    }

    private MimeMessage theLetter(int count) throws Exception {
        assertTrue(mail.waitForIncomingEmail(10_000, count), "the letters never reached the mail server");
        assertEquals(count, mail.getReceivedMessages().length);
        return mail.getReceivedMessages()[count - 1];
    }

    private HttpResponse<String> signUp(String username, String address) throws Exception {
        assertEquals(200, browser.get("/register").statusCode());
        return browser.post("/register", "csrf", browser.formSecret(), "username", username,
                "password", TestDatabase.PASSWORD, "confirm", TestDatabase.PASSWORD, "email", address);
    }

    private HttpResponse<String> signIn(String username) throws Exception {
        assertEquals(200, browser.get("/login").statusCode());
        return browser.post("/login", "csrf", browser.formSecret(), "username", username,
                "password", TestDatabase.PASSWORD, "back", "/");
    }

    private HttpResponse<String> askAgain(String address) throws Exception {
        assertEquals(200, browser.get("/verify").statusCode());
        return browser.post("/verify", "csrf", browser.formSecret(), "email", address);
    }

    /** Opens the link of a letter the way a proxy in front of the site passes it on to the port the site hears. */
    private HttpResponse<String> open(String token) throws Exception {
        return browser.get("/verify?token=" + token);
    }

    private HttpResponse<String> confirm(String token) throws Exception {
        HttpResponse<String> page = open(token);
        return browser.post("/verify", "csrf", Browser.secretOf(page.body()), "token", token);
    }

    /** The words of the letter as the mail program of a reader shows them. */
    private static String textOf(MimeMessage letter) throws Exception {
        assertEquals("text/plain; charset=UTF-8", letter.getContentType());
        return (String) letter.getContent();
    }

    private static String tokenOf(MimeMessage letter) throws Exception {
        Matcher link = LINK.matcher(textOf(letter));
        assertTrue(link.find(), textOf(letter));
        return link.group(1);
    }

    /** How many links are kept for the account; the table is shared with other tests, so only its own count. */
    private int tokensOf(String username) throws SQLException {
        return count("select count(*) from email_tokens t join users u on u.id=t.user_id where u.username=?", username);
    }

    /** The hash of the link the account keeps, of which it has one at most. */
    private String theHashOf(String username) throws SQLException {
        assertEquals(1, tokensOf(username), "an account keeps one link at most");
        return value("select t.token_hash from email_tokens t join users u on u.id=t.user_id where u.username=?", username);
    }

    private int accounts() throws SQLException {
        return count("select count(*) from users");
    }

    private int accountsNamedLike(String pattern) throws SQLException {
        return count("select count(*) from users where username like ?", pattern);
    }

    private static int count(String sql, String... argument) throws SQLException {
        try (Connection connection = TestDatabase.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < argument.length; i++) {
                statement.setString(i + 1, argument[i]);
            }
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static String value(String sql, String argument) throws SQLException {
        try (Connection connection = TestDatabase.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, argument);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }
}
