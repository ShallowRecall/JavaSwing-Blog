package com.zyproject.site;

import com.zyproject.domain.Article;
import com.zyproject.domain.Category;
import com.zyproject.domain.Comment;
import com.zyproject.domain.Tag;

import java.time.Instant;
import java.time.Year;
import java.util.List;
import java.util.Locale;

/**
 * The HTML of the site. Stored text reaches these pieces only through {@link Html}, which escapes or encodes it,
 * so a title, a comment, or a search term can never become markup.
 */
final class Templates {
    private static final int EXCERPT_LENGTH = 140;

    private static final String BRAND_MARK = """
            <svg class="brand__mark" viewBox="0 0 64 64" width="28" height="28" aria-hidden="true" focusable="false">
            <defs><linearGradient id="brand-tile" x1="0" y1="0" x2="64" y2="64" gradientUnits="userSpaceOnUse">\
            <stop offset="0" stop-color="#5b73f2"/><stop offset="1" stop-color="#2e45bc"/></linearGradient></defs>
            <rect width="64" height="64" rx="17" fill="url(#brand-tile)"/>
            <path d="M32 54 17.5 38.5C10 30 13 15 32 10c19 5 22 20 14.5 28.5Z" fill="#fff"/>
            <path d="M32 55V31.5" stroke="#3450c4" stroke-width="2.6" stroke-linecap="round"/>
            <circle cx="32" cy="27" r="3.8" fill="#3450c4"/>
            </svg>""";
    private static final String SEARCH_ICON = """
            <svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" focusable="false">\
            <circle cx="7" cy="7" r="4.5" fill="none" stroke="currentColor" stroke-width="1.6"/>\
            <path d="M10.4 10.4 14 14" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>""";
    private static final String HEART_ICON = """
            <svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" focusable="false">\
            <path d="M8 13.4 3.5 8.9a3 3 0 0 1 4.2-4.3l.3.3.3-.3a3 3 0 0 1 4.2 4.3Z" fill="none" stroke="currentColor" \
            stroke-width="1.5" stroke-linejoin="round"/></svg>""";
    private static final String BACK_ICON = """
            <svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" focusable="false">\
            <path d="M9.5 3.5 5 8l4.5 4.5" fill="none" stroke="currentColor" stroke-width="1.6" \
            stroke-linecap="round" stroke-linejoin="round"/></svg>""";

    /** What every page shares, and what tells the pages apart. */
    record Frame(String siteTitle, String title, String description, String searchValue, List<Category> categories,
                 String activeHref) {
    }

    /** The text a category is reached by in a link: its alias, or its name when the alias is empty. */
    static String slug(Category category) {
        return category.alias() == null || category.alias().isBlank() ? category.name() : category.alias();
    }

    /** The text a tag is reached by in a link: its alias, or its name when the alias is empty. */
    static String slug(Tag tag) {
        return tag.alias() == null || tag.alias().isBlank() ? tag.name() : tag.alias();
    }

    static String author(Article article) {
        return article.authorName() == null || article.authorName().isBlank() ? "作者" : article.authorName();
    }

    /** The first character of a name, for the circle that stands in for a picture. */
    static String initial(String name) {
        if (name == null || name.isEmpty()) {
            return "?";
        }
        return new String(Character.toChars(name.codePointAt(0))).toUpperCase(Locale.ROOT);
    }

    String document(Frame frame, String body) {
        StringBuilder nav = new StringBuilder();
        for (Category category : frame.categories()) {
            String href = "/category/" + Html.segment(slug(category));
            nav.append("<a href=\"").append(href).append("\"").append(current(href, frame.activeHref())).append('>')
                    .append(Html.esc(category.name())).append("</a>");
        }
        String description = frame.description().isEmpty() ? ""
                : "<meta name=\"description\" content=\"" + Html.esc(Html.excerpt(frame.description(), 160)) + "\">";
        return """
                <!DOCTYPE html>
                <html lang="zh-CN">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%s</title>
                %s
                <meta name="color-scheme" content="light dark">
                <link rel="icon" href="/favicon.svg" type="image/svg+xml">
                <link rel="stylesheet" href="/static/site.css">
                </head>
                <body>
                <a class="skip" href="#main">跳到正文</a>
                <header class="site-header">
                <div class="wrap site-header__inner">
                <a class="brand" href="/">%s<span class="brand__name">%s</span></a>
                <nav class="site-nav" aria-label="分类">
                <a href="/"%s>首页</a>%s
                </nav>
                <form class="search" action="/search" method="get" role="search">
                <label class="visually-hidden" for="search">搜索文章</label>
                <input id="search" name="q" type="search" placeholder="搜索文章" value="%s" autocomplete="off">
                <button type="submit" aria-label="搜索">%s</button>
                </form>
                </div>
                </header>
                <main id="main" class="wrap site-main" tabindex="-1">
                %s
                </main>
                <footer class="site-footer"><div class="wrap"><p>© %d %s</p></div></footer>
                </body>
                </html>
                """.formatted(Html.esc(frame.title()), description, BRAND_MARK, Html.esc(frame.siteTitle()),
                current("/", frame.activeHref()), nav, Html.esc(frame.searchValue()), SEARCH_ICON, body,
                Year.now().getValue(), Html.esc(frame.siteTitle()));
    }

    /** The attributes that mark a link as the page the visitor is on; nothing for the other links. */
    private static String current(String href, String activeHref) {
        return href.equals(activeHref) ? " aria-current=\"page\"" : "";
    }

    String pageHeading(String eyebrow, String heading, String lead, String count) {
        String eyebrowHtml = eyebrow.isEmpty() ? ""
                : "<p class=\"page-heading__eyebrow\">" + Html.esc(eyebrow) + "</p>";
        String leadHtml = lead.isEmpty() ? "" : "<p class=\"page-heading__lead\">" + Html.esc(lead) + "</p>";
        return """
                <header class="page-heading">
                %s
                <h1 class="page-heading__title">%s</h1>
                %s
                <p class="page-heading__count">%s</p>
                </header>
                """.formatted(eyebrowHtml, Html.esc(heading), leadHtml, Html.esc(count));
    }

    /** A list of articles next to the navigation that narrows it. Either listOrEmpty is a list or an empty state. */
    String feed(String heading, String listOrEmpty, String pagination, String sidebar) {
        return """
                <div class="layout">
                <section class="feed" aria-label="文章">
                %s
                <div class="panel">
                %s
                </div>
                %s
                </section>
                %s
                </div>
                """.formatted(heading, listOrEmpty, pagination, sidebar);
    }

    String articleItem(Article article) {
        String excerpt = Html.excerpt(article.content(), EXCERPT_LENGTH);
        StringBuilder meta = new StringBuilder();
        if (article.category() != null) {
            meta.append("<a class=\"chip chip--category\" href=\"/category/").append(Html.segment(slug(article.category())))
                    .append("\">").append(Html.esc(article.category().name())).append("</a>");
        }
        for (Tag tag : article.tags()) {
            meta.append("<a class=\"chip\" href=\"/tag/").append(Html.segment(slug(tag))).append("\">")
                    .append(Html.esc(tag.name())).append("</a>");
        }
        if (meta.length() == 0) {
            meta.append("<span>").append(Html.esc(author(article))).append("</span>");
        }
        return """
                <li class="article-item">
                %s
                <div class="article-item__body">
                <h2 class="article-item__title"><a href="/article/%d">%s</a></h2>
                %s
                <p class="article-item__meta">%s</p>
                </div>
                </li>
                """.formatted(time("article-item__date", article.updatedAt(), Html.date(article.updatedAt())),
                article.id(), Html.esc(article.title()),
                excerpt.isEmpty() ? "" : "<p class=\"article-item__excerpt\">" + Html.esc(excerpt) + "</p>", meta);
    }

    /** A time element, or nothing at all for a record that has no date yet. */
    private static String time(String cssClass, Instant instant, String text) {
        return instant == null ? "<span class=\"" + cssClass + "\"></span>"
                : "<time class=\"" + cssClass + "\" datetime=\"" + instant + "\">" + Html.esc(text) + "</time>";
    }

    String empty(String title, String text, String href, String linkText) {
        String link = href == null ? "" : "<a class=\"button\" href=\"" + href + "\">" + Html.esc(linkText) + "</a>";
        return """
                <div class="empty">
                %s
                <p class="empty__title">%s</p>
                <p class="empty__text">%s</p>
                %s
                </div>
                """.formatted(BRAND_MARK.replace("brand__mark", "empty__mark").replace("brand-tile", "empty-tile"),
                Html.esc(title), Html.esc(text), link);
    }

    /** Links to the pages around the current one; nothing at all when everything fits on one page. */
    String pagination(int page, int totalPages, String pagePrefix) {
        if (totalPages <= 1) {
            return "";
        }
        StringBuilder out = new StringBuilder("<nav class=\"pagination\" aria-label=\"分页\">");
        out.append(page > 1 ? link(pagePrefix + (page - 1), "上一页", "pagination__side")
                : "<span class=\"pagination__side\" aria-disabled=\"true\">上一页</span>");
        for (int number : SitePages.pageNumbers(page, totalPages)) {
            if (number == 0) {
                out.append("<span class=\"pagination__gap\" aria-hidden=\"true\">…</span>");
            } else if (number == page) {
                out.append("<span class=\"pagination__page\" aria-current=\"page\">").append(number).append("</span>");
            } else {
                out.append(link(pagePrefix + number, Integer.toString(number), "pagination__page"));
            }
        }
        out.append(page < totalPages ? link(pagePrefix + (page + 1), "下一页", "pagination__side")
                : "<span class=\"pagination__side\" aria-disabled=\"true\">下一页</span>");
        return out.append("</nav>").toString();
    }

    private static String link(String href, String text, String cssClass) {
        return "<a class=\"" + cssClass + "\" href=\"" + href + "\">" + Html.esc(text) + "</a>";
    }

    String sidebar(List<Category> categories, Category active, List<Tag> tags) {
        StringBuilder out = new StringBuilder("<aside class=\"sidebar\">");
        if (!categories.isEmpty()) {
            out.append("""
                    <nav class="panel" aria-labelledby="sidebar-categories">
                    <h2 class="panel__title" id="sidebar-categories">分类</h2>
                    <ul class="panel__list">
                    """);
            for (Category category : categories) {
                String href = "/category/" + Html.segment(slug(category));
                boolean selected = active != null && active.id() == category.id();
                out.append("<li><a href=\"").append(href).append("\"")
                        .append(selected ? " aria-current=\"page\"" : "").append('>')
                        .append(Html.esc(category.name())).append("</a></li>");
            }
            out.append("</ul></nav>");
        }
        if (!tags.isEmpty()) {
            out.append("""
                    <nav class="panel" aria-labelledby="sidebar-tags">
                    <h2 class="panel__title" id="sidebar-tags">标签</h2>
                    <ul class="tag-cloud">
                    """);
            for (Tag tag : tags) {
                out.append("<li><a class=\"chip\" href=\"/tag/").append(Html.segment(slug(tag))).append("\">")
                        .append(Html.esc(tag.name())).append("</a></li>");
            }
            out.append("</ul></nav>");
        }
        return out.append("</aside>").toString();
    }

    String article(Article article, List<Comment> discussion, long likeCount) {
        Category category = article.category();
        String crumb = category == null ? "" : "<span class=\"crumbs__sep\" aria-hidden=\"true\">/</span>"
                + "<a href=\"/category/" + Html.segment(slug(category)) + "\">" + Html.esc(category.name()) + "</a>";
        String tags = article.tags().isEmpty() ? "" : tagList(article);
        String likeText = likeCount == 0 ? "还没有人喜欢" : likeCount + " 人喜欢";
        String comments = discussion.isEmpty() ? "<p class=\"comments__empty\">还没有评论。</p>"
                : commentList(discussion);
        return """
                <article class="article">
                <nav class="crumbs" aria-label="位置"><a href="/">首页</a>%s</nav>
                <h1 class="article__title">%s</h1>
                %s
                <hr class="article__rule">
                <div class="article__body">%s</div>
                <footer class="article__footer">
                %s
                <p class="likes">%s<span>%s</span></p>
                </footer>
                </article>
                <section class="comments" aria-labelledby="comments-title">
                <h2 class="comments__title" id="comments-title">评论<span class="comments__count">%d</span></h2>
                %s
                </section>
                <nav class="article-nav"><a href="/">%s<span>返回文章列表</span></a></nav>
                """.formatted(crumb, Html.esc(article.title()), articleMeta(article),
                Html.body(article.content()), tags, HEART_ICON, likeText, discussion.size(), comments, BACK_ICON);
    }

    /** Who wrote the article, when it was last changed, and how long it takes to read. */
    private static String articleMeta(Article article) {
        StringBuilder out = new StringBuilder("<p class=\"article__meta\"><span class=\"avatar\" aria-hidden=\"true\">")
                .append(Html.esc(initial(article.authorName()))).append("</span><span>")
                .append(Html.esc(author(article))).append("</span>");
        if (article.updatedAt() != null) {
            out.append("<span class=\"sep\" aria-hidden=\"true\">·</span>")
                    .append(time("article__time", article.updatedAt(), Html.date(article.updatedAt())));
        }
        return out.append("<span class=\"sep\" aria-hidden=\"true\">·</span><span>约 ")
                .append(Html.minutes(article.content())).append(" 分钟</span></p>").toString();
    }

    private static String tagList(Article article) {
        StringBuilder out = new StringBuilder("<ul class=\"tag-list\">");
        for (Tag tag : article.tags()) {
            out.append("<li><a class=\"chip\" href=\"/tag/").append(Html.segment(slug(tag))).append("\">")
                    .append(Html.esc(tag.name())).append("</a></li>");
        }
        return out.append("</ul>").toString();
    }

    private static String commentList(List<Comment> discussion) {
        StringBuilder out = new StringBuilder("<ol class=\"comment-list\">");
        for (Comment comment : discussion) {
            String name = comment.authorName() == null || comment.authorName().isBlank() ? "读者" : comment.authorName();
            out.append("""
                    <li class="comment">
                    <span class="avatar" aria-hidden="true">%s</span>
                    <div class="comment__body">
                    <p class="comment__meta"><strong>%s</strong>%s</p>
                    <p class="comment__content">%s</p>
                    </div>
                    </li>
                    """.formatted(Html.esc(initial(name)), Html.esc(name),
                    time("comment__time", comment.createdAt(), Html.dateTime(comment.createdAt())),
                    Html.esc(comment.content())));
        }
        return out.append("</ol>").toString();
    }

    String error(int status, String title, String text) {
        String home = status == 500 ? "" : "<a class=\"button\" href=\"/\">回到首页</a>";
        return """
                <section class="error panel">
                <p class="error__status">%d</p>
                <h1 class="error__title">%s</h1>
                <p class="error__text">%s</p>
                %s
                </section>
                """.formatted(status, Html.esc(title), Html.esc(text), home);
    }
}
