package com.zyproject.site;

import com.zyproject.repository.ReviewEventRepository;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.PasswordHasher;
import com.zyproject.service.ArticleService;
import com.zyproject.service.AuthService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.TaxonomyService;

import java.time.Instant;
import java.util.function.Supplier;

/** Wires the site over the repositories a test gives, the way SiteApplication does over the real ones. */
final class SiteWiring {
    private SiteWiring() {
    }

    /** Hashing at the cheapest cost the tests may use, so that signing in and up stay quick. */
    static SiteHandler handler(SiteConfig config, ArticleService articles, CommentService comments,
                               LikeService likes, TaxonomyService taxonomy, UserRepository users,
                               Supplier<Instant> clock) {
        return handler(config, articles, comments, likes, taxonomy, new SiteFakes.ReviewEvents(), users, clock);
    }

    static SiteHandler handler(SiteConfig config, ArticleService articles, CommentService comments,
                               LikeService likes, TaxonomyService taxonomy, ReviewEventRepository reviewEvents,
                               UserRepository users, Supplier<Instant> clock) {
        AuthService accounts = new AuthService(users, new PasswordHasher(4));
        SitePages pages = new SitePages(config, articles, comments, likes, taxonomy, reviewEvents);
        Sessions sessions = new Sessions(accounts, clock);
        VisitorActions actions = new VisitorActions(pages, accounts, articles, comments, likes, sessions,
                new Throttle(clock));
        return new SiteHandler(config, pages, Assets.load(), actions, sessions);
    }
}
