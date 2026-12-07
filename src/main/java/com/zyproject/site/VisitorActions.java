package com.zyproject.site;

import com.zyproject.domain.User;
import com.zyproject.mail.MailException;
import com.zyproject.mail.MailSender;
import com.zyproject.service.AddressTakenException;
import com.zyproject.service.ArticleService;
import com.zyproject.service.AuthService;
import com.zyproject.service.BusinessRuleException;
import com.zyproject.service.CommentService;
import com.zyproject.service.EmailVerification;
import com.zyproject.service.LikeService;

import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a visitor's form asks for: signing in, signing up, confirming an address with the link of a letter or
 * asking for that letter again, leaving a comment, liking an article, and signing out. Every form repeats a
 * secret of the page it was opened from, so that no other site can send it on a visitor's behalf. Asking too
 * often for any one name or address is refused.
 */
public final class VisitorActions {
    private static final System.Logger LOG = System.getLogger("com.zyproject.site");
    /** The longest comment, in characters. */
    static final int COMMENT_LIMIT = 2000;
    private static final int NAME_LIMIT = 100;
    private static final int SIGN_IN_TRIES = 10;
    private static final int SIGN_IN_TRIES_FROM_ONE_ADDRESS = 100;
    private static final Duration SIGN_IN_WINDOW = Duration.ofMinutes(15);
    private static final int SIGN_UPS_FROM_ONE_ADDRESS = 5;
    private static final Duration SIGN_UP_WINDOW = Duration.ofHours(1);
    private static final int LETTERS_FROM_ONE_ADDRESS = 5;
    private static final int LETTERS_TO_ONE_ADDRESS = 5;
    private static final Duration LETTER_WINDOW = Duration.ofMinutes(15);
    private static final Duration COMMENT_SPACING = Duration.ofSeconds(10);
    private static final Pattern ACTION = Pattern.compile("^/article/([1-9][0-9]{0,17})/(comments|like)$");
    /** A page of this site, written with what can go in a header; "//host" and "/\\host" lead elsewhere. */
    private static final Pattern SAFE_BACK = Pattern.compile("/(?![/\\\\])[\\x21-\\x7E]*");

    private final SiteConfig config;
    private final SitePages pages;
    private final AuthService accounts;
    private final ArticleService articles;
    private final CommentService comments;
    private final LikeService likes;
    private final Sessions sessions;
    private final Throttle throttle;
    /** How an address is confirmed and how the letter goes out; both are needed when sign-up asks for one. */
    private final EmailVerification confirmations;
    private final MailSender mailer;

    /** For a site that sends no letters, which is one where sign-up asks for no address; see the one below. */
    public VisitorActions(SitePages pages, AuthService accounts, ArticleService articles, CommentService comments,
                          LikeService likes, Sessions sessions, Throttle throttle) {
        this(pages, accounts, articles, comments, likes, sessions, throttle, null, null);
    }

    /**
     * confirmations and mailer are how an address is confirmed and how its letter goes out; both are needed
     * when sign-up asks for one, and neither is looked at anywhere else. The pages are the ones made for the
     * same site, whose settings say which of the two it is.
     */
    public VisitorActions(SitePages pages, AuthService accounts, ArticleService articles, CommentService comments,
                          LikeService likes, Sessions sessions, Throttle throttle, EmailVerification confirmations,
                          MailSender mailer) {
        this.config = pages.config();
        this.pages = pages;
        this.accounts = accounts;
        this.articles = articles;
        this.comments = comments;
        this.likes = likes;
        this.sessions = sessions;
        this.throttle = throttle;
        this.confirmations = confirmations;
        this.mailer = mailer;
        if (config.signUp() == SignUpMode.VERIFIED && (confirmations == null || mailer == null)) {
            throw new IllegalArgumentException("Sign-up that asks for a confirmed address needs a way to keep its "
                    + "links and a way to send its letters");
        }
    }

    /**
     * Answers the form that was sent to the path. siteUrl is where the site is, without a slash at the end; the
     * address is the visitor's, and secure says whether it came encrypted, which decides what may go in a cookie.
     */
    Reply handle(String path, Form form, Visitor visitor, String siteUrl, String address, boolean secure) {
        if (path.equals("/login")) {
            return signIn(form, visitor, address, secure);
        }
        if (path.equals("/register")) {
            return signUp(form, visitor, address, secure);
        }
        if (path.equals("/verify")) {
            return confirmOrAskAgain(form, visitor, address, secure);
        }
        if (path.equals("/logout")) {
            return signOut(form, visitor, secure);
        }
        Matcher action = ACTION.matcher(path);
        if (!action.matches()) {
            throw HttpException.methodNotAllowed();
        }
        long id = Long.parseLong(action.group(1));
        if (!visitor.signedIn()) {
            return Reply.afterForm("/login?back=" + Html.query("/article/" + id), null);
        }
        if (!visitor.trusts(form)) {
            throw HttpException.untrustedForm();
        }
        // Read first, so that nothing is written under an article a visitor cannot see.
        articles.findPublished(id);
        return action.group(2).equals("comments") ? comment(siteUrl, id, form, visitor) : like(id, visitor);
    }

    private Reply signIn(Form form, Visitor visitor, String address, boolean secure) {
        String back = back(form.value("back"));
        if (visitor.signedIn()) {
            return Reply.afterForm(back, null);
        }
        if (!visitor.trusts(form)) {
            throw HttpException.untrustedForm();
        }
        String username = form.value("username");
        // Counted before the password is checked, so that attempts arriving together are counted together.
        if (!throttle.allow("sign in by name " + key(username), SIGN_IN_TRIES, SIGN_IN_WINDOW)
                || !throttle.allow("sign in by address " + address, SIGN_IN_TRIES_FROM_ONE_ADDRESS, SIGN_IN_WINDOW)) {
            return Reply.page(429, pages.signIn(visitor.csrf(), back, "尝试的次数太多了，请 15 分钟后再试。"));
        }
        // Checked before the confirmation is looked at, so that a wrong password on an account that waits is
        // answered as any wrong password is, and says nothing about the account.
        Optional<User> user = username.length() > NAME_LIMIT ? Optional.empty()
                : accounts.authenticate(username, form.value("password"));
        if (user.isEmpty()) {
            return Reply.page(401, pages.signIn(visitor.csrf(), back, "用户名或密码不对。"));
        }
        // Only where sign-up asks for an address is there a letter to confirm it with; anywhere else nobody is
        // kept out for what the site no longer asks.
        if (asksAddress() && user.orElseThrow().awaitingConfirmation()) {
            return Reply.page(403, pages.signInUnconfirmed(visitor.csrf(), back));
        }
        return Reply.afterForm(back, Cookies.set(Sessions.COOKIE, sessions.start(user.orElseThrow()),
                7 * 86_400, secure));
    }

    private Reply signUp(Form form, Visitor visitor, String address, boolean secure) {
        // The form is not offered, and one sent anyway is sent on to the page that says so.
        if (config.signUp() == SignUpMode.CLOSED) {
            return Reply.afterForm("/register", null);
        }
        if (visitor.signedIn()) {
            return Reply.afterForm("/", null);
        }
        if (!visitor.trusts(form)) {
            throw HttpException.untrustedForm();
        }
        String username = form.value("username");
        String password = form.value("password");
        String email = form.value("email");
        if (!throttle.allow("sign up by address " + address, SIGN_UPS_FROM_ONE_ADDRESS, SIGN_UP_WINDOW)) {
            return Reply.page(429, pages.signUp(visitor.csrf(), username, email, "注册得太频繁了，请 1 小时后再试。"));
        }
        if (!password.equals(form.value("confirm"))) {
            return Reply.page(400, pages.signUp(visitor.csrf(), username, email, "两次输入的密码不一致。"));
        }
        try {
            User reader = asksAddress() ? accounts.register(username, password.toCharArray(), email)
                    : accounts.register(username, password.toCharArray());
            if (!asksAddress()) {
                return Reply.afterForm("/", Cookies.set(Sessions.COOKIE, sessions.start(reader), 7 * 86_400,
                        secure));
            }
            return sendLetter(reader) ? Reply.afterForm("/verify", null)
                    : Reply.page(502, pages.verify(visitor.csrf(), reader.email(), "确认邮件没能发出去，请稍后再发一次。"));
        } catch (AddressTakenException taken) {
            // Answered as a sign-up that was accepted is, with no letter, so that nothing says whose address it is.
        } catch (BusinessRuleException problem) {
            return Reply.page(400, pages.signUp(visitor.csrf(), username, email, problem.getMessage()));
        }
        return Reply.afterForm("/verify", null);
    }

    /**
     * Answers the form sent to /verify: the one with the token of a letter, which confirms the address and signs
     * the browser in, or the one that asks for the letter again.
     */
    private Reply confirmOrAskAgain(Form form, Visitor visitor, String address, boolean secure) {
        // The pages are not offered, and a form sent anyway is answered as a page that does not exist.
        if (!asksAddress()) {
            throw HttpException.noPage();
        }
        if (!visitor.trusts(form)) {
            throw HttpException.untrustedForm();
        }
        String token = form.value("token");
        return token.isEmpty() ? sendLetterAgain(form, visitor, address) : confirm(token, visitor, secure);
    }

    /**
     * Confirms the address behind the token and signs the browser in as that account, whoever it was signed in
     * as: the letter says who opened it. A token that is wrong, used or run out gets the page that says so.
     */
    private Reply confirm(String token, Visitor visitor, boolean secure) {
        Optional<User> confirmed = confirmations.confirm(token);
        if (confirmed.isEmpty()) {
            return Reply.page(400, pages.verifyBadLink(visitor.csrf()));
        }
        sessions.end(visitor.token());
        return Reply.afterForm("/", Cookies.set(Sessions.COOKIE, sessions.start(confirmed.orElseThrow()),
                7 * 86_400, secure));
    }

    /**
     * Sends the form that asks for the letter again, and answers as it does whatever the address belongs to. The
     * signed-in are sent home: they have nobody's letter to wait for.
     */
    private Reply sendLetterAgain(Form form, Visitor visitor, String address) {
        if (visitor.signedIn()) {
            return Reply.afterForm("/", null);
        }
        String email = form.value("email");
        // Counted before the address is looked up, so that the count says nothing about whether it has an account.
        if (!throttle.allow("letter from address " + address, LETTERS_FROM_ONE_ADDRESS, LETTER_WINDOW)
                || !throttle.allow("letter to " + key(email), LETTERS_TO_ONE_ADDRESS, LETTER_WINDOW)) {
            return Reply.page(429, pages.verify(visitor.csrf(), email, "要得太频繁了，请 15 分钟后再试。"));
        }
        // Only an account that waits for its letter gets one. An address without such an account is answered
        // the same way, so that the page never says whether an address has an account.
        Optional<User> waiting = accounts.waitingForConfirmation(email);
        if (waiting.isPresent() && !sendLetter(waiting.orElseThrow())) {
            return Reply.page(502, pages.verify(visitor.csrf(), email, "邮件没能发出去，请稍后再发一次。"));
        }
        return Reply.afterForm("/verify", null);
    }

    /**
     * The account a good link belongs to, changing nothing, so that the page can offer to confirm it. Empty for
     * a link that is wrong, used or run out.
     */
    Optional<User> behind(String token) {
        return confirmations.peek(token);
    }

    /**
     * Mails the link that confirms the address of the account, and says whether the mail server took it. The
     * account waits for its letter either way, and the page lets the visitor ask for it again.
     */
    private boolean sendLetter(User account) {
        String token = confirmations.issueFor(account);
        try {
            mailer.send(account.email(), subject(), letter(account, token));
            return true;
        } catch (MailException failure) {
            LOG.log(System.Logger.Level.ERROR, "The letter that confirms an address could not be sent", failure);
            return false;
        }
    }

    private String subject() {
        // A title is written by whoever runs the site, and a header must not be broken into two by it.
        return ("确认你在「" + config.title() + "」的邮箱").replaceAll("[\\r\\n]+", " ");
    }

    /**
     * The letter as plain text. The link carries the token alone: opening it shows a page whose one button
     * confirms the address, so that a mail program looking at the link first uses nothing up. The link starts
     * with where the site is as it was configured, never with the host a request names, which whoever sends
     * the request makes up.
     */
    private String letter(User account, String token) {
        return "有人用这个邮箱在「" + config.title() + "」注册了账号 " + account.username() + "。\n\n"
                + "打开下面的链接，再点页面上的按钮，账号就能用了：\n"
                + config.publicUrl() + "/verify?token=" + token + "\n\n"
                + "链接发出后 24 小时内有效，只能用一次。如果不是你注册的，不用理会这封邮件。";
    }

    /** Whether sign-up asks for an address, which is the only case in which an address is confirmed by letter. */
    private boolean asksAddress() {
        return config.signUp() == SignUpMode.VERIFIED;
    }

    private Reply comment(String siteUrl, long id, Form form, Visitor visitor) {
        String content = form.value("content").strip();
        String problem = content.isEmpty() ? "评论不能是空的。"
                : content.length() > COMMENT_LIMIT ? "评论最多 " + COMMENT_LIMIT + " 个字，现在是 " + content.length()
                + " 个。" : "";
        if (!problem.isEmpty()) {
            return Reply.page(400, pages.article(siteUrl, visitor, id, form.value("content"), problem));
        }
        if (!throttle.allow("comment by reader " + visitor.user().id(), 1, COMMENT_SPACING)) {
            return Reply.page(429, pages.article(siteUrl, visitor, id, content, "发表得太快了，请稍等一下再试。"));
        }
        comments.add(visitor.user(), id, content);
        return Reply.afterForm("/article/" + id + "#comments", null);
    }

    /** Adds the visitor's like, or takes it away when they had already added it. */
    private Reply like(long id, Visitor visitor) {
        User reader = visitor.user();
        if (likes.hasLiked(reader, id)) {
            likes.unlike(reader, id);
        } else {
            likes.like(reader, id);
        }
        return Reply.afterForm("/article/" + id, null);
    }

    private Reply signOut(Form form, Visitor visitor, boolean secure) {
        if (!visitor.signedIn()) {
            return Reply.afterForm("/", null);
        }
        if (!visitor.trusts(form)) {
            throw HttpException.untrustedForm();
        }
        sessions.end(visitor.token());
        return Reply.afterForm("/", Cookies.set(Sessions.COOKIE, "", 0, secure));
    }

    /** Where to go after signing in: the page asked for when it is one of this site, and otherwise the home page. */
    static String back(String asked) {
        String target = asked == null ? "" : asked.strip();
        return SAFE_BACK.matcher(target).matches() ? target : "/";
    }

    /**
     * A name or an address as a key for a count: one spelling whatever its case and the space around it, and
     * never longer than a column.
     */
    private static String key(String value) {
        String name = value.strip().toLowerCase(Locale.ROOT);
        return name.length() > NAME_LIMIT ? name.substring(0, NAME_LIMIT) : name;
    }
}
