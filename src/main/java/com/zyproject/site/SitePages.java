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
import com.zyproject.service.TaxonomyService;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * The pages a visitor can open. Everything is read through the services, so only published articles appear, and an
 * article that is not published is reported as missing.
 */
public final class SitePages {
    static final int PAGE_SIZE = 10;
    private static final int KEYWORD_LIMIT = 100;
    private static final String SEARCH = "搜索";

    private final SiteConfig config;
    private final ArticleService articles;
    private final CommentService comments;
    private final LikeService likes;
    private final TaxonomyService taxonomy;
    private final Templates templates = new Templates();

    public SitePages(SiteConfig config, ArticleService articles, CommentService comments, LikeService likes,
                     TaxonomyService taxonomy) {
        this.config = config;
        this.articles = articles;
        this.comments = comments;
        this.likes = likes;
        this.taxonomy = taxonomy;
    }

    public String home(Visitor visitor, int page) {
        return listing(visitor, taxonomy.categories(),
                new Listing("", headingForHome(), "", pageQuery(page, null, "", ""), "/?page=", "还没有文章",
                        "发布后的文章会出现在这里。", null));
    }

    /** The category is given by the alias its links carry, or else by its name; see {@link #byAliasOrName}. */
    public String category(Visitor visitor, String alias, int page) {
        List<Category> categories = taxonomy.categories();
        Category category = byAliasOrName(categories, alias, Category::alias, Category::name)
                .orElseThrow(() -> HttpException.notFound("没有找到这个分类", "它可能已经改名，或者地址写错了。"));
        String lead = category.description() == null ? "" : category.description().strip();
        return listing(visitor, categories, new Listing("分类", category.name(), lead,
                pageQuery(page, category.id(), "", ""), "/category/" + Html.segment(Templates.slug(category)) + "?page=",
                "这个分类下还没有文章", "发布到这里的文章会出现在这里。", category));
    }

    public String tag(Visitor visitor, String name, int page) {
        List<Tag> tags = taxonomy.tags();
        Tag tag = byAliasOrName(tags, name, Tag::alias, Tag::name)
                .orElseThrow(() -> HttpException.notFound("没有找到这个标签", "它可能已经改名，或者地址写错了。"));
        String lead = tag.description() == null ? "" : tag.description().strip();
        return listing(visitor, taxonomy.categories(), new Listing("标签", tag.name(), lead,
                pageQuery(page, null, tag.name(), ""), "/tag/" + Html.segment(Templates.slug(tag)) + "?page=",
                "这个标签下还没有文章", "发布到这里的文章会出现在这里。", null));
    }

    public String search(Visitor visitor, String keyword, int page) {
        String term = keyword.strip().replaceAll("\\s+", " ");
        if (term.length() > KEYWORD_LIMIT) {
            // The cut must not divide the two halves of one character, such as an emoji.
            int end = Character.isHighSurrogate(term.charAt(KEYWORD_LIMIT - 1)) ? KEYWORD_LIMIT - 1 : KEYWORD_LIMIT;
            term = term.substring(0, end).stripTrailing();
        }
        // The prefix ends up inside an href attribute, where the ampersand is written as &amp;.
        return listing(visitor, taxonomy.categories(), new Listing(SEARCH, term, "", pageQuery(page, null, "", term),
                "/search?q=" + Html.query(term) + "&amp;page=",
                "没有找到相关文章", "换个关键词，或者从分类和标签里找找。", null));
    }

    public String article(Visitor visitor, long id) {
        return article(visitor, id, "", "");
    }

    /** The article with what was said about it; see {@link Templates#article}. */
    String article(Visitor visitor, long id, String draft, String problem) {
        Article article = articles.findPublished(id);
        List<Category> categories = taxonomy.categories();
        // The comments and the likes are read after the article is known to be published.
        List<Comment> discussion = comments.list(id);
        long count = likes.count(id);
        boolean liked = visitor.signedIn() && likes.hasLiked(visitor.user(), id);
        String body = templates.article(article, discussion, count, liked, visitor, draft, problem);
        return templates.document(new Templates.Frame(config.title(), article.title() + " · " + config.title(),
                Html.excerpt(article.content(), 160), "", categories, null, visitor), body);
    }

    /** The error page reads nothing but the account of whoever asks, so it can be built while the database is down. */
    public String error(Visitor visitor, int status, String title, String text) {
        return templates.document(new Templates.Frame(config.title(), title + " · " + config.title(), "", "",
                List.of(), null, visitor), templates.error(status, title, text));
    }

    public String signIn(String secret, String back, String problem) {
        return templates.document(new Templates.Frame(config.title(), "登录 · " + config.title(),
                "登录后可以评论，也可以喜欢文章。", "", List.of(), null, Visitor.NONE),
                templates.signIn(secret, back, problem));
    }

    public String signUp(String secret, String username, String problem) {
        return templates.document(new Templates.Frame(config.title(), "注册 · " + config.title(),
                "注册后可以评论，也可以喜欢文章。", "", List.of(), null, Visitor.NONE),
                templates.signUp(secret, username, problem));
    }

    private String headingForHome() {
        return config.description().isEmpty() ? "文章" : config.description();
    }

    /**
     * A list of published articles, newest first. Every list is read as by someone without a role, so the service
     * keeps every other status out whatever the query asks for.
     */
    private String listing(Visitor visitor, List<Category> categories, Listing listing) {
        PageResult<Article> result = articles.findPage(listing.query(), null);
        boolean search = listing.eyebrow().equals(SEARCH);
        String title = listing.home() ? config.title() : listing.heading() + " · " + config.title();
        String activeHref = listing.home() ? "/"
                : listing.category() == null ? null : "/category/" + Html.segment(Templates.slug(listing.category()));
        String count = (search ? "找到 " : "共 ") + result.total() + " 篇文章";
        Templates.Frame frame = new Templates.Frame(config.title(), title,
                listing.lead().isEmpty() ? config.description() : listing.lead(),
                search ? listing.query().keyword() : "", categories, activeHref, visitor);
        return templates.document(frame, templates.feed(
                templates.pageHeading(listing.eyebrow(), listing.heading(), listing.lead(), count),
                listOrEmpty(result, listing), templates.pagination(result.page(), result.totalPages(), listing.pagePrefix()),
                templates.sidebar(categories, listing.category(), taxonomy.tags())));
    }

    private String listOrEmpty(PageResult<Article> result, Listing listing) {
        if (!result.items().isEmpty()) {
            StringBuilder items = new StringBuilder("<ol class=\"article-list\">");
            for (Article article : result.items()) {
                items.append(templates.articleItem(article));
            }
            return items.append("</ol>").toString();
        }
        if (result.total() > 0) {
            return templates.empty("这一页没有文章", "文章没有这么多页。", listing.pagePrefix() + "1", "回到第 1 页");
        }
        return templates.empty(listing.emptyTitle(), listing.emptyText(), null, "");
    }

    private static ArticleQuery pageQuery(int page, Long categoryId, String tag, String keyword) {
        return new ArticleQuery(keyword, null, categoryId, tag, null, page, PAGE_SIZE, "updated_at", true);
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

    /** One list page: what is listed, how it is narrowed, and where its further pages are. */
    private record Listing(String eyebrow, String heading, String lead, ArticleQuery query, String pagePrefix,
                           String emptyTitle, String emptyText, Category category) {
        boolean home() {
            return eyebrow.isEmpty();
        }
    }
}
