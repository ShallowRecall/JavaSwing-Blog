package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Image;
import com.zyproject.domain.PageResult;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.ArticleRepository;
import com.zyproject.repository.ImageRepository;
import com.zyproject.service.ArticleService;
import com.zyproject.service.ImageService;
import com.zyproject.service.TaxonomyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.SwingUtilities;
import java.awt.image.BufferedImage;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** A picture on the sheet, from the file that was chosen to the line in the text, on a sheet that is never shown. */
class ArticleEditorPictureTest {
    private static final User AUTHOR = new User(7, "author", "hash", EnumSet.of(Role.AUTHOR), true);
    private static final Article DRAFT = new Article(5, AUTHOR.id(), "草稿", "第一段。\n\n第二段。", ArticleStatus.DRAFT,
            null, Set.of(), null, null);
    /** The articles the sheet asks about: none are kept. */
    private static final ArticleService ARTICLES = new ArticleService(new ArticleRepository() {
        @Override
        public Optional<Article> findById(long id) {
            return Optional.empty();
        }

        @Override
        public PageResult<Article> search(ArticleQuery query) {
            return new PageResult<>(List.of(), 0, query.page(), query.pageSize());
        }

        @Override
        public Optional<Article> findNeighbour(long articleId, boolean newer) {
            return Optional.empty();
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
    });

    @TempDir
    Path dir;

    private final Pictures pictures = new Pictures();
    private ArticleEditorPanel sheet;

    @BeforeEach
    void build() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to build Swing components");
        new DefaultThemeProvider("flatlaf-light").install();
        sheet = onEdt(() -> new ArticleEditorPanel(AUTHOR, ARTICLES, new TaxonomyService(List::of, List::of),
                new ImageService(pictures), () -> { }));
    }

    @AfterEach
    void letThePictureGo() {
        pictures.release.countDown();
    }

    @Test
    void aFileBecomesALineOnTheSheetWhereTheCaretIs() throws Exception {
        File file = picture("holiday photo.png");
        onEdt(() -> {
            sheet.load(DRAFT);
            area().setCaretPosition(4);
        });

        onEdt(() -> sheet.putPicture(file));
        settled();

        assertEquals(List.of("holiday photo.png"), pictures.names);
        assertEquals("第一段。\n\n![holiday photo](/image/1)\n\n第二段。", text());
        // The caret is left on the empty line after the picture, where the writing goes on.
        String line = "![holiday photo](/image/1)";
        assertEquals(text().indexOf('\n', text().indexOf(line) + line.length()) + 1,
                onEdt(() -> area().getCaretPosition()));
    }

    @Test
    void theSheetWaitsWhileThePictureIsOnItsWay() throws Exception {
        pictures.held = true;
        File file = picture("lake.png");

        onEdt(() -> sheet.putPicture(file));
        assertTrue(pictures.entered.await(5, TimeUnit.SECONDS), "the picture never set off");
        onEdt(() -> {
            assertEquals("正在上传…", pictureButton().getText());
            assertFalse(pictureButton().isEnabled());
            assertFalse(area().isEditable());
            assertFalse(button("保存").isEnabled(), "nothing else may be done to the sheet meanwhile");
        });

        pictures.release.countDown();
        settled();

        assertEquals("插入图片", onEdt(this::pictureButton).getText());
        assertTrue(onEdt(() -> area().isEditable()));
        assertEquals("![lake](/image/1)\n\n", text());
    }

    @Test
    void aPictureThatIsRefusedIsSaidOnTheSheetAndNothingIsPutThere() throws Exception {
        File file = file("notes.png", "这不是图片。".getBytes(StandardCharsets.UTF_8));
        onEdt(() -> sheet.load(DRAFT));

        onEdt(() -> sheet.putPicture(file));
        settled();

        ProblemLabel problem = onEdt(() -> find(sheet, ProblemLabel.class));
        assertTrue(problem.complains());
        assertEquals("只支持 PNG、JPG 和 GIF 图片，请换一张。", problem.getText());
        assertEquals("第一段。\n\n第二段。", text());
        assertTrue(pictures.names.isEmpty());
    }

    @Test
    void aPictureIsNotPutOnAnotherArticleOpenedMeanwhile() throws Exception {
        pictures.held = true;
        File file = picture("lake.png");
        onEdt(() -> sheet.load(DRAFT));

        onEdt(() -> sheet.putPicture(file));
        assertTrue(pictures.entered.await(5, TimeUnit.SECONDS), "the picture never set off");
        onEdt(sheet::reset);
        pictures.release.countDown();
        settled();

        // It was kept, but it belongs to neither the article that was left nor the sheet that is empty now.
        assertEquals(List.of("lake.png"), pictures.names);
        assertEquals("", text());
    }

    /** Waits until the sheet is free again, which it is once its picture button is back. */
    private void settled() throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!onEdt(() -> pictureButton().isEnabled()) && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertTrue(onEdt(() -> pictureButton().isEnabled()), "the sheet is still waiting for the picture");
    }

    private EditorArea area() {
        return find(sheet, EditorArea.class);
    }

    /** The button that puts a picture on the sheet, called 插入图片 or 正在上传… while it waits. */
    private JButton pictureButton() {
        return find(sheet, JButton.class, button -> button.getText().equals("插入图片")
                || button.getText().equals("正在上传…"));
    }

    private JButton button(String text) {
        return find(sheet, JButton.class, button -> button.getText().equals(text));
    }

    private String text() throws Exception {
        return onEdt(() -> area().getText());
    }

    private File picture(String name) throws IOException {
        BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 30; y++) {
            for (int x = 0; x < 40; x++) {
                image.setRGB(x, y, x * 65537 + y * 257);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return file(name, out.toByteArray());
    }

    private File file(String name, byte[] bytes) throws IOException {
        Path file = dir.resolve(name);
        Files.write(file, bytes);
        return file.toFile();
    }

    private static void onEdt(Runnable work) throws Exception {
        SwingUtilities.invokeAndWait(work);
    }

    private static <T> T onEdt(Supplier<T> work) throws Exception {
        AtomicReference<T> held = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> held.set(work.get()));
        return held.get();
    }

    private static <T extends Component> T find(Container root, Class<T> type) {
        return find(root, type, null);
    }

    private static <T extends Component> T find(Container root, Class<T> type, Predicate<T> test) {
        for (Component component : root.getComponents()) {
            if (type.isInstance(component) && (test == null || test.test(type.cast(component)))) {
                return type.cast(component);
            }
            if (component instanceof Container container) {
                T found = find(container, type, test);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Keeps pictures in memory and numbers them as they come; a test may hold one on its way. */
    private static final class Pictures implements ImageRepository {
        final List<String> names = new ArrayList<>();
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        boolean held;

        @Override
        public Image save(Image image) {
            names.add(image.name());
            if (held) {
                entered.countDown();
                try {
                    release.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            return new Image(names.size(), image.name(), image.contentType(), image.content());
        }

        @Override
        public Optional<Image> findById(long id) {
            return Optional.empty();
        }
    }
}
