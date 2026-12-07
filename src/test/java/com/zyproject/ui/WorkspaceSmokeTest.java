package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Comment;
import com.zyproject.domain.Image;
import com.zyproject.domain.PageResult;
import com.zyproject.domain.ReviewEvent;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.ArticleRepository;
import com.zyproject.repository.CategoryRepository;
import com.zyproject.repository.CommentRepository;
import com.zyproject.repository.ImageRepository;
import com.zyproject.repository.LikeRepository;
import com.zyproject.repository.ReviewEventRepository;
import com.zyproject.repository.TagRepository;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.ImageService;
import com.zyproject.service.LikeService;
import com.zyproject.service.ModerationService;
import com.zyproject.service.TaxonomyService;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Builds the main window and the article dialog for every role, without showing either. */
class WorkspaceSmokeTest {
    /** Loads the detail dialog starts: comments, the like count, the viewer's own like, and the review note. */
    private static final int DETAIL_LOADS = 4;

    /** Counts the background loads the windows start, so the test can wait for them before disposing. */
    private static final AtomicInteger LOADS = new AtomicInteger();

    private static final ArticleRepository ARTICLE_STORE = new ArticleRepository() {
        @Override
        public Optional<Article> findById(long id) {
            return Optional.empty();
        }

        @Override
        public PageResult<Article> search(ArticleQuery query) {
            LOADS.incrementAndGet();
            return new PageResult<>(List.of(), 0, query.page(), query.pageSize());
        }

        @Override
        public Optional<Article> findNeighbour(long articleId, boolean newer) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Article save(Article article) {
            return article;
        }

        @Override
        public boolean update(Article article) {
            return true;
        }

        @Override
        public boolean updateStatus(long articleId, ArticleStatus expected, ArticleStatus next) {
            return true;
        }
    };

    private static final CommentRepository COMMENT_STORE = new CommentRepository() {
        @Override
        public Comment save(Comment comment) {
            return comment;
        }

        @Override
        public List<Comment> findByArticleId(long articleId) {
            LOADS.incrementAndGet();
            return List.of();
        }

        @Override
        public boolean delete(long commentId) {
            return true;
        }
    };

    private static final LikeRepository LIKE_STORE = new LikeRepository() {
        @Override
        public boolean exists(long articleId, long userId) {
            LOADS.incrementAndGet();
            return false;
        }

        @Override
        public boolean add(long articleId, long userId) {
            return true;
        }

        @Override
        public boolean remove(long articleId, long userId) {
            return true;
        }

        @Override
        public long count(long articleId) {
            LOADS.incrementAndGet();
            return 0;
        }
    };

    private static final ReviewEventRepository EVENT_STORE = new ReviewEventRepository() {
        @Override
        public boolean apply(ReviewEvent event, ArticleStatus expected, ArticleStatus next) {
            return true;
        }

        @Override
        public Optional<ReviewEvent> findLatest(long articleId) {
            LOADS.incrementAndGet();
            return Optional.empty();
        }

        @Override
        public Map<Long, Instant> firstApprovals(Collection<Long> articleIds) {
            throw new UnsupportedOperationException();
        }
    };

    private static final ArticleService ARTICLES = new ArticleService(ARTICLE_STORE);
    private static final ModerationService MODERATION = new ModerationService(ARTICLE_STORE, EVENT_STORE);
    private static final CommentService COMMENTS = new CommentService(COMMENT_STORE);
    private static final LikeService LIKES = new LikeService(LIKE_STORE);
    private static final TaxonomyService TAXONOMY = new TaxonomyService(List::of, List::of);
    /** Keeps a picture in memory and gives it the number 1, which is all the windows need of it. */
    private static final ImageService IMAGES = new ImageService(new ImageRepository() {
        @Override
        public Image save(Image image) {
            return new Image(1, image.name(), image.contentType(), image.content());
        }

        @Override
        public Optional<Image> findById(long id) {
            return Optional.empty();
        }
    });

    @Test
    void workspaceAndArticleDialogBuildForEveryRole() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build Swing windows");
        new DefaultThemeProvider("flatlaf-light").install();

        build(EnumSet.of(Role.READER), List.of("文章"), 1);
        build(EnumSet.of(Role.AUTHOR), List.of("文章", "写文章"), 1);
        build(EnumSet.of(Role.ADMIN), List.of("文章", "写文章", "内容审核"), 2);
    }

    /** listLoads is the number of article searches the role's panels start from their constructors. */
    private static void build(EnumSet<Role> roles, List<String> expectedPages, int listLoads) throws Exception {
        LOADS.set(0);
        User user = new User(1, "smoke", "hash", roles, true);
        boolean writes = roles.contains(Role.AUTHOR) || roles.contains(Role.ADMIN);
        int expectedLoads = listLoads + DETAIL_LOADS;
        MainFrame[] built = new MainFrame[1];
        SwingUtilities.invokeAndWait(() -> built[0] = new MainFrame(user, ARTICLES, MODERATION, COMMENTS, LIKES,
                TAXONOMY, IMAGES));
        MainFrame frame = built[0];

        Article article = new Article(1, 1, "smoke", "冒烟测试文章", "正文", ArticleStatus.PUBLISHED, null, null, null, null);
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(expectedPages, frame.pages());
            assertEquals(writes ? 1 : 0, buttonsNamed(frame, "插入图片"),
                    "only those who write articles get the button that inserts a picture");
            new ArticleDetailDialog(frame, user, article, ARTICLES, MODERATION, COMMENTS, LIKES, null).dispose();
        });
        theListFillsItsScrollArea(frame);

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (LOADS.get() < expectedLoads && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        // Each finished load posts its update to the event dispatch thread; flushing it lets those updates run
        // before the window goes away.
        SwingUtilities.invokeAndWait(() -> {
        });
        assertEquals(expectedLoads, LOADS.get());
        SwingUtilities.invokeAndWait(frame::dispose);
    }

    /**
     * A table is only as wide as the sum of its columns unless it follows its scroll area, which leaves a bare
     * strip at the right of the list that the rows do not reach.
     */
    private static void theListFillsItsScrollArea(MainFrame frame) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            frame.setSize(1200, 800);
            // A window lays its children out only once it has a peer; this gives it one without showing it.
            frame.addNotify();
            // A table that follows its scroll area is sized by its layout, which needs the window's.
            for (int pass = 0; pass < 4; pass++) {
                frame.validate();
            }
            DataTable table = table(frame);
            assertNotNull(table, "the article list has a table");
            table.doLayout();
            assertEquals(table.getParent().getWidth(), table.getWidth(), "the table is as wide as its scroll area");
            int others = 0;
            for (int index = 0; index < table.getColumnCount(); index++) {
                if (index != 1) {
                    others += table.getColumnModel().getColumn(index).getWidth();
                }
            }
            assertEquals(table.getWidth(), others + table.getColumnModel().getColumn(1).getWidth(),
                    "the title column takes the width the other columns leave");
        });
    }

    /** How many buttons under the container, at any depth, carry the text. */
    private static int buttonsNamed(Container container, String text) {
        int found = 0;
        for (Component child : container.getComponents()) {
            if (child instanceof JButton button && text.equals(button.getText())) {
                found++;
            }
            if (child instanceof Container nested) {
                found += buttonsNamed(nested, text);
            }
        }
        return found;
    }

    private static DataTable table(Container container) {
        for (Component child : container.getComponents()) {
            if (child instanceof DataTable found) {
                return found;
            }
            if (child instanceof Container nested) {
                DataTable deeper = table(nested);
                if (deeper != null) {
                    return deeper;
                }
            }
        }
        return null;
    }
}
