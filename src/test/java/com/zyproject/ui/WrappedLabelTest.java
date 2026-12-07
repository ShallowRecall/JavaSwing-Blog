package com.zyproject.ui;

import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The lines a WrappedLabel lays out, checked by the two ways a line can turn out to be painted. */
class WrappedLabelTest {
    /** Laying the same glyphs out one piece at a time and as one line differs only by float rounding. */
    private static final float ROUNDING = 0.01f;
    /** The marks WrappedLabel keeps off the start of a line. */
    private static final String CLOSING = "，。、；：！？）〕〉》」』】〙〗〟’”｠»％‰℃·…—";

    private static final Font PLAIN = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    private static final Font BOLD = new Font(Font.SANS_SERIF, Font.BOLD, 15);
    private static final Font SERIF = new Font(Font.SERIF, Font.PLAIN, 14);
    private static final Font[] FONTS = {PLAIN, BOLD, SERIF};

    private static final String[] SAMPLES = {
            "把 SQL 从界面代码里挪出去之后，测试好写多了。",
            "2026–12–06 02:20 recall",
            "编号 2048 的文章《关于“现代化”改造（第二期）》——已发布，阅读量 12,345；评论 98 条，点赞 1,024 个。",
            "第一章……第二章……第三章——第四章……第五章……第六章……第七章……第八章……第九章……第十章……",
            "Vue 3.5.13 与 Java 17（LTS）的互操作：把 1,024 个请求分摊到 8 个线程，P99 延迟从 320ms 降到 45ms。",
            "The quick brown fox jumps over the lazy dog, and then it runs away (very quickly) ... doesn't it? Yes;",
            "增长 50％或更多（约 30℃）»“引号”  第一行\n第二行\r\n\n第四行",
            "  缩进的一行继续写下去，直到它换行为止。  ",
    };

    @Test
    void everyLineFitsHoweverTheScreenMeasuresIt() {
        for (Font font : FONTS) {
            FontMetrics metrics = whole(font);
            for (String sample : SAMPLES) {
                for (int width = 40; width <= 520; width += 7) {
                    for (String line : WrappedLabel.breakLines(sample, font, width)) {
                        String at = sample + " in " + width + "px, line [" + line + "]";
                        assertTrue(!splittable(line) || fits(line, font, metrics, width), at);
                    }
                }
            }
        }
    }

    @Test
    void noContinuationLineOpensWithASpaceOrAnAvoidableClosingMark() {
        for (Font font : FONTS) {
            FontMetrics metrics = whole(font);
            for (String sample : SAMPLES) {
                for (int width = 40; width <= 520; width += 7) {
                    for (String paragraph : sample.replace("\r\n", "\n").split("\n", -1)) {
                        List<String> lines = WrappedLabel.breakLines(paragraph, font, width);
                        for (int i = 1; i < lines.size(); i++) {
                            String line = lines.get(i);
                            String at = sample + " in " + width + "px, line [" + line + "]";
                            assertFalse(line.isBlank(), at);
                            assertFalse(Character.isWhitespace(line.charAt(0)), at);
                            assertTrue(!opensWithClosingMark(line)
                                    || !avoidable(pieces(lines.get(i - 1)), line, font, metrics, width), at);
                        }
                    }
                }
            }
        }
    }

    @Test
    void explicitLineBreaksAreKeptAndTheSpaceAtAWrapIsDropped() {
        assertEquals(List.of("a", "", "b"), WrappedLabel.breakLines("a\n\nb", PLAIN, 300));
        assertEquals(List.of("a", "b"), WrappedLabel.breakLines("a\r\nb", PLAIN, 300));

        FontMetrics metrics = whole(PLAIN);
        int width = Math.max(metrics.stringWidth("aa"), (int) Math.ceil(WrappedLabel.widthOf("aa", PLAIN)));
        assertTrue(fits("aa", PLAIN, metrics, width));
        assertFalse(fits("aa bb", PLAIN, metrics, width));

        assertEquals(List.of("aa", "bb"), WrappedLabel.breakLines("aa bb", PLAIN, width));

        // The same for a piece that ends in spaces: they are dropped rather than push it on to the next line.
        int wide = Math.max(metrics.stringWidth("一二三四五止。"), (int) Math.ceil(WrappedLabel.widthOf("一二三四五止。", PLAIN)));
        assertFalse(fits("一二三四五止。  ", PLAIN, metrics, wide));
        assertEquals(List.of("一二三四五止。"), WrappedLabel.breakLines("一二三四五止。  ", PLAIN, wide));
    }

    @Test
    void closingMarkThatDoesNotFitTakesThePieceBeforeItDown() {
        FontMetrics metrics = whole(PLAIN);
        int width = Math.max(metrics.stringWidth("一二三四五"), (int) Math.ceil(WrappedLabel.widthOf("一二三四五", PLAIN)));
        assertTrue(fits("一二三四五", PLAIN, metrics, width));
        assertFalse(fits("一二三四五六", PLAIN, metrics, width));

        // The ellipsis would open the third line on its own, so the character before it goes down with it.
        List<String> lines = WrappedLabel.breakLines("一二三四五六七八九十……续写文章", PLAIN, width);
        assertEquals(4, lines.size(), lines.toString());
        assertEquals("六七八九", lines.get(1));
        assertTrue(lines.get(2).startsWith("十……"), lines.toString());
        assertEquals("十……续写文章", lines.get(2) + lines.get(3));
        // The last character is not left on a line of its own either.
        assertEquals("文章", lines.get(3));

        // A mark glued to the character before it leaves with that character rather than hang past the edge.
        assertFalse(fits("六七八文字，", PLAIN, metrics, width));
        assertEquals(List.of("一二三四五", "六七八文", "字，"), WrappedLabel.breakLines("一二三四五六七八文字，", PLAIN, width));
    }

    @Test
    void aShortLastPieceTakesThePieceBeforeItDownWithIt() {
        FontMetrics metrics = whole(PLAIN);
        int width = Math.max(metrics.stringWidth("aa bb cc"), (int) Math.ceil(WrappedLabel.widthOf("aa bb cc", PLAIN)));

        // "d" would be the only thing on the last line, so "cc" goes down with it, and the space between them stays.
        assertEquals(List.of("aa bb", "cc d"), WrappedLabel.breakLines("aa bb cc d", PLAIN, width));
        // A piece led by a closing mark does not go down by itself: the piece before the mark goes along.
        assertEquals(List.of("aaaa", "bbbb， c"),
                WrappedLabel.breakLines("aaaa bbbb， c", PLAIN, widthOf("aaaa bbbb，")));

        // A last piece that is not short, and one whose line above has a single piece, stay where they are.
        assertEquals(List.of("aa bb cc", "dddd"), WrappedLabel.breakLines("aa bb cc dddd", PLAIN, width));
        int narrow = widthOf("aaaa");
        assertEquals(List.of("aaaa", "b"), WrappedLabel.breakLines("aaaa b", PLAIN, narrow));
    }

    @Test
    void aTitleBreaksAtTheEndOfAWordOrAClauseSoThatNoneIsLeftAlone() {
        // Filled from the start, "cc" is the last piece that fits the first line; the title moves the break back
        // to the end of "bbbb", which leaves the second line shorter than the first.
        int width = widthOf("aaaa bbbb cc");
        assertEquals(List.of("aaaa bbbb cc", "dddd"),
                new WrappedLabel("aaaa bbbb cc dddd", PLAIN).lines(width));
        assertEquals(List.of("aaaa bbbb", "cc dddd"), WrappedLabel.title("aaaa bbbb cc dddd", PLAIN).lines(width));
        // The end of a clause is such an end as well.
        assertEquals(List.of("aaaa bbbb，", "cccc dddd"),
                WrappedLabel.title("aaaa bbbb， cccc dddd", PLAIN).lines(widthOf("aaaa bbbb， cccc")));

        // The second line does not become the longer one, and a written line break or a third line is left alone.
        int wide = widthOf("aaaaaaaaaa bbbbbbbbbb");
        assertEquals(List.of("aaaaaaaaaa bbbbbbbbbb", "cccccc"),
                WrappedLabel.title("aaaaaaaaaa bbbbbbbbbb cccccc", PLAIN).lines(wide));
        assertEquals(List.of("aa bb", "cc d"), WrappedLabel.title("aa bb\ncc d", PLAIN).lines(200));
        String longer = "aaaa bbbb cc dd ee ff gg hh";
        int narrow = widthOf("aaaa bbbb");
        assertEquals(3, WrappedLabel.breakLines(longer, PLAIN, narrow).size());
        assertEquals(WrappedLabel.breakLines(longer, PLAIN, narrow),
                WrappedLabel.title(longer, PLAIN).lines(narrow));
    }

    @Test
    void aTitleKeepsItsTextAndBothLinesFittingAndTheSecondNoLongerThanTheFirst() {
        for (Font font : FONTS) {
            for (String sample : SAMPLES) {
                for (int width = 40; width <= 520; width += 7) {
                    List<String> filled = WrappedLabel.breakLines(sample, font, width);
                    if (filled.size() != 2 || sample.indexOf('\n') >= 0) {
                        continue;
                    }
                    List<String> title = WrappedLabel.titleLines(sample, filled, font, width);
                    String at = sample + " in " + width + "px, title " + title;
                    assertEquals(2, title.size(), at);
                    for (String line : title) {
                        assertTrue(!splittable(line) || fits(line, font, whole(font), width), at);
                        assertFalse(opensWithClosingMark(line), at);
                    }
                    assertTrue(widest(title, font) <= widest(filled, font) + ROUNDING, at);
                    assertTrue(title.equals(filled) || WrappedLabel.widthOf(title.get(1), font)
                            <= WrappedLabel.widthOf(title.get(0), font), at);
                    assertEquals(withoutSpaces(filled), withoutSpaces(title), at);
                }
            }
        }
    }

    @Test
    void closingMarkOpensALineWhenNothingCanGoDownWithIt() {
        FontMetrics metrics = whole(PLAIN);
        int width = Math.max(metrics.stringWidth("一"), (int) Math.ceil(WrappedLabel.widthOf("一", PLAIN)));
        assertTrue(fits("一", PLAIN, metrics, width));
        assertFalse(fits("一二", PLAIN, metrics, width));

        // A line holds one character, so there is nothing that could go down with the ellipsis.
        List<String> lines = WrappedLabel.breakLines("一二三四五六七八九十……续写文章", PLAIN, width);
        assertEquals(List.of("一", "二", "三", "四", "五", "六", "七", "八", "九", "十", "……", "续", "写", "文", "章"), lines);
    }

    /** The width a text has when every glyph is rounded to whole pixels, as FontMetrics reports it. */
    private static FontMetrics whole(Font font) {
        Graphics2D graphics = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
        try {
            return graphics.getFontMetrics(font);
        } finally {
            graphics.dispose();
        }
    }

    /** The least width a text fits in, whichever way a screen measures it. */
    private static int widthOf(String text) {
        return Math.max(whole(PLAIN).stringWidth(text), (int) Math.ceil(WrappedLabel.widthOf(text, PLAIN)));
    }

    /** Whether a text fits in a width both as whole pixels and as fractions of a pixel. */
    private static boolean fits(String text, Font font, FontMetrics metrics, int width) {
        return metrics.stringWidth(text) <= width && WrappedLabel.widthOf(text, font) <= width + ROUNDING;
    }

    /** The letters of the lines of a text, with the whitespace dropped at its breaks. */
    private static String withoutSpaces(List<String> lines) {
        return String.join("", lines).replaceAll("\\s+", "");
    }

    /** The width of the widest line of a text. */
    private static float widest(List<String> lines, Font font) {
        float widest = 0;
        for (String line : lines) {
            widest = Math.max(widest, WrappedLabel.widthOf(line, font));
        }
        return widest;
    }

    /** Whether a line break iterator finds more than one piece in a text, so that it could have been split. */
    private static boolean splittable(String text) {
        return pieces(text).size() > 1;
    }

    private static List<String> pieces(String text) {
        List<String> pieces = new ArrayList<>();
        BreakIterator boundaries = BreakIterator.getLineInstance();
        boundaries.setText(text);
        for (int start = boundaries.first(), end = boundaries.next(); end != BreakIterator.DONE;
             start = end, end = boundaries.next()) {
            pieces.add(text.substring(start, end));
        }
        return pieces;
    }

    private static boolean opensWithClosingMark(String line) {
        return !line.isEmpty() && CLOSING.indexOf(line.charAt(0)) >= 0;
    }

    /**
     * Whether a line opening with a closing mark could have been prevented: the line before it has a piece to
     * spare, and that piece would fit on a line together with the mark.
     */
    private static boolean avoidable(List<String> previous, String line, Font font, FontMetrics metrics, int width) {
        int last = -1;
        int before = -1;
        for (int i = 0; i < previous.size(); i++) {
            if (!previous.get(i).isBlank()) {
                before = last;
                last = i;
            }
        }
        if (before < 0) {
            return false;
        }
        String carried = String.join("", previous.subList(last, previous.size())).strip();
        String mark = pieces(line).get(0);
        return metrics.stringWidth(carried) + metrics.stringWidth(mark) <= width
                && WrappedLabel.widthOf(carried, font) + WrappedLabel.widthOf(mark, font) <= width;
    }
}
