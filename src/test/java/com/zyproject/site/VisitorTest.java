package com.zyproject.site;

import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.TaxonomyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a visitor with an account does, as a browser does it: a real server on a free port, over in-memory
 * repositories, with a clock the tests turn.
 */
class VisitorTest {
    /** The password of the accounts this test makes up; nothing anywhere lets anybody in with it. */
    private static final String SECRET = "a-password-for-an-account-that-only-exists-here";
    private static final String SIGN_IN = "class=\"account__in\" href=\"/login\">登录</a>";

    private final SiteFakes.Articles articles = new SiteFakes.Articles();
    private final SiteFakes.Comments comments = new SiteFakes.Comments();
    private final SiteFakes.Likes likes = new SiteFakes.Likes();
    private final SiteFakes.Users users = new SiteFakes.Users();
    private final SiteFakes.Sessions sessions = new SiteFakes.Sessions();
    private final SiteFakes.Limits limits = new SiteFakes.Limits();
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-07T08:00:00Z"));
    private final Browser browser = new Browser();
    private SiteServer server;

    @BeforeEach
    void start() throws IOException {
        visit(start(false, Duration.ofSeconds(5)));
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private SiteServer start(boolean trustProxy, Duration bodyTimeout) throws IOException {
        return start(trustProxy, List.of(), bodyTimeout);
    }

    private SiteServer start(boolean trustProxy, List<AddressRange> trustedProxies, Duration bodyTimeout)
            throws IOException {
        SiteConfig config = new SiteConfig("127.0.0.1", 0, "测试博客", "一句话简介", trustProxy, trustedProxies);
        return SiteServer.start(config, 2, bodyTimeout, SiteWiring.handler(config, new ArticleService(articles),
                new CommentService(comments), new LikeService(likes), new TaxonomyService(List::of, List::of),
                new SiteFakes.ReviewEvents(), users, sessions, limits, now::get));
    }

    private void visit(SiteServer started) {
        server = started;
        browser.visits(server);
    }

    @Test
    void signingUpMakesAReaderWhoIsSignedInOnEveryPageAfterwards() throws Exception {
        HttpResponse<String> page = browser.get("/register");

        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("action=\"/register\" method=\"post\""));
        assertTrue(page.body().contains("autocomplete=\"new-password\""));
        assertTrue(page.body().contains(SIGN_IN));
        String secret = page.headers().firstValue("Set-Cookie").orElse("");
        assertTrue(secret.startsWith("blog_form="), secret);
        assertTrue(secret.contains("; Path=/; Max-Age=86400; HttpOnly; SameSite=Lax"), secret);
        assertFalse(secret.contains("Secure"), secret);

        HttpResponse<String> made = browser.signUp(" reader.一 ", SECRET, SECRET);

        assertEquals(303, made.statusCode());
        assertEquals("/", made.headers().firstValue("Location").orElse(""));
        String cookie = made.headers().firstValue("Set-Cookie").orElse("");
        assertTrue(cookie.startsWith("blog_session="), cookie);
        assertTrue(cookie.contains("; Path=/; Max-Age=604800; HttpOnly; SameSite=Lax"), cookie);
        assertFalse(cookie.contains("Secure"), cookie);
        User reader = users.findByUsername("reader.一").orElseThrow();
        assertEquals(Role.READER, reader.roles().iterator().next());
        assertTrue(reader.enabled());

        String home = browser.body("/");

        assertTrue(home.contains("<span class=\"account__name\">reader.一</span>"));
        assertTrue(home.contains("action=\"/logout\" method=\"post\""));
        assertFalse(home.contains(SIGN_IN));
        // A visitor who is signed in has no business on either of these pages.
        assertEquals("/", browser.get("/login").headers().firstValue("Location").orElse(""));
        assertEquals("/", browser.get("/register").headers().firstValue("Location").orElse(""));
    }

    @Test
    void aFormThatDoesNotRepeatTheSecretOfItsPageIsRefused() throws Exception {
        HttpResponse<String> stranger = browser.postWithoutCookies("/register", "username", "reader", "password",
                SECRET, "confirm", SECRET);

        assertEquals(403, stranger.statusCode());
        assertTrue(stranger.body().contains("页面已过期"));

        assertEquals(200, browser.get("/register").statusCode());

        HttpResponse<String> forged = browser.post("/register", "csrf", Tokens.fresh(), "username", "reader",
                "password", SECRET, "confirm", SECRET);

        assertEquals(403, forged.statusCode());
        assertTrue(forged.body().contains("页面已过期"));
        assertTrue(users.rows.isEmpty());
    }

    @Test
    void aSignUpThatCannotWorkComesBackWithWhatIsWrongAndKeepsTheName() throws Exception {
        HttpResponse<String> mismatch = browser.signUp("reader", SECRET, SECRET + "x");
        HttpResponse<String> name = browser.signUp("<b>", SECRET, SECRET);
        HttpResponse<String> password = browser.signUp("reader", "short", "short");

        assertEquals(400, mismatch.statusCode());
        assertTrue(mismatch.body().contains("role=\"alert\">两次输入的密码不一致。"));
        assertTrue(mismatch.body().contains("id=\"username\" name=\"username\" type=\"text\" value=\"reader\""));
        assertFalse(mismatch.body().contains(SECRET));
        assertTrue(name.body().contains("role=\"alert\">用户名要用 2 到 32 个字"));
        assertTrue(password.body().contains("role=\"alert\">密码至少 8 位"));
        assertTrue(users.rows.isEmpty());

        assertEquals(303, browser.signUp("reader", SECRET, SECRET).statusCode());

        HttpResponse<String> taken = browser.signUp("reader", SECRET, SECRET);

        assertEquals(400, taken.statusCode());
        assertTrue(taken.body().contains("role=\"alert\">这个用户名已经被用了"));
        assertEquals(1, users.rows.size());
    }

    @Test
    void signingUpTooOftenFromOneAddressIsRefusedUntilTheHourHasPassed() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertEquals(303, browser.signUp("reader" + i, SECRET, SECRET).statusCode());
        }

        HttpResponse<String> sixth = browser.signUp("reader5", SECRET, SECRET);

        assertEquals(429, sixth.statusCode());
        assertTrue(sixth.body().contains("role=\"alert\">注册得太频繁了，请 1 小时后再试。"));
        assertTrue(users.rows.containsKey("reader4"));
        assertFalse(users.rows.containsKey("reader5"));
        now.set(now.get().plus(Duration.ofHours(1)).plusSeconds(1));

        assertEquals(303, browser.signUp("reader5", SECRET, SECRET).statusCode());
    }

    @Test
    void aRestartKeepsWhoIsSignedInAndHowOftenAnAddressHasSignedUp() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertEquals(303, browser.signUp("reader" + i, SECRET, SECRET).statusCode());
        }
        String token = browser.session();
        assertEquals(429, browser.signUp("reader5", SECRET, SECRET).statusCode());

        server.close();
        visit(start(false, Duration.ofSeconds(5)));
        browser.session(token);

        assertTrue(browser.body("/").contains("<span class=\"account__name\">reader4</span>"));
        assertEquals(429, browser.signUp("reader6", SECRET, SECRET).statusCode());
        assertFalse(users.rows.containsKey("reader6"));
    }

    @Test
    void signingInNeedsTheRightPasswordAndGoesBackWhereTheVisitorWasGoing() throws Exception {
        assertEquals(303, browser.signUp("reader", SECRET, SECRET).statusCode());
        browser.session(null);
        assertEquals(403, browser.post("/login", "username", "reader", "password", SECRET).statusCode());

        HttpResponse<String> wrong = browser.post("/login", "csrf", browser.formSecret(), "back", "/article/5",
                "username", "reader", "password", "not-it");

        assertEquals(401, wrong.statusCode());
        assertTrue(wrong.body().contains("role=\"alert\">用户名或密码不对。"));
        assertNull(browser.session());

        HttpResponse<String> right = browser.post("/login", "csrf", browser.formSecret(), "back",
                "/article/5#comments", "username", " reader ", "password", SECRET);

        assertEquals(303, right.statusCode());
        assertEquals("/article/5#comments", right.headers().firstValue("Location").orElse(""));
        assertTrue(browser.body("/").contains("<span class=\"account__name\">reader</span>"));
        // The session of an account that has been stopped since opens no page.
        users.setEnabled("reader", false);
        assertFalse(browser.body("/").contains("account__name"));
    }

    @Test
    void afterSigningInNobodyIsSentAnywhereButAPageOfThisSite() throws Exception {
        assertEquals(303, browser.signUp("reader", SECRET, SECRET).statusCode());
        assertEquals("/", browser.get("/login?back=%2F%2Fevil.example").headers().firstValue("Location").orElse(""));
        browser.session(null);
        List<String> elsewhere = List.of("//evil.example", "/\\evil.example", "https://evil.example",
                "/article/5\r\nSet-Cookie: blog_session=stolen", "");
        for (String unsafe : elsewhere) {
            assertTrue(browser.body("/login?back=" + Html.query(unsafe)).contains("name=\"back\" value=\"/\""),
                    unsafe);
        }

        HttpResponse<String> in = browser.post("/login", "csrf", browser.formSecret(), "back", elsewhere.get(0),
                "username", "reader", "password", SECRET);

        assertEquals("/", in.headers().firstValue("Location").orElse(""));
    }

    @Test
    void tooManyTriesForOneNameAreRefusedHoweverGoodTheNextPasswordIs() throws Exception {
        assertEquals(303, browser.signUp("reader", SECRET, SECRET).statusCode());
        browser.session(null);
        for (int i = 0; i < 10; i++) {
            assertEquals(401, browser.post("/login", "csrf", browser.formSecret(), "username", "READER", "password",
                    "wrong").statusCode());
        }

        HttpResponse<String> rightButTooLate = browser.post("/login", "csrf", browser.formSecret(), "username",
                "reader", "password", SECRET);

        // Refused before the password is checked, so that guesses arriving together cannot slip past the count.
        assertEquals(429, rightButTooLate.statusCode());
        assertTrue(rightButTooLate.body().contains("role=\"alert\">尝试的次数太多了，请 15 分钟后再试。"));
        assertNull(browser.session());
        now.set(now.get().plus(Duration.ofMinutes(15)).plusSeconds(1));

        assertEquals(303, browser.post("/login", "csrf", browser.formSecret(), "username", "reader", "password",
                SECRET).statusCode());
    }

    @Test
    void signingOutEndsTheSessionAndTakesItsCookie() throws Exception {
        assertEquals(303, browser.signUp("reader", SECRET, SECRET).statusCode());
        String token = browser.session();
        String csrf = Browser.secretOf(browser.body("/"));

        assertEquals(403, browser.post("/logout").statusCode());
        assertEquals(403, browser.post("/logout", "csrf", Tokens.fresh()).statusCode());
        assertTrue(browser.body("/").contains("account__name\">reader"));

        HttpResponse<String> out = browser.post("/logout", "csrf", csrf);

        assertEquals(303, out.statusCode());
        assertEquals("/", out.headers().firstValue("Location").orElse(""));
        String cleared = out.headers().firstValue("Set-Cookie").orElse("");
        assertTrue(cleared.startsWith("blog_session=;"), cleared);
        assertTrue(cleared.contains("Max-Age=0"), cleared);
        // A copy of the cookie that was taken away is worth nothing any more.
        assertTrue(browser.body("/").contains(SIGN_IN));
        browser.session(token);
        assertTrue(browser.body("/").contains(SIGN_IN));
    }

    @Test
    void aSessionEndsWhenItRunsOutOrWhenItsAccountIsStopped() throws Exception {
        assertEquals(303, browser.signUp("reader", SECRET, SECRET).statusCode());
        String first = browser.session();
        now.set(now.get().plus(Duration.ofDays(8)));
        assertTrue(browser.body("/").contains(SIGN_IN));

        assertEquals(303, browser.post("/login", "csrf", browser.formSecret(), "username", "reader", "password",
                SECRET).statusCode());
        String second = browser.session();
        assertNotEquals(first, second);
        users.setEnabled("reader", false);
        assertTrue(browser.body("/").contains(SIGN_IN));
        // Once it has been dropped it stays dropped, even if the account is allowed back in.
        users.setEnabled("reader", true);
        browser.session(second);
        assertTrue(browser.body("/").contains(SIGN_IN));
    }

    @Test
    void aCommentNeedsAnAccountTheSecretOfItsSessionAPublishedArticleAndSomePatience() throws Exception {
        long id = articles.add(ArticleStatus.PUBLISHED, "标题", "内容", null, Instant.EPOCH);
        HttpResponse<String> anonymous = browser.post("/article/" + id + "/comments", "content", "写得不错");

        assertEquals(303, anonymous.statusCode());
        assertEquals("/login?back=%2Farticle%2F" + id, anonymous.headers().firstValue("Location").orElse(""));
        assertTrue(browser.body("/article/" + id).contains("登录后可以评论。<a href=\"/login?back=%2Farticle%2F" + id
                + "\">登录</a>"));

        assertEquals(303, browser.signUp("reader", SECRET, SECRET).statusCode());
        String page = browser.body("/article/" + id);
        String csrf = Browser.secretOf(page);
        assertTrue(page.contains("以 <strong>reader</strong> 的身份发表"));

        HttpResponse<String> forged = browser.post("/article/" + id + "/comments", "csrf", Tokens.fresh(), "content",
                "冒名");

        assertEquals(403, forged.statusCode());
        assertTrue(comments.findByArticleId(id).isEmpty());

        HttpResponse<String> blank = browser.post("/article/" + id + "/comments", "csrf", csrf, "content", " 　");

        assertEquals(400, blank.statusCode());
        assertTrue(blank.body().contains("role=\"alert\">评论不能是空的。"));
        String tooLong = "字".repeat(2001);
        HttpResponse<String> endless = browser.post("/article/" + id + "/comments", "csrf", csrf, "content",
                tooLong);
        assertEquals(400, endless.statusCode());
        assertTrue(endless.body().contains("role=\"alert\">评论最多 2000 个字，现在是 2001 个。"));
        assertTrue(endless.body().contains(" aria-describedby=\"comment-problem\">" + tooLong + "</textarea>"));
        long draft = articles.add(ArticleStatus.DRAFT, "草稿", "内容", null, Instant.EPOCH);
        assertEquals(404, browser.post("/article/" + draft + "/comments", "csrf", csrf, "content", "写给草稿")
                .statusCode());

        HttpResponse<String> sent = browser.post("/article/" + id + "/comments", "csrf", csrf, "content",
                "  写得不错 <b>  ");

        assertEquals(303, sent.statusCode());
        assertEquals("/article/" + id + "#comments", sent.headers().firstValue("Location").orElse(""));
        String shown = browser.body("/article/" + id);
        assertTrue(shown.contains("<p class=\"comment__content\">写得不错 &lt;b&gt;</p>"));
        assertTrue(shown.contains("评论<span class=\"comments__count\">1</span>"));

        HttpResponse<String> again = browser.post("/article/" + id + "/comments", "csrf", csrf, "content",
                "紧接着又一条");

        assertEquals(429, again.statusCode());
        assertTrue(again.body().contains("role=\"alert\">发表得太快了，请稍等一下再试。"));
        assertEquals(1, comments.findByArticleId(id).size());
        now.set(now.get().plusSeconds(11));

        assertEquals(303, browser.post("/article/" + id + "/comments", "csrf", csrf, "content", "紧接着又一条")
                .statusCode());
    }

    @Test
    void likingIsSomethingASignedInReaderAddsAndTakesBack() throws Exception {
        long id = articles.add(ArticleStatus.PUBLISHED, "标题", "内容", null, Instant.EPOCH);
        likes.counts.put(id, 2L);

        String out = browser.body("/article/" + id);
        assertTrue(out.contains("<p class=\"likes\">"));
        assertTrue(out.contains("<span>2 人喜欢</span>"));
        assertEquals(303, browser.post("/article/" + id + "/like").statusCode());

        assertEquals(303, browser.signUp("reader", SECRET, SECRET).statusCode());
        String before = browser.body("/article/" + id);
        assertTrue(before.contains("aria-pressed=\"false\"><svg"));
        assertTrue(before.contains("<span>喜欢</span>"));
        assertEquals(403, browser.post("/article/" + id + "/like", "csrf", "not-the-secret").statusCode());

        HttpResponse<String> liked = browser.post("/article/" + id + "/like", "csrf", Browser.secretOf(before));

        assertEquals(303, liked.statusCode());
        assertEquals("/article/" + id, liked.headers().firstValue("Location").orElse(""));
        String after = browser.body("/article/" + id);
        assertTrue(after.contains("aria-pressed=\"true\"><svg"));
        assertTrue(after.contains("<span>已喜欢</span>"));
        assertTrue(after.contains("<span>3 人喜欢</span>"));

        assertEquals(303, browser.post("/article/" + id + "/like", "csrf", Browser.secretOf(after)).statusCode());

        String back = browser.body("/article/" + id);
        assertTrue(back.contains("aria-pressed=\"false\"><svg"));
        assertTrue(back.contains("<span>2 人喜欢</span>"));
    }

    @Test
    void aPostToAnywhereElseIsNotAllowedAndAFormMustBeReadable() throws Exception {
        HttpResponse<String> elsewhere = browser.post("/", "username", "reader", "password", SECRET);

        assertEquals(405, elsewhere.statusCode());
        assertEquals("GET, HEAD", elsewhere.headers().firstValue("Allow").orElse(""));

        HttpResponse<String> plain = browser.raw("/register", "text/plain", "username=reader");

        assertEquals(415, plain.statusCode());
        assertTrue(plain.body().contains("只接受表单"));

        HttpResponse<String> mangled = browser.raw("/register", "application/x-www-form-urlencoded",
                "username=rea%2der&password=%zz");

        assertEquals(400, mangled.statusCode());
        assertTrue(mangled.body().contains("表单没有读出来"));
        assertTrue(users.rows.isEmpty());
    }

    @Test
    @Timeout(20)
    void aBodyThatIsNotReadToTheEndNeverKeepsAWorker() throws Exception {
        server.close();
        visit(start(false, Duration.ofSeconds(1)));
        articles.add(ArticleStatus.PUBLISHED, "标题", "内容", null, Instant.EPOCH);
        // One such connection for each worker of this server, and then one more: too long, chunked, and half sent.
        List<Socket> idle = new ArrayList<>();
        for (String head : List.of(
                "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: 70000\r\n\r\n",
                "Content-Type: application/x-www-form-urlencoded\r\nTransfer-Encoding: chunked\r\n\r\n",
                "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: 40\r\n\r\ncsrf=half-way")) {
            Socket socket = new Socket(InetAddress.getLoopbackAddress(), server.port());
            socket.setSoTimeout(5_000);
            socket.getOutputStream().write(("POST /login HTTP/1.1\r\nHost: blog\r\n" + head)
                    .getBytes(StandardCharsets.ISO_8859_1));
            socket.getOutputStream().flush();
            idle.add(socket);
        }

        try {
            for (Socket socket : idle) {
                assertTrue(closed(socket), "the server closed the connection");
            }

            HttpResponse<String> reply = browser.get("/");

            assertEquals(200, reply.statusCode());
            assertTrue(reply.body().contains("标题"));
        } finally {
            for (Socket socket : idle) {
                socket.close();
            }
        }
    }

    @Test
    void onlyATrustedProxyIsBelievedAboutTheVisitorAndAboutTheLineTheyCameOver() throws Exception {
        browser.overHttps = true;

        assertFalse(browser.get("/register").headers().firstValue("Set-Cookie").orElse("").contains("Secure"));

        server.close();
        visit(start(true, Duration.ofSeconds(5)));

        assertTrue(browser.get("/register").headers().firstValue("Set-Cookie").orElse("").endsWith("; Secure"));
        String made = browser.signUp("reader", SECRET, SECRET).headers().firstValue("Set-Cookie").orElse("");
        assertTrue(made.contains("; Secure"), made);
        browser.forwardedFor = "203.0.113.9";
        for (int i = 1; i <= 5; i++) {
            assertEquals(303, browser.signUp("reader" + i, SECRET, SECRET).statusCode());
        }

        HttpResponse<String> sixth = browser.signUp("reader6", SECRET, SECRET);

        // The count of sign-ups is kept for the address the proxy names, so another one starts afresh.
        assertEquals(429, sixth.statusCode());
        // A proxy adds the address it saw to whatever the visitor claimed, and only that last one counts.
        browser.forwardedFor = "192.0.2.1, 203.0.113.9";

        assertEquals(429, browser.signUp("reader6", SECRET, SECRET).statusCode());
        browser.forwardedFor = "198.51.100.7";

        assertEquals(303, browser.signUp("reader6", SECRET, SECRET).statusCode());
    }

    @Test
    void theVisitorIsTheNearestAddressThatIsNotOneOfTheTrustedProxies() throws Exception {
        // Without a trusted proxy the header is never read, so everybody is the address the server sees itself.
        for (int i = 0; i < 5; i++) {
            browser.forwardedFor = "198.51.100." + i;
            assertEquals(303, browser.signUp("stranger" + i, SECRET, SECRET).statusCode());
        }
        browser.forwardedFor = "198.51.100.99";

        assertEquals(429, browser.signUp("stranger5", SECRET, SECRET).statusCode());
        server.close();
        // The ranges of a CDN in front of the proxy, one of each IP version.
        visit(start(true, List.of(AddressRange.parse("203.0.113.0/24"), AddressRange.parse("2001:db8:198::/48")),
                Duration.ofSeconds(5)));
        // What arrives: what the visitor made up, the visitor, and the address of the CDN the proxy saw.
        browser.forwardedFor = "192.0.2.1, 198.51.100.7, 203.0.113.9";
        for (int i = 1; i <= 5; i++) {
            assertEquals(303, browser.signUp("reader" + i, SECRET, SECRET).statusCode());
        }

        assertEquals(429, browser.signUp("reader6", SECRET, SECRET).statusCode());
        // Another visitor through another address of the CDN starts afresh, so neither the CDN's address nor the
        // made-up one is the address counted.
        browser.forwardedFor = "192.0.2.2, 198.51.100.8, 203.0.113.10";

        assertEquals(303, browser.signUp("reader7", SECRET, SECRET).statusCode());
        // The first visitor is still the one counted, whatever is written to the left of them.
        browser.forwardedFor = "192.0.2.3, 198.51.100.7, 203.0.113.10";

        assertEquals(429, browser.signUp("reader8", SECRET, SECRET).statusCode());
        // The same over IPv6: every proxy writes an address its own way, and it is still one visitor.
        browser.forwardedFor = "2001:db8:1::7, 2001:DB8:198::5, 2001:db8:198:0:0:0:0:9";
        for (int i = 1; i <= 5; i++) {
            assertEquals(303, browser.signUp("reader" + (10 + i), SECRET, SECRET).statusCode());
        }
        browser.forwardedFor = "2001:DB8:1:0:0:0:0:7, 2001:db8:198::6";

        assertEquals(429, browser.signUp("reader16", SECRET, SECRET).statusCode());
    }

    @Test
    void aListOfNothingButTrustedProxiesOrOneWithAnEntryThatIsNoAddressFallsBackToTheProxy() throws Exception {
        server.close();
        // 10.0.0.0/8 stands for a range that holds visitors too: whoever lies in it counts as the proxy itself.
        visit(start(true, List.of(AddressRange.parse("203.0.113.0/24"), AddressRange.parse("10.0.0.0/8")),
                Duration.ofSeconds(5)));
        for (int i = 1; i <= 5; i++) {
            browser.forwardedFor = "10.0.0." + i + ", 203.0.113.9";
            assertEquals(303, browser.signUp("trusted" + i, SECRET, SECRET).statusCode());
        }

        // Nothing that is not trusted is left, so they all share the proxy's own address, the one a request
        // without any header has too.
        browser.forwardedFor = "10.0.0.99, 203.0.113.10";
        assertEquals(429, browser.signUp("trusted6", SECRET, SECRET).statusCode());
        browser.forwardedFor = null;
        assertEquals(429, browser.signUp("trusted7", SECRET, SECRET).statusCode());
        // An entry that is not an address ends the walk right there, because what is left of it may be the
        // visitor's own doing. The proxy's own address is used instead, and its count is already full.
        browser.forwardedFor = "198.51.100.50, unknown, 203.0.113.9";
        assertEquals(429, browser.signUp("junk", SECRET, SECRET).statusCode());
        browser.forwardedFor = "198.51.100.50, 203.0.113.9, unknown";
        assertEquals(429, browser.signUp("junk", SECRET, SECRET).statusCode());
        // One to the left of a real visitor is never reached.
        browser.forwardedFor = "unknown, 198.51.100.50, 203.0.113.9";

        assertEquals(303, browser.signUp("junk2", SECRET, SECRET).statusCode());
    }

    @Test
    void theSchemeIsReadFromEveryHopSoThatAForgedOneGainsNothing() throws Exception {
        browser.overHttps = true;
        browser.forwardedProto = "https, https";

        assertFalse(formCookie().contains("Secure"));
        server.close();
        visit(start(true, Duration.ofSeconds(5)));
        browser.overHttps = false;
        browser.forwardedProto = null;

        // Nothing says https: no header at all, then nothing but http.
        assertFalse(formCookie().contains("Secure"));
        browser.forwardedProto = "http, http";

        assertFalse(formCookie().contains("Secure"));
        // The CDN saw HTTPS and the line behind it was plain: the visitor's own connection was encrypted.
        browser.forwardedProto = "https, http";
        assertTrue(formCookie().endsWith("; Secure"));
        // The visitor's forged http, on a line of its own before the proxy's https, takes the mark from nobody.
        browser.overHttps = true;
        browser.forwardedProto = "http";

        assertTrue(formCookie().endsWith("; Secure"));
    }

    /** The cookie of the form for signing in and up, as the page that carries the form sets it. */
    private String formCookie() throws Exception {
        HttpResponse<String> page = browser.get("/register");

        assertEquals(200, page.statusCode());
        return page.headers().firstValue("Set-Cookie").orElse("");
    }

    /** Whether the server ended the connection, by closing it or by resetting it. */
    private static boolean closed(Socket socket) throws IOException {
        try (InputStream in = socket.getInputStream()) {
            return in.read() == -1;
        } catch (SocketTimeoutException stillOpen) {
            return false;
        } catch (IOException reset) {
            return true;
        }
    }
}
