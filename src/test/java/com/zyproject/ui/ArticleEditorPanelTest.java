package com.zyproject.ui;

import com.zyproject.domain.Image;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The text the editor writes for a picture, which needs no window to be checked. */
class ArticleEditorPanelTest {
    private static final String LINE = "![风景](/image/12)";

    @Test
    void aPictureIsShownByItsNumberUnderTheWordsOfItsName() {
        assertEquals("![假期 photo](/image/42)", line(42, "假期 photo.PNG"));
        assertEquals("![a-b_c](/image/43)", line(43, "a-b_c.jpeg"));
        assertEquals("![dance](/image/44)", line(44, "dance"));
        // Brackets and a backslash would end the words early or hide what follows, so they are left out.
        assertEquals("![ab](/image/45)", line(45, "a[b].png"));
        assertEquals("![ab](/image/46)", line(46, "a]\\b.png"));
        assertEquals("![a b](/image/47)", line(47, "  a b .png"));
        // A name with nothing but its ending, or none at all, still gives the picture words to be corrected.
        assertEquals("![图片](/image/48)", line(48, ".png"));
        assertEquals("![图片](/image/49)", line(49, "  .png  "));
        assertEquals("![图片](/image/50)", line(50, "[]().png"));
        assertEquals("![图片](/image/51)", line(51, "…… ——.png"));
        assertEquals("![猫 (2)](/image/52)", line(52, "猫 (2).jpg"));
        assertEquals("![2026](/image/53)", line(53, "2026"));
    }

    @Test
    void aPictureStandsOnALineOfItsOwnWithAnEmptyLineAroundIt() {
        // An empty sheet.
        placed("", 0, LINE + "\n\n");
        // After a paragraph, at its end, on the line after it, and on the empty line after that.
        placed("para", 4, "para\n\n" + LINE + "\n\n");
        placed("para\n", 5, "para\n\n" + LINE + "\n\n");
        placed("para\n\n", 6, "para\n\n" + LINE + "\n\n");
        // Inside a paragraph, which is broken around the picture.
        placed("ab cd", 3, "ab \n\n" + LINE + "\n\ncd");
        placed("ab cd", 0, LINE + "\n\nab cd");
        // At the start of a line that has words.
        placed("para\nnext", 5, "para\n\n" + LINE + "\n\nnext");
        // After an empty line, before the paragraph that follows it.
        placed("para\n\nnext", 6, "para\n\n" + LINE + "\n\nnext");
        // On an empty line that is followed by another one.
        placed("para\n\nnext", 5, "para\n\n" + LINE + "\n\nnext");
        // At the end of a line when the next one follows at once.
        placed("para\nnext", 4, "para\n\n" + LINE + "\n\nnext");
    }

    /** Puts the line at the caret and checks the whole text and where the caret is afterwards. */
    private static void placed(String text, int at, String expected) {
        ArticleEditorPanel.Placement placement = ArticleEditorPanel.pictureAt(text, at, LINE);

        assertEquals(expected, text.substring(0, at) + placement.text() + text.substring(at));
        // On the empty line after the picture, whether that line was added or was there already.
        assertEquals(expected.indexOf('\n', expected.indexOf(LINE) + LINE.length()) + 1, at + placement.caret());
    }

    private static String line(long id, String name) {
        return ArticleEditorPanel.pictureLine(new Image(id, name, "image/png", new byte[0]));
    }
}
