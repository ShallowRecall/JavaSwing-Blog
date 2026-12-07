package com.zyproject.service;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.PageResult;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.ArticleRepository;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

public final class ArticleService {
    /** Authors revise drafts and offline articles; pending and published ones are locked. */
    private static final Set<ArticleStatus> AUTHOR_EDITABLE = EnumSet.of(ArticleStatus.DRAFT, ArticleStatus.OFFLINE);

    private final ArticleRepository articles;

    public ArticleService(ArticleRepository articles) {
        this.articles = articles;
    }

    /** Readers only ever see published articles. Authors additionally see every state of their own articles. */
    public PageResult<Article> findPage(ArticleQuery query, User viewer) {
        ArticleQuery effective = query == null ? ArticleQuery.firstPage() : query;
        boolean admin = viewer != null && viewer.hasRole(Role.ADMIN);
        boolean ownArticles = viewer != null && viewer.hasRole(Role.AUTHOR)
                && effective.authorId() != null && effective.authorId() == viewer.id();
        if (!admin && !ownArticles) {
            effective = effective.withStatus(ArticleStatus.PUBLISHED);
        }
        return articles.search(effective);
    }

    /** The article a visitor opens. One that is not published is reported as missing, so nothing leaks about it. */
    public Article findPublished(long id) {
        Article article = articles.findById(id).orElseThrow(() -> new NotFoundException("文章不存在"));
        if (article.status() != ArticleStatus.PUBLISHED) {
            throw new NotFoundException("文章不存在");
        }
        return article;
    }

    /**
     * The published article published just after ({@code newer}) or just before the given one, which only a
     * published article ever has; see {@link ArticleRepository#findNeighbour}.
     */
    public Optional<Article> findNeighbour(long articleId, boolean newer) {
        return articles.findNeighbour(articleId, newer);
    }

    public boolean canEdit(User viewer, Article article) {
        if (viewer == null || article == null) {
            return false;
        }
        if (viewer.hasRole(Role.ADMIN)) {
            return true;
        }
        return viewer.hasRole(Role.AUTHOR) && article.authorId() == viewer.id()
                && AUTHOR_EDITABLE.contains(article.status());
    }

    public boolean canSubmit(User actor, Article article) {
        if (actor == null || article == null || article.status() != ArticleStatus.DRAFT) {
            return false;
        }
        return actor.hasRole(Role.ADMIN)
                || (actor.hasRole(Role.AUTHOR) && article.authorId() == actor.id());
    }

    /**
     * Creates a draft, or updates an existing article after checking ownership and status on the stored row.
     * Author edits become drafts again; administrator edits keep the stored status.
     */
    public Article save(User actor, Article article) {
        requireAuthor(actor);
        if (article.id() <= 0) {
            return articles.save(new Article(0, actor.id(), null, article.title(), article.content(),
                    ArticleStatus.DRAFT, article.category(), article.tags(), null, null));
        }
        Article stored = stored(article.id());
        ArticleStatus status;
        if (actor.hasRole(Role.ADMIN)) {
            status = stored.status();
        } else {
            if (stored.authorId() != actor.id()) {
                throw new AuthorizationException("作者只能编辑自己的文章");
            }
            if (!AUTHOR_EDITABLE.contains(stored.status())) {
                throw new BusinessRuleException(switch (stored.status()) {
                    case PENDING_REVIEW -> "文章正在审核中，不能编辑";
                    case PUBLISHED -> "已发布的文章不能编辑";
                    default -> "当前状态的文章不能编辑";
                });
            }
            status = ArticleStatus.DRAFT;
        }
        if (!articles.update(new Article(stored.id(), stored.authorId(), stored.authorName(), article.title(),
                article.content(), status, article.category(), article.tags(), stored.createdAt(),
                stored.updatedAt()))) {
            throw new NotFoundException("文章不存在");
        }
        return stored(stored.id());
    }

    public void submitForReview(User actor, long articleId) {
        requireAuthor(actor);
        Article article = stored(articleId);
        if (!canSubmit(actor, article)) {
            if (actor.hasRole(Role.ADMIN) || article.authorId() == actor.id()) {
                throw new BusinessRuleException("只有草稿可以提交审核");
            }
            throw new AuthorizationException("作者只能提交自己的文章");
        }
        if (!articles.updateStatus(articleId, ArticleStatus.DRAFT, ArticleStatus.PENDING_REVIEW)) {
            throw new BusinessRuleException("文章状态已变更，请刷新后重试");
        }
    }

    private Article stored(long id) {
        return articles.findById(id).orElseThrow(() -> new NotFoundException("文章不存在"));
    }

    private static void requireAuthor(User user) {
        if (user == null || (!user.hasRole(Role.AUTHOR) && !user.hasRole(Role.ADMIN))) {
            throw new AuthorizationException("需要作者权限");
        }
    }
}
