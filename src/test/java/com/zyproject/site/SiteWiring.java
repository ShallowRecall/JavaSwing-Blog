package com.zyproject.site;

import com.zyproject.mail.MailSender;
import com.zyproject.repository.EmailVerificationRepository;
import com.zyproject.repository.LimitRepository;
import com.zyproject.repository.ReviewEventRepository;
import com.zyproject.repository.SessionRepository;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.PasswordHasher;
import com.zyproject.service.ArticleService;
import com.zyproject.service.AuthService;
import com.zyproject.service.CommentService;
import com.zyproject.service.EmailVerification;
import com.zyproject.service.ImageService;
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
        return handler(config, articles, comments, likes, taxonomy, reviewEvents, users,
                new SiteFakes.Sessions(), new SiteFakes.Limits(), clock);
    }

    static SiteHandler handler(SiteConfig config, ArticleService articles, CommentService comments,
                               LikeService likes, TaxonomyService taxonomy, ReviewEventRepository reviewEvents,
                               UserRepository users, SessionRepository sessions, LimitRepository limits,
                               Supplier<Instant> clock) {
        return handler(config, articles, comments, likes, taxonomy, reviewEvents, users, sessions, limits, clock,
                null, null);
    }

    /**
     * With the links that confirm an address and the way its letter goes out, which sign-up needs where it asks
     * for an address; both null where it does not.
     */
    static SiteHandler handler(SiteConfig config, ArticleService articles, CommentService comments,
                               LikeService likes, TaxonomyService taxonomy, ReviewEventRepository reviewEvents,
                               UserRepository users, SessionRepository sessions, LimitRepository limits,
                               Supplier<Instant> clock, EmailVerificationRepository links, MailSender mailer) {
        AuthService accounts = new AuthService(users, new PasswordHasher(4));
        SitePages pages = new SitePages(config, articles, comments, likes, taxonomy, reviewEvents);
        Sessions signedIn = new Sessions(accounts, sessions, clock);
        VisitorActions actions = new VisitorActions(pages, accounts, articles, comments, likes, signedIn,
                new Throttle(limits, clock), links == null ? null : new EmailVerification(links, users, clock),
                mailer);
        return new SiteHandler(config, pages, Assets.load(), actions, signedIn);
    }

    /** The same site, which also answers with the pictures that images keeps. */
    static SiteHandler handler(SiteConfig config, ArticleService articles, CommentService comments,
                               LikeService likes, TaxonomyService taxonomy, ReviewEventRepository reviewEvents,
                               UserRepository users, SessionRepository sessions, LimitRepository limits,
                               ImageService images, Supplier<Instant> clock) {
        return handler(config, articles, comments, likes, taxonomy, reviewEvents, users, sessions, limits, clock)
                .withImages(images);
    }
}
