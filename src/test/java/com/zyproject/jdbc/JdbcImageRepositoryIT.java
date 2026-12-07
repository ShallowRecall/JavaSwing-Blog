package com.zyproject.jdbc;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Image;
import com.zyproject.repository.ImageRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class JdbcImageRepositoryIT {
    private static final int FIVE_MEGABYTES = 5 * 1024 * 1024;

    private final ImageRepository images = new JdbcImageRepository(TestDatabase.dataSource());

    @Test
    void aPictureIsFoundByItsNumberWithEverythingItWasGiven() {
        byte[] png = picture("png");
        byte[] gif = picture("gif");

        Image first = images.save(new Image("假期 photo.png", "image/png", png));
        Image second = images.save(new Image("dance.gif", "image/gif", gif));

        assertTrue(first.id() > 0);
        assertTrue(second.id() > 0);
        assertEquals(new Image(first.id(), "假期 photo.png", "image/png", png), images.findById(first.id()).orElseThrow());
        assertEquals(new Image(second.id(), "dance.gif", "image/gif", gif), images.findById(second.id()).orElseThrow());
        assertArrayEquals(png, images.findById(first.id()).orElseThrow().content());
        assertTrue(images.findById(0).isEmpty());
    }

    @Test
    void theLargestPictureIsKeptWhole() throws SQLException {
        byte[] bytes = new byte[FIVE_MEGABYTES];
        new Random(20261208L).nextBytes(bytes);

        Image kept = images.save(new Image("largest.png", "image/png", bytes));

        assertArrayEquals(bytes, images.findById(kept.id()).orElseThrow().content());
        assertEquals(FIVE_MEGABYTES, rowOf(kept.id())[2]);
    }

    @Test
    void theColumnsHoldWhatWasGiven() throws SQLException {
        byte[] jpeg = picture("jpeg");

        Image kept = images.save(new Image("夜[色].jpg", "image/jpeg", jpeg));

        Object[] row = rowOf(kept.id());
        assertEquals("夜[色].jpg", row[0]);
        assertEquals("image/jpeg", row[1]);
        assertEquals(jpeg.length, row[2]);
        assertEquals(jpeg.length, row[3]);
    }

    @Test
    void theBytesAreNotSharedWithTheCaller() {
        byte[] png = picture("png");
        byte[] given = png.clone();

        Image kept = images.save(new Image("a.png", "image/png", given));
        given[0] = 0;
        Image read = images.findById(kept.id()).orElseThrow();
        read.content()[1] = 0;

        assertArrayEquals(png, images.findById(kept.id()).orElseThrow().content());
    }

    /** The name, the kind, the size, and how many bytes the column holds. */
    private static Object[] rowOf(long id) throws SQLException {
        try (Connection connection = TestDatabase.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select name, content_type, size, length(content) from images where id=?")) {
            statement.setLong(1, id);
            try (ResultSet rs = statement.executeQuery()) {
                assertTrue(rs.next());
                return new Object[]{rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4)};
            }
        }
    }

    /** A picture of the kind with something drawn in it. */
    private static byte[] picture(String kind) {
        BufferedImage image = new BufferedImage(48, 32, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 48; x++) {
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
}
