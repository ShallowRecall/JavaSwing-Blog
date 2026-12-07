package com.zyproject.service;

import com.zyproject.domain.Image;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.ImageRepository;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * The pictures an article shows. One is kept as it was given, under a number of its own that the site answers
 * by, and the writer puts that number into the text where the picture belongs.
 */
public final class ImageService {
    /** The most a picture may take, in bytes. */
    public static final int SIZE_LIMIT = 5 * 1024 * 1024;
    /** As many characters as the column that keeps a name. */
    static final int NAME_LIMIT = 255;
    private static final Set<String> KINDS = Set.of("png", "jpeg", "gif");
    private static final String TOO_LARGE = "图片不能超过 5 MB，这一张有 %.1f MB。";
    private static final String WRONG_KIND = "只支持 PNG、JPG 和 GIF 图片，请换一张。";
    private static final String BROKEN = "这张图片不完整或者已经损坏，请换一张。";
    /** The most that may follow the end mark of a JPEG: room for the note a phone writes after a picture. */
    private static final int NOTE_ROOM = 64 * 1024;

    private final ImageRepository images;

    public ImageService(ImageRepository images) {
        this.images = images;
    }

    /**
     * Keeps a picture for an author or an administrator and returns it with its number. The bytes must be a PNG,
     * JPEG or GIF picture of at most five megabytes that opens and runs to its end, with at most the short note
     * a phone writes after it. An SVG is refused because it can carry scripts, and a WebP because nothing here can
     * read one to check it. The kind of picture is read from the bytes, never from the name of the file. What is
     * kept is what was given, with nothing recompressed or taken out, so what the file says beside its pixels,
     * such as a camera's note of where it was taken, is shown to whoever asks for it.
     */
    public Image upload(User actor, String fileName, byte[] bytes) {
        requireAuthor(actor);
        if (bytes == null || bytes.length == 0) {
            throw new BusinessRuleException("这个文件是空的，换一张图片。");
        }
        if (bytes.length > SIZE_LIMIT) {
            // Rounded up, so that the size named is never one the limit would have allowed.
            double megabytes = Math.ceil(bytes.length / (102.4 * 1024.0)) / 10.0;
            throw new BusinessRuleException(String.format(Locale.ROOT, TOO_LARGE, megabytes));
        }
        return images.save(new Image(nameOf(fileName), kindOf(bytes), bytes));
    }

    /** The picture asked for by its number. */
    public Optional<Image> find(long id) {
        return images.findById(id);
    }

    /** What a picture is called: the name of its file without its folder, short enough to be kept. */
    static String nameOf(String fileName) {
        String name = fileName == null ? "" : fileName.strip();
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        if (name.length() > NAME_LIMIT) {
            // A character outside the basic plane takes two places, and the column cannot hold half of one.
            int end = Character.isHighSurrogate(name.charAt(NAME_LIMIT - 1)) ? NAME_LIMIT - 1 : NAME_LIMIT;
            name = name.substring(0, end);
        }
        return name.isEmpty() ? "图片" : name;
    }

    /**
     * What the site calls a picture, decided by the program that reads pictures rather than by the file name.
     * Only the head of the file is read for that, which says how large the picture is without taking room for
     * its pixels; the file is then asked for the mark with which its kind says it has finished, because a JPEG
     * that stops halfway is shown with its lower part grey rather than refused.
     */
    static String kindOf(byte[] bytes) {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (stream == null) {
                throw new IllegalStateException("This Java cannot read pictures from memory");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new BusinessRuleException(WRONG_KIND);
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                String kind = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!KINDS.contains(kind)) {
                    throw new BusinessRuleException(WRONG_KIND);
                }
                if (!opens(reader) || !runsToEnd(kind, bytes)) {
                    throw new BusinessRuleException(BROKEN);
                }
                return "image/" + kind;
            } finally {
                reader.dispose();
            }
        } catch (IOException unreadable) {
            throw new BusinessRuleException(BROKEN);
        }
    }

    /** Whether the head of the file says how large the picture is, which it must for anything to show it. */
    private static boolean opens(ImageReader reader) {
        try {
            reader.getWidth(0);
            reader.getHeight(0);
            return true;
        } catch (IOException noHead) {
            return false;
        }
    }

    /**
     * Whether a picture runs to the end its kind gives it. A phone or a chat program writes a short note after
     * that end, so what follows the end is allowed. Where the end is looked for then depends on how easily
     * picture bytes could be mistaken for it: a PNG ends with a block of twelve bytes that nothing else in the
     * file repeats, so it is looked for anywhere; a JPEG ends with two bytes that never come up in its picture
     * but do in the small copy a camera keeps in the head of the file, so it is looked for in the last of the
     * file; a GIF ends with a single byte, so the file has to end with it.
     */
    private static boolean runsToEnd(String kind, byte[] bytes) {
        return switch (kind) {
            case "jpeg" -> holds(bytes, bytes.length - NOTE_ROOM - 2, 0xFF, 0xD9);
            case "gif" -> holds(bytes, bytes.length - 1, 0x3B);
            // The last block of a PNG is empty and called IEND.
            default -> holds(bytes, 0, 0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE, 0x42, 0x60, 0x82);
        };
    }

    /** Whether the bytes hold the mark somewhere at or after the place from. */
    private static boolean holds(byte[] bytes, int from, int... mark) {
        for (int at = Math.max(from, 0); at + mark.length <= bytes.length; at++) {
            if (isMark(bytes, at, mark)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMark(byte[] bytes, int at, int... mark) {
        for (int i = 0; i < mark.length; i++) {
            // A byte is signed in Java, so it is read as the number it is written as here.
            if ((bytes[at + i] & 0xFF) != mark[i]) {
                return false;
            }
        }
        return true;
    }

    private static void requireAuthor(User actor) {
        if (actor == null || !actor.enabled()
                || !(actor.hasRole(Role.AUTHOR) || actor.hasRole(Role.ADMIN))) {
            throw new AuthorizationException("只有作者和管理员可以插入图片");
        }
    }
}
