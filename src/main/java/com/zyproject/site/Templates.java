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
    private static final String HEART = """
            <svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" focusable="false">\
            <path d="M8 13.4 3.5 8.9a3 3 0 0 1 4.2-4.3l.3.3.3-.3a3 3 0 0 1 4.2 4.3Z" fill="none"
            stroke="currentColor" stroke-width="1.5" stroke-linejoin="round"/></svg>""";
    private static final String HEART_FILLED = """
            <svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" focusable="false">\
            <path d="M8 13.4 3.5 8.9a3 3 0 0 1 4.2-4.3l.3.3.3-.3a3 3 0 0 1 4.2 4.3Z" fill="currentColor"/></svg>""";
    private static final String BACK_ICON = """
            <svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" focusable="false">\
            <path d="M9.5 3.5 5 8l4.5 4.5" fill="none" stroke="currentColor" stroke-width="1.6"
            stroke-linecap="round" stroke-linejoin="round"/></svg>""";

    /** What every page shares, what tells the pages apart, and who is asking for it. */
    /**
     * canonical is the page's own whole address, which tells a search engine which spelling of it to list. A page
     * without one is a page for a visitor only, such as a way in or an error, and is kept out of the listings.
     */
    record Frame(String siteTitle, String title, String description, String searchValue, List<Category> categories,
                 String activeHref, Visitor visitor, String canonical) {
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
        String listed = frame.canonical().isEmpty() ? "<meta name=\"robots\" content=\"noindex\">"
                : "<link rel=\"canonical\" href=\"" + Html.esc(frame.canonical()) + "\">";
        return """
                <!DOCTYPE html>
                <html lang="zh-CN">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%s</title>
                %s
                %s
                <meta name="color-scheme" content="light dark">
                <link rel="icon" href="/favicon.svg" type="image/svg+xml">
                <link rel="icon" href="/favicon.png" type="image/png" sizes="64x64">
                <link rel="alternate" type="application/rss+xml" title="%s" href="/feed.xml">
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
                %s
                </div>
                </header>
                <main id="main" class="wrap site-main" tabindex="-1">
                %s
                </main>
                <footer class="site-footer"><div class="wrap"><p>© %d %s · <a href="/feed.xml">订阅</a></p></div>
                </footer>
                </body>
                </html>
                """.formatted(Html.esc(frame.title()), description, listed, Html.esc(frame.siteTitle()), BRAND_MARK,
                Html.esc(frame.siteTitle()), current("/", frame.activeHref()), nav, Html.esc(frame.searchValue()),
                SEARCH_ICON, account(frame.visitor()), body, Year.now().getValue(), Html.esc(frame.siteTitle()));
    }

    /** The attributes that mark a link as the page the visitor is on; nothing for the other links. */
    private static String current(String href, String activeHref) {
        return href.equals(activeHref) ? " aria-current=\"page\"" : "";
    }

    /** A way in for a visitor without an account; who is signed in, and their way out. */
    private static String account(Visitor visitor) {
        if (!visitor.signedIn()) {
            return "<a class=\"account__in\" href=\"/login\">登录</a>";
        }
        String name = Html.esc(visitor.user().username());
        return """
                <div class="account">
                <span class="account__who"><span class="avatar" aria-hidden="true">%s</span>\
                <span class="account__name">%s</span></span>
                <form action="/logout" method="post">
                <input type="hidden" name="csrf" value="%s">
                <button type="submit">退出</button>
                </form>
                </div>
                """.formatted(Html.esc(initial(visitor.user().username())), name, Html.esc(visitor.csrf()));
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

    /** An article in a list, dated by the day it was published. */
    String articleItem(Article article, Instant publishedAt) {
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
                """.formatted(time("article-item__date", publishedAt, Html.date(publishedAt)),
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

    /**
     * An article with what was said about it and the articles around it; publishedAt is when it was published and
     * neighbours comes from {@link #neighbours}. When a comment was refused, draft is what was typed and problem
     * says why, so that the visitor can change it and send it again.
     */
    String article(Article article, Instant publishedAt, String neighbours, List<Comment> discussion, long likeCount,
                   boolean liked, Visitor visitor, String draft, String problem) {
        Category category = article.category();
        String crumb = category == null ? "" : "<span class=\"crumbs__sep\" aria-hidden=\"true\">/</span>"
                + "<a href=\"/category/" + Html.segment(slug(category)) + "\">" + Html.esc(category.name()) + "</a>";
        String tags = article.tags().isEmpty() ? "" : tagList(article);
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
                %s
                </footer>
                </article>
                %s
                <section class="comments" aria-labelledby="comments-title">
                <h2 class="comments__title" id="comments-title">评论<span class="comments__count">%d</span></h2>
                %s
                %s
                </section>
                <nav class="article-nav"><a href="/">%s<span>返回文章列表</span></a></nav>
                """.formatted(crumb, Html.esc(article.title()), articleMeta(article, publishedAt),
                Html.body(article.content()), tags, likes(article.id(), likeCount, liked, visitor), neighbours,
                discussion.size(), commentForm(article.id(), visitor, draft, problem), comments, BACK_ICON);
    }

    /**
     * Links to the article published just before this one and the one published just after it. Either is missing at
     * an end of the blog, and its place is kept so that each stays on its own side.
     */
    String neighbours(Article older, Article newer) {
        if (older == null && newer == null) {
            return "";
        }
        return """
                <nav class="article-neighbours" aria-label="相邻的文章">
                %s
                %s
                </nav>
                """.formatted(neighbour(older, "上一篇", "prev"), neighbour(newer, "下一篇", "next"));
    }

    private static String neighbour(Article article, String direction, String relation) {
        return article == null ? "<span class=\"neighbour neighbour--none\" aria-hidden=\"true\"></span>"
                : """
                <a class="neighbour" href="/article/%d" rel="%s">
                <span class="neighbour__direction">%s</span>
                <span class="neighbour__title">%s</span>
                </a>
                """.formatted(article.id(), relation, direction, Html.esc(article.title()));
    }

    /**
     * Who wrote the article, when it was published, when it was last changed if that was later, and how long it
     * takes to read.
     */
    private static String articleMeta(Article article, Instant publishedAt) {
        StringBuilder out = new StringBuilder("<p class=\"article__meta\"><span class=\"avatar\" aria-hidden=\"true\">")
                .append(Html.esc(initial(article.authorName()))).append("</span><span>")
                .append(Html.esc(author(article))).append("</span>");
        String divider = "<span class=\"sep\" aria-hidden=\"true\">·</span>";
        String publishedDay = publishedAt == null ? null : Html.date(publishedAt);
        if (publishedDay != null) {
            out.append(divider).append(time("article__time", publishedAt, "发布于 " + publishedDay));
        }
        // A change is named only when it was made after publishing and on a later day: the page shows days, and
        // an edit on the day of publishing is part of publishing. The last change is often older than the
        // approval, because an article is written before it is reviewed.
        String changedDay = article.updatedAt() == null ? null : Html.date(article.updatedAt());
        if (changedDay != null && (publishedAt == null || article.updatedAt().isAfter(publishedAt))
                && !changedDay.equals(publishedDay)) {
            out.append(divider).append(time("article__time", article.updatedAt(), "更新于 " + changedDay));
        }
        return out.append(divider).append("<span>约 ")
                .append(Html.minutes(article.content())).append(" 分钟</span></p>").toString();
    }

    /** How many like the article and, for a signed-in visitor, a button to join them or to step back. */
    private static String likes(long id, long count, boolean liked, Visitor visitor) {
        String text = count == 0 ? "还没有人喜欢" : count + " 人喜欢";
        if (!visitor.signedIn()) {
            return "<p class=\"likes\">" + HEART + "<span>" + text + "</span></p>";
        }
        return """
                <form class="likes" action="/article/%d/like" method="post">
                <input type="hidden" name="csrf" value="%s">
                <button class="likes__button" type="submit" aria-pressed="%s">%s<span>%s</span></button>
                <span>%s</span>
                </form>
                """.formatted(id, Html.esc(visitor.csrf()), liked, liked ? HEART_FILLED : HEART,
                liked ? "已喜欢" : "喜欢", text);
    }

    /** Where a signed-in visitor writes a comment; for anybody else, a way to sign in and come straight back. */
    private static String commentForm(long id, Visitor visitor, String draft, String problem) {
        if (!visitor.signedIn()) {
            return "<p class=\"comments__join\">登录后可以评论。<a href=\"/login?back="
                    + Html.query("/article/" + id) + "\">登录</a></p>";
        }
        String trouble = problem.isEmpty() ? ""
                : "<p class=\"problem\" id=\"comment-problem\" role=\"alert\">" + Html.esc(problem) + "</p>";
        return """
                <form class="comment-form" action="/article/%d/comments" method="post">
                <input type="hidden" name="csrf" value="%s">
                <div class="field">
                <label for="comment">写下评论</label>
                <textarea id="comment" name="content" rows="4" maxlength="2000" required%s>%s</textarea>
                </div>
                %s
                <div class="comment-form__actions">
                <span class="comment-form__as">以 <strong>%s</strong> 的身份发表</span>
                <button class="button" type="submit">发表评论</button>
                </div>
                </form>
                """.formatted(id, Html.esc(visitor.csrf()), problem.isEmpty() ? "" : " aria-describedby=\"comment-problem\"",
                Html.esc(draft), trouble, Html.esc(visitor.user().username()));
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

    /** A page to sign in by. back is where the visitor was going, and secret is repeated in the form. */
    String signIn(String secret, String back, String problem) {
        return signIn(secret, back, problem, null);
    }

    /**
     * A page to sign in by. Besides the problem, trouble is HTML that goes under the form and says what can be
     * done about it, such as asking again for the letter that confirms an address.
     */
    String signIn(String secret, String back, String problem, String trouble) {
        return gate("登录", "登录后可以评论，也可以喜欢文章。", "/login", secret, problem, """
                <input type="hidden" name="back" value="%s">
                <div class="field">
                <label for="username">用户名</label>
                <input id="username" name="username" type="text" autocomplete="username" autocapitalize="none"
                spellcheck="false" required>
                </div>
                <div class="field">
                <label for="password">密码</label>
                <input id="password" name="password" type="password" autocomplete="current-password" required>
                </div>
                """.formatted(Html.esc(back)), trouble == null ? "还没有账号？<a href=\"/register\">注册</a>" : trouble);
    }

    /** The page of a site where nobody signs up by themselves for now. */
    String signUpClosed() {
        return """
                <section class="gate panel">
                <h1 class="gate__title">注册</h1>
                <p class="gate__lead">现在暂时不开放注册。已经有账号的可以直接登录。</p>
                <p class="gate__aside"><a class="button" href="/login">登录</a></p>
                </section>
                """;
    }

    /** A page to sign up by where no address is asked for; see the one below. */
    String signUp(String secret, String username, String problem) {
        return signUp(secret, username, "", problem, false);
    }

    /**
     * A page to sign up by. The username and the address come back when the form is refused; the passwords never
     * do. With asksAddress the form also asks for an address to mail the confirmation to.
     */
    String signUp(String secret, String username, String email, String problem, boolean asksAddress) {
        return gate("注册", asksAddress
                        ? "注册后可以评论，也可以喜欢文章。我们先给邮箱发一封确认信，打开里面的链接、点一下确认，"
                        + "账号才能用。"
                        : "注册后可以评论，也可以喜欢文章。",
                "/register", secret, problem, """
                <div class="field">
                <label for="username">用户名</label>
                <input id="username" name="username" type="text" value="%s" autocomplete="username"
                autocapitalize="none" spellcheck="false" maxlength="32" required aria-describedby="username-hint">
                <p class="field__hint" id="username-hint">2 到 32 个字，以字母或汉字开头。</p>
                </div>
                %s
                <div class="field">
                <label for="password">密码</label>
                <input id="password" name="password" type="password" autocomplete="new-password" minlength="8"
                required aria-describedby="password-hint">
                <p class="field__hint" id="password-hint">至少 8 位。</p>
                </div>
                <div class="field">
                <label for="confirm">再输一次密码</label>
                <input id="confirm" name="confirm" type="password" autocomplete="new-password" minlength="8" required>
                </div>
                """.formatted(Html.esc(username), asksAddress ? addressField(email) : ""),
                "已经有账号？<a href=\"/login\">登录</a>");
    }

    private static String addressField(String email) {
        return """
                <div class="field">
                <label for="email">邮箱</label>
                <input id="email" name="email" type="email" value="%s" maxlength="254" required autocomplete="email"
                aria-describedby="email-hint">
                <p class="field__hint" id="email-hint">只用来收确认邮件，不会显示在网站上。</p>
                </div>
                """.formatted(Html.esc(email));
    }

    /**
     * The page that tells of the letter which confirms an address, with the form to ask for it again. problem
     * says what went wrong with the link that was opened or with the letter that was to be sent, and the address
     * comes back when the form was refused.
     */
    String verify(String secret, String email, String problem) {
        return """
                <section class="gate panel">
                <h1 class="gate__title">确认邮箱</h1>
                <p class="gate__lead">注册时填的邮箱会收到一封确认邮件，打开里面的链接，再点页面上的按钮，账号就能用了。
                链接发出后 24 小时内有效。</p>
                %s
                <form class="gate__form" action="/verify" method="post">
                <input type="hidden" name="csrf" value="%s">
                %s
                <button class="button" type="submit">再发一封</button>
                </form>
                <p class="gate__aside">没收到的话，看看垃圾邮件夹，或者填注册时用的邮箱再发一封。</p>
                </section>
                """.formatted(problem.isEmpty() ? "" : "<p class=\"problem\" role=\"alert\">" + Html.esc(problem)
                + "</p>", Html.esc(secret), addressField(email));
    }

    /**
     * The page a good link opens: one button, which confirms the address and signs the browser in. The token
     * travels in the form rather than being used by the page itself, so that a mail program looking at the link
     * before its reader does uses nothing up. The button switches accounts when the browser is signed in already.
     */
    String confirmAddress(String secret, String token, boolean switchesAccount) {
        return """
                <section class="gate panel">
                <h1 class="gate__title">确认邮箱</h1>
                <p class="gate__lead">链接是对的。点下面的按钮，确认邮箱并登录。</p>
                <form class="gate__form" action="/verify" method="post">
                <input type="hidden" name="csrf" value="%s">
                <input type="hidden" name="token" value="%s">
                <button class="button" type="submit">确认邮箱并登录</button>
                </form>
                <p class="gate__aside">%s</p>
                </section>
                """.formatted(Html.esc(secret), Html.esc(token), switchesAccount
                ? "这个浏览器现在登录的账号，会被换成这次确认的账号。不是你注册的，关掉这个页面就行。"
                : "不是你注册的？关掉这个页面就行，账号不会启用。");
    }

    private String gate(String title, String lead, String action, String secret, String problem, String fields,
                        String other) {
        String trouble = problem.isEmpty() ? "" : "<p class=\"problem\" role=\"alert\">" + Html.esc(problem) + "</p>";
        return """
                <section class="gate panel">
                <h1 class="gate__title">%s</h1>
                <p class="gate__lead">%s</p>
                %s
                <form class="gate__form" action="%s" method="post">
                <input type="hidden" name="csrf" value="%s">
                %s
                <button class="button" type="submit">%s</button>
                </form>
                <p class="gate__aside">%s</p>
                </section>
                """.formatted(Html.esc(title), Html.esc(lead), trouble, action, Html.esc(secret), fields,
                Html.esc(title), other);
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
