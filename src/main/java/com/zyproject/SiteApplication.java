package com.zyproject;

import com.zyproject.config.AppConfig;
import com.zyproject.db.Database;
import com.zyproject.jdbc.JdbcArticleRepository;
import com.zyproject.jdbc.JdbcCategoryRepository;
import com.zyproject.jdbc.JdbcCommentRepository;
import com.zyproject.jdbc.JdbcLikeRepository;
import com.zyproject.jdbc.JdbcTagRepository;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.TaxonomyService;
import com.zyproject.site.Assets;
import com.zyproject.site.SiteConfig;
import com.zyproject.site.SiteHandler;
import com.zyproject.site.SitePages;
import com.zyproject.site.SiteServer;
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
        Database database;
        try {
            appConfig = AppConfig.fromSystemProperties();
            siteConfig = SiteConfig.fromSystemProperties();
            database = Database.openAndMigrate(appConfig);
        } catch (RuntimeException failure) {
            System.err.println("无法启动网站：" + StartupError.message(failure));
            throw failure;
        }
        var dataSource = database.dataSource();
        SitePages pages = new SitePages(siteConfig,
                new ArticleService(new JdbcArticleRepository(dataSource)),
                new CommentService(new JdbcCommentRepository(dataSource)),
                new LikeService(new JdbcLikeRepository(dataSource)),
                new TaxonomyService(new JdbcCategoryRepository(dataSource), new JdbcTagRepository(dataSource)));
        // Each request holds at most one connection, so fewer workers than pool seats keeps every request served.
        int workers = Math.max(2, Math.min(8, appConfig.maxPoolSize()));
        SiteServer server;
        try {
            server = SiteServer.start(siteConfig, workers, new SiteHandler(pages, Assets.load()));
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
