package com.zyproject.service;

import com.zyproject.domain.Image;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.ImageRepository;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageServiceTest {
    private static final User AUTHOR = new User(7, "author", "hash", EnumSet.of(Role.AUTHOR), true);
    private static final User ADMIN = new User(1, "admin", "hash", EnumSet.of(Role.ADMIN), true);
    private static final User READER = new User(8, "reader", "hash", EnumSet.of(Role.READER), true);
    private static final String TOO_LARGE = "图片不能超过 5 MB，这一张有 5.1 MB。";
    private static final String WRONG_KIND = "只支持 PNG、JPG 和 GIF 图片，请换一张。";
    private static final String BROKEN = "这张图片不完整或者已经损坏，请换一张。";

    private final RecordingImages store = new RecordingImages();
    private final ImageService images = new ImageService(store);

    @Test
    void aPngIsKeptAsItWasGivenUnderTheKindReadFromItsBytes() {
        byte[] png = picture("png");

        Image kept = images.upload(AUTHOR, "假期 photo.png", png);

        assertEquals(1, kept.id());
        assertEquals("假期 photo.png", kept.name());
        assertEquals("image/png", kept.contentType());
        assertArrayEquals(png, kept.content());
        assertEquals(List.of(kept), store.saved);
        assertEquals(Optional.of(kept), images.find(1));
        assertTrue(images.find(2).isEmpty());
    }

    @Test
    void jpegAndGifAreKeptTooAndTheKindNeverComesFromTheName() {
        assertEquals("image/jpeg", images.upload(AUTHOR, "picture.JPG", picture("jpeg")).contentType());
        assertEquals("image/gif", images.upload(AUTHOR, "dance.gif", picture("gif")).contentType());
        assertEquals("image/jpeg", images.upload(AUTHOR, "really-a-jpeg.png", picture("jpeg")).contentType());
        assertEquals("image/gif", images.upload(AUTHOR, "no-extension", picture("gif")).contentType());
    }

    @Test
    void aFileThatIsNotAPictureIsRefused() {
        byte[] text = "这不是图片，只是改了名字的文本。".getBytes(StandardCharsets.UTF_8);

        assertEquals(WRONG_KIND, refused("notes.png", text));
        assertEquals(WRONG_KIND, refused("logo.ico", new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10}));
        // Java can read both of these; the site takes neither.
        assertEquals(WRONG_KIND, refused("page.tiff", picture("tif")));
        assertEquals(WRONG_KIND, refused("wallpaper.bmp", picture("bmp")));
        assertTrue(store.saved.isEmpty());
    }

    @Test
    void svgAndWebpAreRefused() {
        byte[] svg = ("<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script>"
                + "<rect width=\"9\" height=\"9\"/></svg>").getBytes(StandardCharsets.UTF_8);
        byte[] webp = "RIFF$\0\0\0WEBPVP8 \u0018\0\0\0".getBytes(StandardCharsets.ISO_8859_1);

        assertEquals(WRONG_KIND, refused("logo.svg", svg));
        assertEquals(WRONG_KIND, refused("logo.png", svg));
        assertEquals(WRONG_KIND, refused("photo.webp", webp));
        assertEquals(WRONG_KIND, refused("photo.jpg", webp));
        assertTrue(store.saved.isEmpty());
    }

    @Test
    void aPictureThatDoesNotRunToItsEndIsRefused() {
        for (String kind : List.of("png", "jpeg", "gif")) {
            byte[] whole = picture(kind);
            assertEquals("image/" + kind, images.upload(AUTHOR, "whole." + kind, whole).contentType());
            assertEquals(BROKEN, refused("cut." + kind, cut(whole, 0.6)), kind);
            assertEquals(BROKEN, refused("nearly-whole." + kind, cut(whole, 0.995)), kind);
        }
        assertEquals(3, store.saved.size());
    }

    @Test
    void aShortNoteWrittenAfterTheEndOfAPictureDoesNotHideTheEnd() {
        // A phone writes 24 bytes after the end of its pictures, and a chat program eight.
        // A phone writes 24 bytes after the end of its pictures, and a chat program eight.
        assertEquals("image/jpeg", images.upload(AUTHOR, "noted.jpeg", withNote(picture("jpeg"), 24)).contentType());
        assertEquals("image/jpeg", images.upload(AUTHOR, "long-note.jpeg",
                withNote(picture("jpeg"), 64 * 1024)).contentType());
        // Further back than that, the two bytes may as well be the end of the copy in the head of the file.
        assertEquals(BROKEN, refused("far-note.jpeg", withNote(picture("jpeg"), 64 * 1024 + 1)));
        assertEquals(BROKEN, refused("cut.jpeg", withNote(cut(picture("jpeg"), 0.995), 64 * 1024)));
        // The last block of a PNG cannot be mistaken for picture bytes, so a note of any length may follow it.
        assertEquals("image/png", images.upload(AUTHOR, "noted.png", withNote(picture("png"), 24)).contentType());
        assertEquals("image/png", images.upload(AUTHOR, "far-note.png",
                withNote(picture("png"), 1024 * 1024)).contentType());
        assertEquals(BROKEN, refused("cut.png", cut(picture("png"), 0.995)));
        // One byte is anything a picture could end with, so nothing may follow the end of a GIF.
        assertEquals("image/gif", images.upload(AUTHOR, "whole.gif", picture("gif")).contentType());
        assertEquals(BROKEN, refused("noted.gif", withNote(picture("gif"), 1)));
    }

    @Test
    void aPictureWhoseHeadCannotBeReadIsRefused() {
        byte[] signature = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
        byte[] noHead = Arrays.copyOf(signature, 64);

        assertEquals(BROKEN, refused("empty-inside.png", noHead));
        assertEquals(BROKEN, refused("only-a-signature.png", signature));
        // Its end alone does not make a picture: nothing could show it.
        byte[] endOnly = Arrays.copyOf(signature, 20);
        System.arraycopy(new byte[]{0, 0, 0, 0, 'I', 'E', 'N', 'D', (byte) 0xAE, 'B', '`', (byte) 0x82},
                0, endOnly, 8, 12);
        assertEquals(BROKEN, refused("only-an-end.png", endOnly));
        assertTrue(store.saved.isEmpty());
    }

    @Test
    void anEmptyFileAndOneTooLargeAreRefused() {
        assertEquals("这个文件是空的，换一张图片。", refused("empty.png", new byte[0]));
        assertEquals("这个文件是空的，换一张图片。", refused("nothing.png", null));
        assertEquals(TOO_LARGE, refused("big.png", new byte[ImageService.SIZE_LIMIT + 1]));
        // The limit itself is still allowed through to the other checks.
        assertEquals(WRONG_KIND, refused("at-the-limit.png", new byte[ImageService.SIZE_LIMIT]));
        assertTrue(store.saved.isEmpty());
    }

    @Test
    void onlyAnAuthorOrAnAdministratorKeepsAPicture() {
        assertThrows(AuthorizationException.class, () -> images.upload(READER, "a.png", picture("png")));
        assertThrows(AuthorizationException.class, () -> images.upload(null, "a.png", picture("png")));
        User banned = new User(9, "banned", "hash", EnumSet.of(Role.AUTHOR), false);
        assertThrows(AuthorizationException.class, () -> images.upload(banned, "a.png", picture("png")));
        assertTrue(store.saved.isEmpty());

        assertEquals("image/png", images.upload(ADMIN, "by-the-administrator.png", picture("png")).contentType());
    }

    @Test
    void aPictureIsCalledByTheNameOfItsFileWithoutItsFolder() {
        images.upload(AUTHOR, "/Users/someone/Pictures/假期 photo.PNG", picture("png"));
        images.upload(AUTHOR, "C:\\图片\\风景.jpg", picture("jpeg"));
        images.upload(AUTHOR, null, picture("png"));
        images.upload(AUTHOR, "   ", picture("gif"));
        images.upload(AUTHOR, "x".repeat(300) + ".png", picture("png"));
        images.upload(AUTHOR, "字".repeat(254) + "𠀋" + "y".repeat(20) + ".png", picture("png"));

        assertEquals(List.of("假期 photo.PNG", "风景.jpg", "图片", "图片", "x".repeat(255),
                "字".repeat(254)), store.saved.stream().map(Image::name).toList());
    }

    @Test
    void theBytesAreCopiedSoThatWhatWasKeptCannotBeChangedAfterwards() {
        byte[] png = picture("png");

        Image kept = images.upload(AUTHOR, "a.png", png);
        png[0] = 0;
        kept.content()[1] = 0;
        kept.content()[2] = 0;

        assertArrayEquals(picture("png"), store.saved.get(0).content());
        assertArrayEquals(picture("png"), kept.content());
        // The copy is taken as a picture is described, so that nobody who keeps its bytes can change it later.
        byte[] given = picture("png");
        Image described = new Image("a.png", "image/png", given);
        given[0] = 0;
        assertArrayEquals(picture("png"), described.content());
        assertEquals(kept, store.saved.get(0));
        assertEquals(kept.hashCode(), store.saved.get(0).hashCode());
        assertEquals("Image[id=1, name=a.png, contentType=image/png, size=" + png.length + "]", kept.toString());
    }

    /** What was wrong with the picture, in the words the writer reads; fails when it is not refused. */
    private String refused(String fileName, byte[] bytes) {
        return assertThrows(BusinessRuleException.class, () -> images.upload(AUTHOR, fileName, bytes)).getMessage();
    }

    /** A picture of the kind with something drawn in it, written the way a drawing program writes it. */
    private static byte[] picture(String kind) {
        BufferedImage image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 48; y++) {
            for (int x = 0; x < 64; x++) {
                image.setRGB(x, y, x * 7919 + y * 104729);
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

    /** The first part of the bytes, as a file looks that stopped on its way. */
    private static byte[] cut(byte[] bytes, double part) {
        return Arrays.copyOf(bytes, (int) (bytes.length * part));
    }

    /** The bytes with as many other bytes after them as a phone writes after the end of a picture. */
    private static byte[] withNote(byte[] bytes, int length) {
        return Arrays.copyOf(bytes, bytes.length + length);
    }

    /** Keeps pictures in memory and numbers them as they come. */
    private static final class RecordingImages implements ImageRepository {
        final List<Image> saved = new ArrayList<>();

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
