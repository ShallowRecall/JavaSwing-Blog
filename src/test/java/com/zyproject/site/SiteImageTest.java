package com.zyproject.site;

import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Category;
import com.zyproject.domain.Image;
import com.zyproject.domain.Tag;
import com.zyproject.repository.ImageRepository;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.ImageService;
import com.zyproject.service.LikeService;
import com.zyproject.service.TaxonomyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the site answers about the pictures an article shows, over a real server on a free port. */
class SiteImageTest {
    private static final Category NOTES = new Category(1, "学习笔记", "学习", "关于学习的文章");
    private static final Tag JAVA = new Tag(1, "Java", "java", "");
    private static final Instant MONDAY = Instant.parse("2026-12-07T08:00:00Z");
    private static final HttpClient CLIENT = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private final SiteFakes.Articles articles = new SiteFakes.Articles();
    private final SiteFakes.ReviewEvents events = new SiteFakes.ReviewEvents();
    private final MemoryImages pictures = new MemoryImages();
    private SiteServer server;

    @BeforeEach
    void start() throws IOException {
        server = SiteServer.start(config(), 2, handler(new ImageService(pictures)));
    }

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void aPictureIsAnsweredWithItsKindAndMayBeKeptForAYear() throws Exception {
        byte[] png = picture("png");
        pictures.add("风景.png", "image/png", png);

        HttpResponse<byte[]> reply = send("GET", "/image/1", HttpResponse.BodyHandlers.ofByteArray());

        assertEquals(200, reply.statusCode());
        assertEquals("image/png", reply.headers().firstValue("Content-Type").orElse(""));
        // Nothing is ever changed under a picture's number, so a browser need not ask for it again for a year.
        assertEquals("public, max-age=31536000, immutable",
                reply.headers().firstValue("Cache-Control").orElse(""));
        assertEquals("nosniff", reply.headers().firstValue("X-Content-Type-Options").orElse(""));
        assertEquals("GET, HEAD", reply.headers().firstValue("Allow").orElse(""));
        assertTrue(reply.headers().firstValue("Content-Security-Policy").orElse("").contains("img-src 'self' https"));
        assertArrayEquals(png, reply.body());
    }

    @Test
    void aPictureIsAskedForByHeadWithoutItsBytes() throws Exception {
        byte[] gif = picture("gif");
        pictures.add("dance.gif", "image/gif", gif);

        HttpResponse<byte[]> reply = send("HEAD", "/image/1", HttpResponse.BodyHandlers.ofByteArray());

        assertEquals(200, reply.statusCode());
        assertEquals("image/gif", reply.headers().firstValue("Content-Type").orElse(""));
        assertEquals("public, max-age=31536000, immutable",
                reply.headers().firstValue("Cache-Control").orElse(""));
        assertEquals(0, reply.body().length);
    }

    @Test
    void aPictureNobodyKeptIsAPageSayingSo() throws Exception {
        pictures.add("a.png", "image/png", picture("png"));

        for (String path : List.of("/image/2", "/image/0", "/image/", "/image/abc", "/image/1x", "/image/-1",
                "/image/99999999999999999999")) {
            HttpResponse<String> reply = send("GET", path, HttpResponse.BodyHandlers.ofString());
            assertEquals(404, reply.statusCode(), path);
            assertTrue(reply.body().contains("没有找到这个页面"), path);
            assertFalse(reply.headers().firstValue("Cache-Control").orElse("").contains("immutable"), path);
        }
        assertEquals(405, send("POST", "/image/1", HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    void anArticleShowsAPictureByItsNumber() throws Exception {
        pictures.add("风景.png", "image/png", picture("png"));
        long id = articles.add(ArticleStatus.PUBLISHED, "有图的文章",
                "开头。\n\n![风景](/image/1)\n\n![没有的](/image/2)\n\n结尾。", NOTES, MONDAY, JAVA);

        HttpResponse<String> reply = send("GET", "/article/" + id, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, reply.statusCode());
        assertTrue(reply.body().contains("<img src=\"/image/1\" alt=\"风景\" />"));
        assertTrue(reply.body().contains("<img src=\"/image/2\" alt=\"没有的\" />"), "the text is shown as written");
        assertTrue(reply.headers().firstValue("Content-Security-Policy").orElse("").contains("img-src 'self' https"),
                "a picture of the site itself is allowed by the policy of the page");
    }

    @Test
    void aSiteThatKeepsNoPicturesHasNoneToShow() throws Exception {
        server.close();
        server = SiteServer.start(config(), 2, handler(null));

        HttpResponse<String> reply = send("GET", "/image/1", HttpResponse.BodyHandlers.ofString());

        assertEquals(404, reply.statusCode());
        assertTrue(reply.body().contains("没有找到这个页面"));
    }

    private SiteHandler handler(ImageService images) {
        SiteConfig config = config();
        articles.log = events;
        return SiteWiring.handler(config, new ArticleService(articles), new CommentService(new SiteFakes.Comments()),
                new LikeService(new SiteFakes.Likes()), new TaxonomyService(List::of, List::of), events,
                new SiteFakes.Users(), new SiteFakes.Sessions(), new SiteFakes.Limits(), images, Instant::now);
    }

    private static SiteConfig config() {
        return new SiteConfig("127.0.0.1", 0, "测试博客", "一句话简介");
    }

    private <T> HttpResponse<T> send(String method, String path, HttpResponse.BodyHandler<T> body)
            throws IOException, InterruptedException {
        return CLIENT.send(HttpRequest.newBuilder(URI.create(server.url() + path))
                .method(method, HttpRequest.BodyPublishers.noBody()).build(), body);
    }

    /** A picture of the kind with something drawn in it. */
    private static byte[] picture(String kind) {
        BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 30; y++) {
            for (int x = 0; x < 40; x++) {
                image.setRGB(x, y, x * 65537 + y * 257);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, kind, out);
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
        return out.toByteArray();
    }

    /** Keeps pictures in memory and numbers them as they come. */
    private static final class MemoryImages implements ImageRepository {
        final List<Image> saved = new ArrayList<>();

        void add(String name, String contentType, byte[] content) {
            saved.add(new Image(saved.size() + 1L, name, contentType, content));
        }

        @Override
        public Image save(Image image) {
            Image kept = new Image(saved.size() + 1L, image.name(), image.contentType(), image.content());
            saved.add(kept);
            return kept;
        }

        @Override
        public Optional<Image> findById(long id) {
            return saved.stream().filter(image -> image.id() == id).findFirst();
        }
    }
}
