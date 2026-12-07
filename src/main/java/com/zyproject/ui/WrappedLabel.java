package com.zyproject.ui;

import javax.swing.JComponent;
import javax.swing.UIManager;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Text that breaks into lines to fit the width its parent gives it, the way a paragraph does on a web page.
 * A JLabel would instead grow sideways and get clipped. This component is clipped to its bounds as well, so a
 * line is only made as long as is sure to fit, whichever way the screen measures the glyphs when painting it.
 */
final class WrappedLabel extends JComponent {
    /** The width assumed until the label has been laid out, which keeps the first layout from being absurd. */
    static final int FALLBACK_WIDTH = 320;
    /** Marks that must not open a line. One that does not fit at the end of a line takes the piece before it along. */
    private static final String CLOSING = "，。、；：！？）〕〉》」』】〙〗〟’”｠»％‰℃·…—";

    // Break iterators are costly to create and are only ever used on the event dispatch thread.
    private static final BreakIterator BOUNDARIES = BreakIterator.getLineInstance();
    /**
     * Text is measured in fractions of a pixel with this context and in whole pixels with FontMetrics, because
     * either is what gets painted: the rendering hints of the screen decide per session, and the two disagree by
     * a pixel or three over an ordinary line. A line has to fit both, since anything past the edge is cut off.
     */
    private static final FontRenderContext RENDERING = new FontRenderContext(null, true, true);
    /**
     * The whole-pixel metrics of the fonts laid out so far. Font.equals ignores text attributes such as tracking,
     * which do change how wide a glyph is, so fonts are told apart by object.
     */
    private static final Map<Font, FontMetrics> WHOLE_METRICS = new IdentityHashMap<>();
    /** A one-pixel image is the cheapest way to get FontMetrics for a font when no component is at hand. */
    private static final Graphics2D SCRATCH = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();

    private String text = "";
    private int measuredWidth = -1;
    private boolean isTitle;

    WrappedLabel() {
        setOpaque(false);
        setFont(UIManager.getFont("Label.font"));
    }

    WrappedLabel(String text, Font font) {
        this();
        setFont(font);
        setText(text);
    }

    /**
     * A label for a title. Where a title takes two lines, its break is moved back to the end of a word or a
     * clause in the first line when that leaves the second line no longer than the first, since a window too
     * narrow for the title on one line should not leave its last word or two alone on the second.
     */
    static WrappedLabel title(String text, Font font) {
        WrappedLabel label = new WrappedLabel(text, font);
        label.isTitle = true;
        return label;
    }

    String text() {
        return text;
    }

    void setText(String value) {
        text = value == null ? "" : value;
        revalidate();
        repaint();
    }

    @Override
    public void setFont(Font font) {
        super.setFont(font);
        revalidate();
        repaint();
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        super.setBounds(x, y, width, height);
        if (width > 0 && width != measuredWidth) {
            // The lines depend on the width, so a wider or narrower parent needs a new layout.
            measuredWidth = width;
            revalidate();
        }
    }

    /** The lines depend on the width, so the height is reported again for the width now in use. */
    @Override
    public Dimension getPreferredSize() {
        int width = measuredWidth > 0 ? measuredWidth : UiSupport.widthOf(getParent(), FALLBACK_WIDTH);
        return new Dimension(Math.max(1, width), heightOf(text, this, Math.max(1, width)));
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override
    protected void paintComponent(Graphics g) {
        FontMetrics metrics = getFontMetrics(getFont());
        int ascent = metrics.getAscent();
        int y = 0;
        g.setColor(getForeground());
        for (String line : lines(Math.max(1, getWidth()))) {
            g.drawString(line, 0, y + ascent);
            y += metrics.getHeight();
        }
    }

    /** The lines shown in a width, which for a title break at the end of a word or a clause where they can. */
    List<String> lines(int width) {
        List<String> lines = breakLines(text, getFont(), width);
        // A line break written in the text is kept as it is, so only a single paragraph is laid out again.
        return isTitle && lines.size() == 2 && text.indexOf('\n') < 0
                ? titleLines(text, lines, getFont(), width) : lines;
    }

    /**
     * The two lines of a title, with the break moved back to the end of a word or a clause in the first line
     * when that leaves the second line no longer than the first. The break that is closest to the one the lines
     * were filled with is taken, since it moves the least; the lines filled first stay when none can be taken.
     */
    static List<String> titleLines(String text, List<String> filled, Font font, int width) {
        FontMetrics metrics = wholeMetrics(font);
        int filledUpTo = filled.get(0).stripTrailing().length();
        List<String> title = filled;
        BOUNDARIES.setText(text);
        for (int end = BOUNDARIES.next(); end != BreakIterator.DONE && end <= filledUpTo; end = BOUNDARIES.next()) {
            if (!Character.isWhitespace(text.charAt(end - 1)) && CLOSING.indexOf(text.charAt(end - 1)) < 0) {
                continue;
            }
            String first = text.substring(0, end).stripTrailing();
            String second = text.substring(end).stripLeading();
            float firstWidth = widthOf(first, font);
            float secondWidth = widthOf(second, font);
            if (first.isEmpty() || second.isEmpty() || opensWithClosingMark(second) || secondWidth > firstWidth
                    || !fits(0, firstWidth, 0, metrics.stringWidth(first), width)
                    || !fits(0, secondWidth, 0, metrics.stringWidth(second), width)) {
                continue;
            }
            title = List.of(first, second);
        }
        return title;
    }

    /** The height of the lines a text needs inside a width, at the font of the component that shows it. */
    static int heightOf(String text, Component component, int width) {
        int lines = breakLines(text, component.getFont(), width).size();
        return Math.max(1, lines * component.getFontMetrics(component.getFont()).getHeight());
    }

    /**
     * The lines of a text laid out in a width. A line break in the text is kept, and a line only grows while it
     * fits by both ways of measuring it, with the whitespace after a piece dropped when that is what does not fit.
     * A closing mark that does not fit takes the last piece of the line down with it, unless that would leave
     * nothing on the line or the two would not fit together. So does a short last piece of the text, which would
     * otherwise stand on a line of its own, as the last character of a title does.
     */
    static List<String> breakLines(String text, Font font, int width) {
        List<String> lines = new ArrayList<>();
        FontMetrics metrics = wholeMetrics(font);
        for (String paragraph : text.replace("\r\n", "\n").split("\n", -1)) {
            if (paragraph.isEmpty()) {
                lines.add("");
                continue;
            }
            lines.addAll(fillEachLine(paragraph, font, width, metrics));
        }
        return lines;
    }

    private static List<String> fillEachLine(String paragraph, Font font, int width, FontMetrics metrics) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        float used = 0;
        int usedWhole = 0;
        // Where the last piece of the line that says something starts, and where the one before it starts, so that
        // either can be taken down to the next line later.
        int lastStart = 0;
        int beforeLast = 0;
        // The whitespace that was dropped after the last piece, which is put back if the piece moves down.
        String dropped = "";
        BOUNDARIES.setText(paragraph);
        int start = BOUNDARIES.first();
        for (int end = BOUNDARIES.next(); end != BreakIterator.DONE; start = end, end = BOUNDARIES.next()) {
            String piece = paragraph.substring(start, end);
            float needed = widthOf(piece, font);
            int neededWhole = metrics.stringWidth(piece);
            boolean joins = fits(used, needed, usedWhole, neededWhole, width);
            String cut = "";
            if (!joins) {
                // The whitespace after a piece is dropped rather than make it too wide for the line.
                String tight = piece.stripTrailing();
                if (!tight.equals(piece)) {
                    float tightWidth = widthOf(tight, font);
                    int tightWhole = metrics.stringWidth(tight);
                    joins = fits(used, tightWidth, usedWhole, tightWhole, width);
                    if (joins) {
                        cut = piece.substring(tight.length());
                        piece = tight;
                        needed = tightWidth;
                        neededWhole = tightWhole;
                    }
                }
            }
            if (line.length() > 0 && !joins) {
                boolean pushed = false;
                if (opensWithClosingMark(piece) || endsTheText(piece, paragraph, end, font, width)) {
                    // A closing mark opens no line while a piece can be moved down with it that fits alongside, and
                    // the short last piece of a text is not left on a line of its own while that can be done too.
                    // A piece that is itself led by a closing mark takes the piece before it along.
                    int from = opensWithClosingMark(line.substring(lastStart)) ? beforeLast : lastStart;
                    String carried = line.substring(from) + dropped;
                    String kept = line.substring(0, from).stripTrailing();
                    float carriedWidth = widthOf(carried, font);
                    int carriedWhole = metrics.stringWidth(carried);
                    if (!kept.isBlank() && fits(carriedWidth, needed, carriedWhole, neededWhole, width)) {
                        lines.add(kept);
                        line.setLength(0);
                        line.append(carried);
                        used = carriedWidth;
                        usedWhole = carriedWhole;
                        pushed = true;
                    }
                }
                if (!pushed) {
                    lines.add(line.toString());
                    line.setLength(0);
                    piece = piece.stripLeading();
                    needed = widthOf(piece, font);
                    neededWhole = metrics.stringWidth(piece);
                    used = 0;
                    usedWhole = 0;
                }
                lastStart = 0;
                beforeLast = 0;
            }
            line.append(piece);
            dropped = cut;
            used += needed;
            usedWhole += neededWhole;
            if (!piece.isBlank()) {
                beforeLast = lastStart;
                lastStart = line.length() - piece.length();
            }
        }
        lines.add(line.toString());
        return lines;
    }

    /** Whether a piece is the last of its text and a short one, which would stand on a line of its own. */
    private static boolean endsTheText(String piece, String paragraph, int end, Font font, int width) {
        return paragraph.substring(end).isBlank() && widthOf(piece.strip(), font) <= width / 4f;
    }

    /** Whether a piece of the given widths can be added to a line that already uses the given widths. */
    private static boolean fits(float used, float needed, int usedWhole, int neededWhole, int width) {
        return used + needed <= width && usedWhole + neededWhole <= width;
    }

    /** The FontMetrics of a font: the width its glyphs have when each is rounded to whole pixels. */
    private static FontMetrics wholeMetrics(Font font) {
        FontMetrics metrics = WHOLE_METRICS.get(font);
        if (metrics == null) {
            // A font derived for a single label would otherwise be kept for as long as the app runs.
            if (WHOLE_METRICS.size() >= 64) {
                WHOLE_METRICS.clear();
            }
            metrics = SCRATCH.getFontMetrics(font);
            WHOLE_METRICS.put(font, metrics);
        }
        return metrics;
    }

    /** The width of a text in fractions of a pixel, as it is drawn on a screen that keeps them. */
    static float widthOf(String text, Font font) {
        if (text.isEmpty()) {
            return 0;
        }
        char[] letters = text.toCharArray();
        GlyphVector glyphs = font.layoutGlyphVector(RENDERING, letters, 0, letters.length, 0);
        return (float) glyphs.getLogicalBounds().getWidth();
    }

    private static boolean opensWithClosingMark(String piece) {
        return !piece.isEmpty() && CLOSING.indexOf(piece.charAt(0)) >= 0;
    }
}
