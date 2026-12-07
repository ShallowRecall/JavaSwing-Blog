package com.zyproject.site;

import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.AuthService;
import com.zyproject.service.BusinessRuleException;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;

import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a visitor's form asks for: signing in, signing up, leaving a comment, liking an article, and signing out.
 * Every form repeats a secret of the page it was opened from, so that no other site can send it on a visitor's
 * behalf. Asking too often for any one name or address is refused.
 */
public final class VisitorActions {
    /** The longest comment, in characters. */
    static final int COMMENT_LIMIT = 2000;
    private static final int NAME_LIMIT = 100;
    private static final int SIGN_IN_TRIES = 10;
    private static final int SIGN_IN_TRIES_FROM_ONE_ADDRESS = 100;
    private static final Duration SIGN_IN_WINDOW = Duration.ofMinutes(15);
    private static final int SIGN_UPS_FROM_ONE_ADDRESS = 5;
    private static final Duration SIGN_UP_WINDOW = Duration.ofHours(1);
    private static final Duration COMMENT_SPACING = Duration.ofSeconds(10);
    private static final Pattern ACTION = Pattern.compile("^/article/([1-9][0-9]{0,17})/(comments|like)$");
    /** A page of this site, written with what can go in a header; "//host" and "/\\host" lead elsewhere. */
    private static final Pattern SAFE_BACK = Pattern.compile("/(?![/\\\\])[\\x21-\\x7E]*");

    private final SitePages pages;
    private final AuthService accounts;
    private final ArticleService articles;
    private final CommentService comments;
    private final LikeService likes;
    private final Sessions sessions;
    private final Throttle throttle;

    public VisitorActions(SitePages pages, AuthService accounts, ArticleService articles, CommentService comments,
                          LikeService likes, Sessions sessions, Throttle throttle) {
        this.pages = pages;
        this.accounts = accounts;
        this.articles = articles;
        this.comments = comments;
        this.likes = likes;
        this.sessions = sessions;
        this.throttle = throttle;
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
        Optional<User> user = username.length() > NAME_LIMIT ? Optional.empty()
                : accounts.login(username, form.value("password"));
        if (user.isEmpty()) {
            return Reply.page(401, pages.signIn(visitor.csrf(), back, "用户名或密码不对。"));
        }
        return Reply.afterForm(back, Cookies.set(Sessions.COOKIE, sessions.start(user.orElseThrow()),
                7 * 86_400, secure));
    }

    private Reply signUp(Form form, Visitor visitor, String address, boolean secure) {
        if (visitor.signedIn()) {
            return Reply.afterForm("/", null);
        }
        if (!visitor.trusts(form)) {
            throw HttpException.untrustedForm();
        }
        String username = form.value("username");
        String password = form.value("password");
        if (!throttle.allow("sign up by address " + address, SIGN_UPS_FROM_ONE_ADDRESS, SIGN_UP_WINDOW)) {
            return Reply.page(429, pages.signUp(visitor.csrf(), username, "注册得太频繁了，请 1 小时后再试。"));
        }
        if (!password.equals(form.value("confirm"))) {
            return Reply.page(400, pages.signUp(visitor.csrf(), username, "两次输入的密码不一致。"));
        }
        try {
            User reader = accounts.register(username, password.toCharArray());
            return Reply.afterForm("/", Cookies.set(Sessions.COOKIE, sessions.start(reader), 7 * 86_400, secure));
        } catch (BusinessRuleException problem) {
            return Reply.page(400, pages.signUp(visitor.csrf(), username, problem.getMessage()));
        }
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

    /** The name as a key for the count of tries: one spelling whatever its case, and never longer than a column. */
    private static String key(String username) {
        String name = username.strip().toLowerCase(Locale.ROOT);
        return name.length() > NAME_LIMIT ? name.substring(0, NAME_LIMIT) : name;
    }
}
