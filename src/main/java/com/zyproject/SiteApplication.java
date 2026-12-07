package com.zyproject;

import com.zyproject.config.AppConfig;
import com.zyproject.config.MailConfig;
import com.zyproject.db.Database;
import com.zyproject.jdbc.JdbcArticleRepository;
import com.zyproject.jdbc.JdbcCategoryRepository;
import com.zyproject.jdbc.JdbcCommentRepository;
import com.zyproject.jdbc.JdbcEmailVerificationRepository;
import com.zyproject.jdbc.JdbcImageRepository;
import com.zyproject.jdbc.JdbcLimitRepository;
import com.zyproject.jdbc.JdbcLikeRepository;
import com.zyproject.jdbc.JdbcReviewEventRepository;
import com.zyproject.jdbc.JdbcSessionRepository;
import com.zyproject.jdbc.JdbcTagRepository;
import com.zyproject.jdbc.JdbcUserRepository;
import com.zyproject.service.ArticleService;
import com.zyproject.service.AuthService;
import com.zyproject.service.CommentService;
import com.zyproject.service.EmailVerification;
import com.zyproject.service.ImageService;
import com.zyproject.service.LikeService;
import com.zyproject.service.TaxonomyService;
import com.zyproject.security.PasswordHasher;
import com.zyproject.mail.SmtpMailSender;
import com.zyproject.site.Assets;
import com.zyproject.site.Sessions;
import com.zyproject.site.SignUpMode;
import com.zyproject.site.SiteConfig;
import com.zyproject.site.SiteHandler;
import com.zyproject.site.SitePages;
import com.zyproject.site.SiteServer;
import com.zyproject.site.Throttle;
import com.zyproject.site.VisitorActions;
import com.zyproject.ui.StartupError;

import java.io.IOException;
import java.net.BindException;

/**
 * The public blog: the pages visitors read in a browser. It shares the database with the desktop client, which
 * stays where articles are written and reviewed. Stop it with Ctrl+C.
 */
public final class SiteApplication {
    private SiteApplication() {
    }

    public static void main(String[] args) {
        AppConfig appConfig;
        SiteConfig siteConfig;
        MailConfig mail;
        Database database;
        try {
            appConfig = AppConfig.fromSystemProperties();
            siteConfig = SiteConfig.fromSystemProperties();
            mail = MailConfig.fromSystemProperties();
            // Said before anything is opened, so that a site that cannot send its letters never starts.
            if (siteConfig.signUp() == SignUpMode.VERIFIED) {
                mail.requireForSignUp();
                siteConfig.requireUrlForSignUp();
            }
            database = Database.openAndMigrate(appConfig);
        } catch (RuntimeException failure) {
            System.err.println("无法启动网站：" + StartupError.message(failure));
            throw failure;
        }
        var dataSource = database.dataSource();
        JdbcUserRepository userRepository = new JdbcUserRepository(dataSource);
        AuthService accounts = new AuthService(userRepository, new PasswordHasher());
        ArticleService articles = new ArticleService(new JdbcArticleRepository(dataSource));
        CommentService comments = new CommentService(new JdbcCommentRepository(dataSource));
        LikeService likes = new LikeService(new JdbcLikeRepository(dataSource));
        ImageService images = new ImageService(new JdbcImageRepository(dataSource));
        SitePages pages = new SitePages(siteConfig, articles, comments, likes,
                new TaxonomyService(new JdbcCategoryRepository(dataSource), new JdbcTagRepository(dataSource)),
                new JdbcReviewEventRepository(dataSource));
        Sessions sessions = new Sessions(accounts, new JdbcSessionRepository(dataSource));
        // Where sign-up asks for an address, its confirmation is kept in the database and the letter goes out
        // through the mail server that was configured; anywhere else there is nothing to confirm.
        VisitorActions actions = new VisitorActions(pages, accounts, articles, comments, likes, sessions,
                new Throttle(new JdbcLimitRepository(dataSource)),
                new EmailVerification(new JdbcEmailVerificationRepository(dataSource), userRepository),
                siteConfig.signUp() == SignUpMode.VERIFIED ? new SmtpMailSender(mail) : null);
        // Each request holds at most one connection, so fewer workers than pool seats keeps every request served.
        int workers = Math.max(2, Math.min(8, appConfig.maxPoolSize()));
        SiteServer server;
        try {
            server = SiteServer.start(siteConfig, workers,
                    new SiteHandler(siteConfig, pages, Assets.load(), actions, sessions, images));
        } catch (BindException failure) {
            database.close();
            System.err.println("无法启动网站：端口 " + siteConfig.port() + " 已经被占用。换一个端口再试，"
                    + "例如 -Dblog.site.port=" + (siteConfig.port() == 8080 ? 8081 : 8080) + "。");
            throw new IllegalStateException("The site cannot listen on port " + siteConfig.port(), failure);
        } catch (IOException failure) {
            database.close();
            System.err.println("无法启动网站：无法监听 " + siteConfig.bindAddress() + ":" + siteConfig.port()
                    + "。请检查 BLOG_SITE_BIND 和 BLOG_SITE_PORT。");
            throw new IllegalStateException("The site cannot listen on " + siteConfig.bindAddress() + ":"
                    + siteConfig.port(), failure);
        }
        System.out.println("网站已启动：" + server.url() + "（按 Ctrl+C 停止）");
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.close();
            database.close();
        }, "blog-site-shutdown"));
        try {
            // The workers are daemon threads, so the main thread has to stay alive for as long as the site runs.
            Thread.currentThread().join();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }
}
