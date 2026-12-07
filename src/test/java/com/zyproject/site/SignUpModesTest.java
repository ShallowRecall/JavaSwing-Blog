package com.zyproject.site;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.mail.MailException;
import com.zyproject.security.Secrets;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.TaxonomyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Who may sign up and what an address asks of them, as a browser does it: a real server on a free port, over
 * in-memory repositories, with a clock the tests turn and the letters kept instead of sent.
 */
class SignUpModesTest {
    private static final String SECRET = "a-password-for-an-account-that-only-exists-here";
    /** Where the site is as its settings say, which is the only place a letter may link to. */
    private static final String WHERE = "https://blog.example.org";
    private static final String ADDRESS = "reader@example.org";
    private static final String OTHER = "other@example.org";
    private static final String ADDRESS_FIELD = "<input id=\"email\" name=\"email\" type=\"email\"";
    private static final String CONFIRM_BUTTON = "<button class=\"button\" type=\"submit\">确认邮箱并登录</button>";
    private static final Pattern LINK = Pattern.compile(Pattern.quote(WHERE + "/verify?token=") + "([A-Za-z0-9_-]{43})");
    private static final Instant MONDAY = Instant.parse("2026-12-07T08:00:00Z");

    private final SiteFakes.Articles articles = new SiteFakes.Articles();
    private final SiteFakes.Comments comments = new SiteFakes.Comments();
    private final SiteFakes.Likes likes = new SiteFakes.Likes();
    private final SiteFakes.Users users = new SiteFakes.Users();
    private final SiteFakes.Sessions sessions = new SiteFakes.Sessions();
    private final SiteFakes.Limits limits = new SiteFakes.Limits();
    private final SiteFakes.Verifications links = new SiteFakes.Verifications(users);
    private final SiteFakes.Letters letters = new SiteFakes.Letters();
    private final AtomicReference<Instant> now = new AtomicReference<>(MONDAY);
    private final Browser browser = new Browser();
    private SiteServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.close();
        }
    }

    /** Starts the site in the mode, over what an earlier start left behind, as a restart does. */
    private void start(SignUpMode mode, boolean behindAProxy) throws IOException {
        start(new SiteConfig("127.0.0.1", 0, "测试博客", "一句话简介", behindAProxy,
                behindAProxy ? List.of(AddressRange.parse("127.0.0.1")) : List.of(), mode,
                mode == SignUpMode.VERIFIED ? WHERE : ""));
    }

    private void start(SiteConfig config) throws IOException {
        server = SiteServer.start(config, 2, Duration.ofSeconds(5),
                SiteWiring.handler(config, new ArticleService(articles), new CommentService(comments),
                        new LikeService(likes), new TaxonomyService(List::of, List::of),
                        new SiteFakes.ReviewEvents(), users, sessions, limits, now::get, links, letters));
        browser.visits(server);
    }

    private void start(SignUpMode mode) throws IOException {
        start(mode, false);
    }

    @Test
    void signingUpSendsALetterAndSignsNobodyInUntilItsLinkIsConfirmed() throws Exception {
        start(SignUpMode.VERIFIED);
        HttpResponse<String> form = browser.get("/register");

        assertEquals(200, form.statusCode());
        assertTrue(form.body().contains(ADDRESS_FIELD + " value=\"\" maxlength=\"254\" required autocomplete=\"email\""),
                form.body());
        assertTrue(form.body().contains("name=\"robots\" content=\"noindex\""), form.body());

        HttpResponse<String> made = signUp("reader", " " + ADDRESS + " ");

        assertEquals(303, made.statusCode());
        assertEquals("/verify", made.headers().firstValue("Location").orElse(""));
        assertSignedOut(made);
        User reader = users.findByUsername("reader").orElseThrow();
        assertEquals(ADDRESS, reader.email());
        assertTrue(reader.awaitingConfirmation());
        assertEquals(1, letters.sent.size());
        SiteFakes.Letters.Letter letter = letters.sent.get(0);
        assertEquals(ADDRESS, letter.to());
        assertEquals("确认你在「测试博客」的邮箱", letter.subject());
        assertTrue(letter.text().contains("注册了账号 reader。"), letter.text());
        Matcher link = LINK.matcher(letter.text());
        assertTrue(link.find(), letter.text());
        // The request names the site at the port it listens on, which is not where a reader reaches it.
        assertFalse(letter.text().contains("127.0.0.1"), letter.text());
        // Only the digest of the token is kept, so that a copy of the store confirms nothing.
        assertTrue(links.rows.containsKey(Secrets.hash(link.group(1))));
        assertFalse(links.rows.containsKey(link.group(1)));

        HttpResponse<String> refused = signIn("reader", SECRET);

        assertEquals(403, refused.statusCode());
        assertTrue(refused.body().contains("这个账号还没有确认邮箱"), refused.body());
        assertTrue(refused.body().contains("<a href=\"/verify\">再发一封</a>"), refused.body());
        assertSignedOut(refused);
    }

    @Test
    void aWrongPasswordOnAnAccountThatWaitsIsAnsweredAsAnyWrongPassword() throws Exception {
        start(SignUpMode.VERIFIED);
        signUp("reader", ADDRESS);

        HttpResponse<String> refused = signIn("reader", "not-the-password");

        assertEquals(401, refused.statusCode());
        assertTrue(refused.body().contains("用户名或密码不对。"), refused.body());
        assertFalse(refused.body().contains("确认邮箱"), refused.body());
        assertSignedOut(refused);
    }

    @Test
    void aLinkOpensAPageWhoseButtonConfirmsTheAddressAndSignsIn() throws Exception {
        start(SignUpMode.VERIFIED);
        signUp("reader", ADDRESS);
        String token = tokenOf(letters.sent.get(0));

        // Looked at twice, as a mail program that opens links before its reader does: nothing is used up.
        HttpResponse<String> page = browser.get("/verify?token=" + token);
        HttpResponse<String> again = browser.get("/verify?token=" + token);

        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains(CONFIRM_BUTTON), page.body());
        assertTrue(page.body().contains("<input type=\"hidden\" name=\"token\" value=\"" + token + "\">"), page.body());
        assertTrue(page.body().contains("action=\"/verify\" method=\"post\""), page.body());
        assertTrue(page.body().contains("name=\"robots\" content=\"noindex\""), page.body());
        assertEquals(200, again.statusCode());
        assertSignedOut(page);
        assertTrue(users.findByUsername("reader").orElseThrow().awaitingConfirmation());
        assertEquals(1, links.rows.size());

        HttpResponse<String> confirmed = confirm(token);

        assertEquals(303, confirmed.statusCode());
        assertEquals("/", confirmed.headers().firstValue("Location").orElse(""));
        assertTrue(confirmed.headers().firstValue("Set-Cookie").orElse("").startsWith("blog_session="),
                confirmed.headers().firstValue("Set-Cookie").orElse(""));
        User reader = users.findByUsername("reader").orElseThrow();
        assertFalse(reader.awaitingConfirmation());
        assertEquals(MONDAY, reader.emailVerifiedAt());
        assertTrue(links.rows.isEmpty());
        assertTrue(browser.body("/").contains("<span class=\"account__name\">reader</span>"));

        // The link worked once.
        HttpResponse<String> reused = confirm(token);

        assertEquals(400, reused.statusCode());
        assertTrue(reused.body().contains("这个链接不对、已经用过"), reused.body());
        assertTrue(browser.body("/").contains("<span class=\"account__name\">reader</span>"));
    }

    @Test
    void aLinkStopsWorkingADayAfterItsLetterWasSent() throws Exception {
        start(SignUpMode.VERIFIED);
        signUp("reader", ADDRESS);
        String token = tokenOf(letters.sent.get(0));
        now.set(MONDAY.plus(Duration.ofHours(24)).minusSeconds(1));

        assertTrue(browser.get("/verify?token=" + token).body().contains(CONFIRM_BUTTON));

        now.set(MONDAY.plus(Duration.ofHours(24)));
        HttpResponse<String> late = confirm(token);

        assertEquals(400, late.statusCode());
        assertTrue(late.body().contains("这个链接不对"), late.body());
        assertTrue(late.body().contains("已经过期"), late.body());
        assertSignedOut(late);
        assertTrue(browser.get("/verify?token=" + token).body().contains("这个链接不对"));
        assertTrue(users.findByUsername("reader").orElseThrow().awaitingConfirmation());
    }

    @Test
    void aLetterAskedForAgainCarriesANewLinkAndMakesTheOldOneUseless() throws Exception {
        start(SignUpMode.VERIFIED);
        signUp("reader", ADDRESS);
        String first = tokenOf(letters.sent.get(0));

        HttpResponse<String> asked = askAgain(" " + ADDRESS.toUpperCase() + " ");

        assertEquals(303, asked.statusCode());
        assertEquals("/verify", asked.headers().firstValue("Location").orElse(""));
        assertEquals(2, letters.sent.size());
        String second = tokenOf(letters.sent.get(1));
        assertNotEquals(first, second);
        assertTrue(browser.get("/verify?token=" + first).body().contains("这个链接不对"));
        assertFalse(links.rows.containsKey(Secrets.hash(first)));

        HttpResponse<String> confirmed = confirm(second);

        assertEquals(303, confirmed.statusCode());
        assertFalse(users.findByUsername("reader").orElseThrow().awaitingConfirmation());
    }

    @Test
    void aLetterIsAskedForAgainWithoutSayingWhetherTheAddressHasAnAccount() throws Exception {
        start(SignUpMode.VERIFIED);
        // One account whose letter was opened long ago, and one that still waits for it.
        users.rows.put("done", new User(98, "done", "hash", Set.of(Role.READER), true, "done@example.org", MONDAY));
        users.rows.put("waiting", new User(99, "waiting", "hash", Set.of(Role.READER), true,
                "waiting@example.org", null));

        HttpResponse<String> confirmedAccount = askAgain("done@example.org");
        HttpResponse<String> noAccount = askAgain("nobody@example.org");
        HttpResponse<String> waiting = askAgain("waiting@example.org");

        for (HttpResponse<String> reply : List.of(confirmedAccount, noAccount, waiting)) {
            assertEquals(303, reply.statusCode());
            assertEquals("/verify", reply.headers().firstValue("Location").orElse(""));
            assertSignedOut(reply);
        }
        // Only an account that waits for its letter gets one.
        assertEquals(List.of("waiting@example.org"), letters.sent.stream().map(letter -> letter.to()).toList());
    }

    @Test
    void lettersAreLimitedPerAddressHoweverManyVisitorsAskForThem() throws Exception {
        start(SignUpMode.VERIFIED, true);
        signUp("reader", ADDRESS);

        // Five, each asked for by a visitor whose address never asked before.
        for (int i = 1; i <= 5; i++) {
            browser.forwardedFor = "203.0.113." + i;
            assertEquals(303, askAgain(ADDRESS).statusCode());
        }
        // A sixth from yet another visitor is still one too many for that address, whatever its case.
        browser.forwardedFor = "203.0.113.99";
        HttpResponse<String> sixth = askAgain(" " + ADDRESS.toUpperCase() + " ");

        String typed = " " + ADDRESS.toUpperCase() + " ";
        assertEquals(429, sixth.statusCode());
        assertTrue(sixth.body().contains("要得太频繁了"), sixth.body());
        assertTrue(sixth.body().contains("value=\"" + typed + "\""), sixth.body());
        assertEquals(6, letters.sent.size());

        // Another address is counted on its own; it gets no letter for want of an account.
        assertEquals(303, askAgain(OTHER).statusCode());
        assertEquals(6, letters.sent.size());

        // Fifteen minutes later the count starts again.
        now.set(MONDAY.plus(Duration.ofMinutes(15)));
        assertEquals(303, askAgain(ADDRESS).statusCode());
        assertEquals(7, letters.sent.size());
    }

    @Test
    void oneVisitorsAddressAsksForOnlyFiveLettersInFifteenMinutes() throws Exception {
        start(SignUpMode.VERIFIED);

        for (int i = 1; i <= 5; i++) {
            assertEquals(303, askAgain("nobody" + i + "@example.org").statusCode());
        }
        HttpResponse<String> sixth = askAgain("nobody6@example.org");

        assertEquals(429, sixth.statusCode());
        assertTrue(sixth.body().contains("要得太频繁了"), sixth.body());
        assertTrue(letters.sent.isEmpty());
    }

    @Test
    void anAddressThatHasAnAccountIsAnsweredAsOneThatGotItsLetter() throws Exception {
        start(SignUpMode.VERIFIED);
        HttpResponse<String> first = signUp("first", ADDRESS);

        HttpResponse<String> second = signUp("second", ADDRESS.toUpperCase());

        assertEquals(303, second.statusCode());
        assertEquals(first.headers().firstValue("Location").orElse(""), second.headers().firstValue("Location").orElse(""));
        assertSignedOut(second);
        assertTrue(users.findByUsername("second").isEmpty());
        assertEquals(List.of(ADDRESS), letters.sent.stream().map(letter -> letter.to()).toList());
    }

    @Test
    void aFormWithoutAnAddressMakesNoAccount() throws Exception {
        start(SignUpMode.VERIFIED);
        assertEquals(200, browser.get("/register").statusCode());

        HttpResponse<String> without = browser.post("/register", "csrf", browser.formSecret(), "username", "reader",
                "password", SECRET, "confirm", SECRET);

        assertEquals(400, without.statusCode());
        assertTrue(without.body().contains("请填写邮箱地址"), without.body());
        assertTrue(users.rows.isEmpty());
        assertSignedOut(without);
    }

    @Test
    void anAddressThatIsNotOneComesBackWithWhatIsWrongWithIt() throws Exception {
        start(SignUpMode.VERIFIED);

        for (String notAnAddress : List.of("reader", "reader@example", "a b@example.org", "<b>@example.org")) {
            HttpResponse<String> refused = signUp("reader", notAnAddress);

            assertEquals(400, refused.statusCode(), notAnAddress);
            assertTrue(refused.body().contains("邮箱地址写得不对"), refused.body());
            assertTrue(refused.body().contains("value=\"" + Html.esc(notAnAddress) + "\" maxlength=\"254\""),
                    refused.body());
            assertTrue(refused.body().contains("value=\"reader\" autocomplete=\"username\""), refused.body());
            assertFalse(refused.body().contains("<b>"), refused.body());
        }
        assertTrue(users.rows.isEmpty());
        assertTrue(letters.sent.isEmpty());
    }

    @Test
    void whenTheLetterCannotBeSentThePageSaysSoAndALetterCanBeAskedForAgain() throws Exception {
        start(SignUpMode.VERIFIED);
        letters.failure = new MailException("The letter to the mail server could not be handed over", null);

        HttpResponse<String> made = signUp("reader", ADDRESS);

        assertEquals(502, made.statusCode());
        assertTrue(made.body().contains("确认邮件没能发出去"), made.body());
        assertTrue(made.body().contains("value=\"" + ADDRESS + "\""), made.body());
        assertTrue(made.body().contains("action=\"/verify\" method=\"post\""), made.body());
        assertSignedOut(made);
        assertTrue(users.findByUsername("reader").orElseThrow().awaitingConfirmation());

        letters.failure = null;
        HttpResponse<String> asked = askAgain(ADDRESS);

        assertEquals(303, asked.statusCode());
        assertEquals(1, letters.sent.size());
        assertEquals(303, confirm(tokenOf(letters.sent.get(0))).statusCode());
    }

    @Test
    void theFormsOfTheVerifyPageNeedTheSecretOfThePage() throws Exception {
        start(SignUpMode.VERIFIED);
        signUp("reader", ADDRESS);
        String token = tokenOf(letters.sent.get(0));
        browser.get("/verify?token=" + token);

        HttpResponse<String> forged = browser.postWithoutCookies("/verify", "csrf", "made-up", "token", token);
        HttpResponse<String> noLetter = browser.postWithoutCookies("/verify", "csrf", "made-up", "email", ADDRESS);

        assertEquals(403, forged.statusCode());
        assertEquals(403, noLetter.statusCode());
        // A form from another site changes nothing, and the link is still good for the one it was sent to.
        assertEquals(1, letters.sent.size());
        assertTrue(links.rows.containsKey(Secrets.hash(token)));
        assertEquals(303, confirm(token).statusCode());
    }

    @Test
    void aLinkThatIsWrongOpensThePageThatSaysSo() throws Exception {
        start(SignUpMode.VERIFIED);

        for (String wrong : List.of("not-a-token", Secrets.fresh())) {
            HttpResponse<String> page = browser.get("/verify?token=" + wrong);

            assertEquals(200, page.statusCode());
            assertTrue(page.body().contains("这个链接不对"), page.body());
            assertFalse(page.body().contains(CONFIRM_BUTTON), page.body());
            assertTrue(page.body().contains("action=\"/verify\" method=\"post\""), page.body());
            assertSignedOut(page);

            assertEquals(400, confirm(wrong).statusCode());
        }
        assertTrue(links.rows.isEmpty());
    }

    @Test
    void openingALinkSignedInAsSomebodyElseSignsTheBrowserInAsTheConfirmedAccount() throws Exception {
        start(SignUpMode.VERIFIED);
        signUp("first", "first@example.org");
        confirm(tokenOf(letters.sent.get(0)));
        String sessionOfFirst = browser.session();
        Browser stranger = new Browser();
        stranger.visits(server);
        signUp(stranger, "second", "second@example.org");
        String second = tokenOf(letters.sent.get(1));

        HttpResponse<String> page = browser.get("/verify?token=" + second);

        assertTrue(page.body().contains("这个浏览器现在登录的账号，会被换成这次确认的账号"), page.body());
        HttpResponse<String> switched = confirm(second);

        assertEquals(303, switched.statusCode());
        assertTrue(browser.body("/").contains("<span class=\"account__name\">second</span>"));
        // The session the browser had is at an end, and not merely overwritten in the jar.
        browser.session(sessionOfFirst);
        assertFalse(browser.body("/").contains("<span class=\"account__name\">first</span>"),
                "the first session was ended");
        // The browser that signed the second account up is still a stranger: the letter says who opened it.
        assertFalse(stranger.body("/").contains("<span class=\"account__name\">second</span>"));
    }

    @Test
    void aLinkOfAnAccountThatCannotSignInConfirmsNothing() throws Exception {
        start(SignUpMode.VERIFIED);
        signUp("reader", ADDRESS);
        String token = tokenOf(letters.sent.get(0));
        users.setEnabled("reader", false);

        assertTrue(browser.get("/verify?token=" + token).body().contains("这个链接不对"));
        HttpResponse<String> refused = confirm(token);

        assertEquals(400, refused.statusCode());
        assertSignedOut(refused);
    }

    @Test
    void whereSignUpIsClosedTheFormIsNeitherOfferedNorTaken() throws Exception {
        start(SignUpMode.CLOSED);
        HttpResponse<String> page = browser.get("/register");

        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("现在暂时不开放注册"), page.body());
        assertFalse(page.body().contains("action=\"/register\" method=\"post\""), page.body());
        assertEquals(200, browser.get("/login").statusCode());
        assertFalse(browser.body("/login").contains("href=\"/register\""), "the way in does not lead to sign-up");
        assertEquals(404, browser.get("/verify").statusCode());
        assertEquals(404, browser.post("/verify", "csrf", browser.formSecret(), "email", ADDRESS).statusCode());

        HttpResponse<String> sent = signUp("reader", ADDRESS);

        assertEquals(303, sent.statusCode());
        assertEquals("/register", sent.headers().firstValue("Location").orElse(""));
        assertTrue(users.rows.isEmpty());
        assertTrue(letters.sent.isEmpty());
    }

    @Test
    void whereAnybodyMaySignUpNoAddressIsAskedForAndNothingCanBeConfirmed() throws Exception {
        start(SignUpMode.OPEN);
        HttpResponse<String> form = browser.get("/register");

        assertFalse(form.body().contains("email"), form.body());
        HttpResponse<String> made = signUp("reader", ADDRESS);

        assertEquals(303, made.statusCode());
        assertEquals("/", made.headers().firstValue("Location").orElse(""));
        User reader = users.findByUsername("reader").orElseThrow();
        assertNull(reader.email());
        assertFalse(reader.awaitingConfirmation());
        assertTrue(letters.sent.isEmpty());
        assertEquals(404, browser.get("/verify").statusCode());
        assertEquals(404, browser.get("/verify?token=" + Secrets.fresh()).statusCode());
        assertEquals(404, browser.post("/verify", "csrf", "", "token", Secrets.fresh()).statusCode());
    }

    @Test
    void anAccountThatWaitedForAConfirmationSignsInOnceTheSiteStopsAskingForOne() throws Exception {
        start(SignUpMode.VERIFIED);
        signUp("reader", ADDRESS);
        assertEquals(403, signIn("reader", SECRET).statusCode());

        restart(SignUpMode.OPEN);

        // There is no letter to confirm it with any more, so nobody is kept waiting for one.
        assertEquals(303, signIn("reader", SECRET).statusCode());
    }

    @Test
    void theWayInAndThePageOfALinkStayOutOfTheListingsOfASearchEngine() throws Exception {
        for (SignUpMode mode : SignUpMode.values()) {
            restart(mode);
            for (String path : List.of("/login", "/register")) {
                assertTrue(browser.body(path).contains("name=\"robots\" content=\"noindex\""), mode + " " + path);
            }
            assertTrue(browser.body("/robots.txt").startsWith(
                    "User-agent: *\nDisallow: /login\nDisallow: /register\nDisallow: /verify\n"), mode.name());
        }
    }

    /** Starts the site in the mode in place of the one that ran, as a restart with another setting does. */
    private void restart(SignUpMode mode) throws IOException {
        restart(new SiteConfig("127.0.0.1", 0, "测试博客", "一句话简介", false, List.of(), mode,
                mode == SignUpMode.VERIFIED ? WHERE : ""));
    }

    private void restart(SiteConfig config) throws IOException {
        if (server != null) {
            server.close();
        }
        start(config);
    }

    @Test
    void aTitleThatRunsOverTwoLinesStaysOnOneInTheSubjectOfALetter() throws Exception {
        restart(new SiteConfig("127.0.0.1", 0, " 第一行\r\n第二行 ", "一句话简介", false, List.of(), SignUpMode.VERIFIED,
                WHERE));

        signUp("reader", ADDRESS);

        SiteFakes.Letters.Letter letter = letters.sent.get(0);
        assertEquals("确认你在「第一行 第二行」的邮箱", letter.subject());
        // The words of the letter keep the title as they were written; only a header has to stay on one line.
        assertTrue(letter.text().contains("有人用这个邮箱在「第一行\r\n第二行」注册了账号 reader。"), letter.text());
    }

    private HttpResponse<String> signUp(String username, String email) throws Exception {
        return signUp(browser, username, email);
    }

    /** Submits the sign-up form as the given browser, which holds no session. */
    private HttpResponse<String> signUp(Browser who, String username, String email) throws Exception {
        assertEquals(200, who.get("/register").statusCode());
        return who.post("/register", "csrf", who.formSecret(), "username", username, "password", SECRET,
                "confirm", SECRET, "email", email);
    }

    private HttpResponse<String> signIn(String username, String password) throws Exception {
        assertEquals(200, browser.get("/login").statusCode());
        return browser.post("/login", "csrf", browser.formSecret(), "username", username, "password", password,
                "back", "/");
    }

    private HttpResponse<String> askAgain(String email) throws Exception {
        assertEquals(200, browser.get("/verify").statusCode());
        return browser.post("/verify", "csrf", browser.formSecret(), "email", email);
    }

    /** Presses the button of the page the link opens, which carries the secret that browser's forms need. */
    private HttpResponse<String> confirm(String token) throws Exception {
        assertEquals(200, browser.get("/verify?token=" + token).statusCode());
        return browser.post("/verify", "csrf", Browser.secretOf(browser.body("/verify?token=" + token)), "token", token);
    }

    private static String tokenOf(SiteFakes.Letters.Letter letter) {
        Matcher link = LINK.matcher(letter.text());
        assertTrue(link.find(), letter.text());
        return link.group(1);
    }

    /** The reply set no session: whatever the browser was signed in as, it is not signed in by this reply. */
    private static void assertSignedOut(HttpResponse<String> reply) {
        assertFalse(reply.headers().firstValue("Set-Cookie").orElse("").startsWith("blog_session="),
                reply.headers().firstValue("Set-Cookie").orElse(""));
    }
}
