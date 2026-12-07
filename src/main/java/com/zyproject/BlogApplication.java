package com.zyproject;

import com.zyproject.config.AppConfig;
import com.zyproject.db.Database;
import com.zyproject.jdbc.JdbcArticleRepository;
import com.zyproject.jdbc.JdbcCategoryRepository;
import com.zyproject.jdbc.JdbcCommentRepository;
import com.zyproject.jdbc.JdbcImageRepository;
import com.zyproject.jdbc.JdbcLikeRepository;
import com.zyproject.jdbc.JdbcReviewEventRepository;
import com.zyproject.jdbc.JdbcTagRepository;
import com.zyproject.jdbc.JdbcUserRepository;
import com.zyproject.security.PasswordHasher;
import com.zyproject.service.ArticleService;
import com.zyproject.service.AuthService;
import com.zyproject.service.CommentService;
import com.zyproject.service.ImageService;
import com.zyproject.service.LikeService;
import com.zyproject.service.ModerationService;
import com.zyproject.service.TaxonomyService;
import com.zyproject.ui.DefaultThemeProvider;
import com.zyproject.ui.LoginFrame;
import com.zyproject.ui.MainFrame;
import com.zyproject.ui.StartupError;

import javax.swing.SwingUtilities;

/** Application composition root for the modernized desktop client. */
public final class BlogApplication {
    private BlogApplication() {
    }

    public static void main(String[] args) {
        Database database;
        try {
            AppConfig config = AppConfig.fromSystemProperties();
            new DefaultThemeProvider(config.uiTheme()).install();
            database = Database.openAndMigrate(config);
        } catch (RuntimeException failure) {
            SwingUtilities.invokeLater(() -> StartupError.show(failure));
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(database::close, "blog-database-shutdown"));

        var dataSource = database.dataSource();
        var userRepository = new JdbcUserRepository(dataSource);
        var articleRepository = new JdbcArticleRepository(dataSource);
        var commentRepository = new JdbcCommentRepository(dataSource);
        var imageRepository = new JdbcImageRepository(dataSource);
        var likeRepository = new JdbcLikeRepository(dataSource);
        var reviewRepository = new JdbcReviewEventRepository(dataSource);

        AuthService auth = new AuthService(userRepository, new PasswordHasher());
        ArticleService articles = new ArticleService(articleRepository);
        ModerationService moderation = new ModerationService(articleRepository, reviewRepository);
        CommentService comments = new CommentService(commentRepository);
        ImageService images = new ImageService(imageRepository);
        LikeService likes = new LikeService(likeRepository);
        TaxonomyService taxonomy = new TaxonomyService(new JdbcCategoryRepository(dataSource),
                new JdbcTagRepository(dataSource));

        SwingUtilities.invokeLater(() -> {
            LoginFrame login = new LoginFrame(auth, user -> {
                MainFrame frame = new MainFrame(user, articles, moderation, comments, likes, taxonomy, images);
                frame.setLocationRelativeTo(null);
                frame.setVisible(true);
            });
            login.setLocationRelativeTo(null);
            login.setVisible(true);
        });
    }
}
