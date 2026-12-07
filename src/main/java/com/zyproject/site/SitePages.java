package com.zyproject.site;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.Category;
import com.zyproject.domain.Comment;
import com.zyproject.domain.PageResult;
import com.zyproject.domain.Tag;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.repository.ReviewEventRepository;
import com.zyproject.service.TaxonomyService;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * The pages a visitor can open. Everything is read through the services, so only published articles appear, and an
 * article that is not published is reported as missing. Lists, the feed, and the neighbours of an article all go
 * by the time an article was published, so editing an old article does not move it.
 */
public final class SitePages {
    static final int PAGE_SIZE = 10;
    static final int FEED_SIZE = 20;
    private static final int KEYWORD_LIMIT = 100;
    private static final String SEARCH = "搜索";

    private final SiteConfig config;
    private final ArticleService articles;
    private final CommentService comments;
    private final LikeService likes;
    private final TaxonomyService taxonomy;
    private final ReviewEventRepository reviewEvents;
    private final Templates templates = new Templates();

    public SitePages(SiteConfig config, ArticleService articles, CommentService comments, LikeService likes,
                     TaxonomyService taxonomy, ReviewEventRepository reviewEvents) {
        this.config = config;
        this.articles = articles;
        this.comments = comments;
        this.likes = likes;
        this.taxonomy = taxonomy;
        this.reviewEvents = reviewEvents;
    }

    /** siteUrl, in every page method, is where the site is as the request names it, without a slash at the end. */
    public String home(String siteUrl, Visitor visitor, int page) {
        return listing(siteUrl, visitor, taxonomy.categories(),
                new Listing("", headingForHome(), "", pageQuery(page, null, "", ""), "/", "还没有文章",
                        "发布后的文章会出现在这里。", null));
    }

    /** The category is given by the alias its links carry, or else by its name; see {@link #byAliasOrName}. */
    public String category(String siteUrl, Visitor visitor, String alias, int page) {
        List<Category> categories = taxonomy.categories();
        Category category = byAliasOrName(categories, alias, Category::alias, Category::name)
                .orElseThrow(() -> HttpException.notFound("没有找到这个分类", "它可能已经改名，或者地址写错了。"));
        String lead = category.description() == null ? "" : category.description().strip();
        return listing(siteUrl, visitor, categories, new Listing("分类", category.name(), lead,
                pageQuery(page, category.id(), "", ""), "/category/" + Html.segment(Templates.slug(category)),
                "这个分类下还没有文章", "发布到这里的文章会出现在这里。", category));
    }

    public String tag(String siteUrl, Visitor visitor, String name, int page) {
        List<Tag> tags = taxonomy.tags();
        Tag tag = byAliasOrName(tags, name, Tag::alias, Tag::name)
                .orElseThrow(() -> HttpException.notFound("没有找到这个标签", "它可能已经改名，或者地址写错了。"));
        String lead = tag.description() == null ? "" : tag.description().strip();
        return listing(siteUrl, visitor, taxonomy.categories(), new Listing("标签", tag.name(), lead,
                pageQuery(page, null, tag.name(), ""), "/tag/" + Html.segment(Templates.slug(tag)),
                "这个标签下还没有文章", "发布到这里的文章会出现在这里。", null));
    }

    public String search(String siteUrl, Visitor visitor, String keyword, int page) {
        String term = keyword.strip().replaceAll("\\s+", " ");
        if (term.length() > KEYWORD_LIMIT) {
            // The cut must not divide the two halves of one character, such as an emoji.
            int end = Character.isHighSurrogate(term.charAt(KEYWORD_LIMIT - 1)) ? KEYWORD_LIMIT - 1 : KEYWORD_LIMIT;
            term = term.substring(0, end).stripTrailing();
        }
        return listing(siteUrl, visitor, taxonomy.categories(),
                new Listing(SEARCH, term, "", pageQuery(page, null, "", term), "/search?q=" + Html.query(term),
                "没有找到相关文章", "换个关键词，或者从分类和标签里找找。", null));
    }

    public String article(String siteUrl, Visitor visitor, long id) {
        return article(siteUrl, visitor, id, "", "");
    }

    /** The article with what was said about it and what comes around it; see {@link Templates#article}. */
    String article(String siteUrl, Visitor visitor, long id, String draft, String problem) {
        Article article = articles.findPublished(id);
        List<Category> categories = taxonomy.categories();
        // The comments and the likes are read after the article is known to be published.
        List<Comment> discussion = comments.list(id);
        long count = likes.count(id);
        boolean liked = visitor.signedIn() && likes.hasLiked(visitor.user(), id);
        String body = templates.article(article, publishedOf(List.of(article)).get(article.id()),
                templates.neighbours(articles.findNeighbour(id, false).orElse(null),
                        articles.findNeighbour(id, true).orElse(null)),
                discussion, count, liked, visitor, draft, problem);
        return templates.document(new Templates.Frame(config.title(), article.title() + " · " + config.title(),
                Html.excerpt(article.content(), 160), "", categories, null, visitor, siteUrl + "/article/" + id), body);
    }

    /** The newest articles as a feed; see {@link Feed}. siteUrl is where the site is, without a slash at the end. */
    public String feed(String siteUrl) {
        List<Article> latest = articles.findPage(newest(1, FEED_SIZE), null).items();
        return Feed.xml(siteUrl, config.title(), config.description(), latest, publishedOf(latest));
    }

    /** What a crawler may list and where the sitemap is; see {@link Sitemap}. */
    public String robots(String siteUrl) {
        return """
                User-agent: *
                Disallow: /login
                Disallow: /register
                Disallow: /verify

                Sitemap: %s/sitemap.xml
                """.formatted(siteUrl);
    }

    /** The home page and every published article, for a search engine; see {@link Sitemap}. */
    public String sitemap(String siteUrl) {
        Sitemap sitemap = new Sitemap(siteUrl);
        sitemap.add("/", null);
        for (int page = 1; page <= Sitemap.PAGES; page++) {
            PageResult<Article> result = articles.findPage(newest(page, 100), null);
            // A page at a time, so that no list of identifiers grows with the blog.
            Map<Long, Instant> published = publishedOf(result.items());
            for (Article article : result.items()) {
                sitemap.add("/article/" + article.id(), lastChange(article, published.get(article.id())));
            }
            if (page >= result.totalPages()) {
                break;
            }
        }
        return sitemap.xml();
    }

    /** When an article last changed for a reader: the day of its last edit, or the day it was published before that. */
    private static Instant lastChange(Article article, Instant publishedAt) {
        Instant changed = article.updatedAt();
        return changed != null && (publishedAt == null || changed.isAfter(publishedAt)) ? changed : publishedAt;
    }

    /** The error page reads nothing but the account of whoever asks, so it can be built while the database is down. */
    public String error(Visitor visitor, int status, String title, String text) {
        return templates.document(new Templates.Frame(config.title(), title + " · " + config.title(), "", "",
                List.of(), null, visitor, ""), templates.error(status, title, text));
    }

    /** The settings of the site these pages are made for, which say who may sign up and where the site is. */
    SiteConfig config() {
        return config;
    }

    /** The sign-in page, which does not point at the sign-up form where there is none; see {@link SignUpMode}. */
    public String signIn(String secret, String back, String problem) {
        return templates.document(new Templates.Frame(config.title(), "登录 · " + config.title(),
                "登录后可以评论，也可以喜欢文章。", "", List.of(), null, Visitor.NONE, ""),
                templates.signIn(secret, back, problem,
                        config.signUp() == SignUpMode.CLOSED ? "现在暂时不开放注册。" : null));
    }

    /**
     * The sign-in page for an account whose address has not been confirmed yet, which says so and offers to send
     * the letter again. back is where the visitor was going.
     */
    public String signInUnconfirmed(String secret, String back) {
        return templates.document(new Templates.Frame(config.title(), "登录 · " + config.title(),
                "登录后可以评论，也可以喜欢文章。", "", List.of(), null, Visitor.NONE, ""),
                templates.signIn(secret, back, "这个账号还没有确认邮箱，确认之后才能登录。",
                        "还没收到确认邮件？<a href=\"/verify\">再发一封</a>"));
    }

    /** The sign-up page. The form asks for an address only where sign-up needs one confirmed; see {@link SignUpMode}. */
    public String signUp(String secret, String username, String problem) {
        return signUp(secret, username, "", problem);
    }

    /** The sign-up page. The address comes back with the username when the form is refused, as that does. */
    public String signUp(String secret, String username, String email, String problem) {
        return templates.document(new Templates.Frame(config.title(), "注册 · " + config.title(),
                "注册后可以评论，也可以喜欢文章。", "", List.of(), null, Visitor.NONE, ""),
                templates.signUp(secret, username, email, problem, config.signUp() == SignUpMode.VERIFIED));
    }

    /** The page that stands in for the sign-up form where sign-up is closed. */
    public String signUpClosed() {
        return templates.document(new Templates.Frame(config.title(), "注册 · " + config.title(),
                "现在暂时不开放注册。", "", List.of(), null, Visitor.NONE, ""), templates.signUpClosed());
    }

    /** What the page says of a link that confirms nothing: wrong, used already, or run out. */
    private static final String LINK_THAT_DID_NOT_WORK = "这个链接不对、已经用过，或者已经过期。如果刚刚已经点过确认，"
            + "现在就已经登录了，可以回首页；账号还没确认的话，填注册时用的邮箱再发一封。";

    /**
     * The page about the letter that confirms an address, with the form that asks for it again. problem says what
     * went wrong with the letter that was to be sent, and the address comes back when the form was refused.
     */
    public String verify(String secret, String email, String problem) {
        return verifyPage(templates.verify(secret, email, problem));
    }

    /** The page about the letter for a link that confirms nothing, which says so and offers to send it again. */
    public String verifyBadLink(String secret) {
        return verifyPage(templates.verify(secret, "", LINK_THAT_DID_NOT_WORK));
    }

    /**
     * The page a good link opens, with the one button that confirms the address and signs in. The button switches
     * accounts when the browser is signed in already.
     */
    public String confirmAddress(String secret, String token, boolean switchesAccount) {
        return verifyPage(templates.confirmAddress(secret, token, switchesAccount));
    }

    private String verifyPage(String body) {
        return templates.document(new Templates.Frame(config.title(), "确认邮箱 · " + config.title(),
                "打开确认邮件里的链接，点一下确认，账号就能用。", "", List.of(), null, Visitor.NONE, ""), body);
    }

    private String headingForHome() {
        return config.description().isEmpty() ? "文章" : config.description();
    }

    /**
     * A list of published articles, the latest published first. Every list is read as by someone without a role,
     * so the service keeps every other status out whatever the query asks for.
     */
    private String listing(String siteUrl, Visitor visitor, List<Category> categories, Listing listing) {
        PageResult<Article> result = articles.findPage(listing.query(), null);
        Map<Long, Instant> published = publishedOf(result.items());
        boolean search = listing.eyebrow().equals(SEARCH);
        String title = listing.home() ? config.title() : listing.heading() + " · " + config.title();
        String activeHref = listing.home() ? "/"
                : listing.category() == null ? null : "/category/" + Html.segment(Templates.slug(listing.category()));
        String count = (search ? "找到 " : "共 ") + result.total() + " 篇文章";
        Templates.Frame frame = new Templates.Frame(config.title(), title,
                listing.lead().isEmpty() ? config.description() : listing.lead(),
                search ? listing.query().keyword() : "", categories, activeHref, visitor,
                siteUrl + listing.canonical(result.page()));
        return templates.document(frame, templates.feed(
                templates.pageHeading(listing.eyebrow(), listing.heading(), listing.lead(), count),
                listOrEmpty(result, listing, published),
                templates.pagination(result.page(), result.totalPages(), listing.pagePrefix()),
                templates.sidebar(categories, listing.category(), taxonomy.tags())));
    }

    private String listOrEmpty(PageResult<Article> result, Listing listing, Map<Long, Instant> published) {
        if (!result.items().isEmpty()) {
            StringBuilder items = new StringBuilder("<ol class=\"article-list\">");
            for (Article article : result.items()) {
                items.append(templates.articleItem(article, published.get(article.id())));
            }
            return items.append("</ol>").toString();
        }
        if (result.total() > 0) {
            return templates.empty("这一页没有文章", "文章没有这么多页。", listing.pagePrefix() + "1", "回到第 1 页");
        }
        return templates.empty(listing.emptyTitle(), listing.emptyText(), null, "");
    }

    private static ArticleQuery pageQuery(int page, Long categoryId, String tag, String keyword) {
        return new ArticleQuery(keyword, null, categoryId, tag, null, page, PAGE_SIZE, ArticleQuery.SORT_PUBLISHED,
                true);
    }

    private static ArticleQuery newest(int page, int size) {
        return new ArticleQuery("", null, null, "", null, page, size, ArticleQuery.SORT_PUBLISHED, true);
    }

    /**
     * When each article was published: the time of its first approval or, for one that was never approved, its
     * creation. That is the time the lists, the feed, and the neighbours are ordered by.
     */
    private Map<Long, Instant> publishedOf(Collection<Article> shown) {
        Map<Long, Instant> published = new HashMap<>();
        for (Article article : shown) {
            published.put(article.id(), article.createdAt());
        }
        published.putAll(reviewEvents.firstApprovals(shown.stream().map(Article::id).toList()));
        return published;
    }

    /**
     * The entry whose alias is the text of the link, or else the one whose name is. Links are made from aliases,
     * so an alias wins over another entry that is merely named the same. An empty text finds nothing.
     */
    private static <T> Optional<T> byAliasOrName(List<T> entries, String text, Function<T, String> alias,
                                                 Function<T, String> name) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        for (Function<T, String> key : List.<Function<T, String>>of(alias, name)) {
            Optional<T> found = entries.stream().filter(each -> text.equals(key.apply(each))).findFirst();
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /** The page numbers to offer: the first and the last, two on each side of the current one, and 0 for a gap. */
    static List<Integer> pageNumbers(int current, int total) {
        List<Integer> shown = new ArrayList<>();
        shown.add(1);
        for (int page = current - 2; page <= current + 2; page++) {
            if (page > 1 && page < total) {
                shown.add(page);
            }
        }
        if (total > 1) {
            shown.add(total);
        }
        List<Integer> numbers = new ArrayList<>();
        int previous = 0;
        for (int number : shown) {
            if (number - previous > 1) {
                numbers.add(0);
            }
            numbers.add(number);
            previous = number;
        }
        return numbers;
    }

    /**
     * One list page: what is listed, how it is narrowed, and where it lives. path is its own address on this site,
     * with the words of a search in it; a further page adds its number to it.
     */
    private record Listing(String eyebrow, String heading, String lead, ArticleQuery query, String path,
                           String emptyTitle, String emptyText, Category category) {
        boolean home() {
            return eyebrow.isEmpty();
        }

        /** The address of a further page, as it goes into an href attribute, where the ampersand is written &amp;. */
        String pagePrefix() {
            return path + (path.contains("?") ? "&amp;page=" : "?page=");
        }

        /** The page's own address for a search engine, which needs no number on the first page. */
        String canonical(int page) {
            return page > 1 ? path + (path.contains("?") ? "&page=" : "?page=") + page : path;
        }
    }
}
