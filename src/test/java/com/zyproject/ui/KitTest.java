package com.zyproject.ui;

import org.junit.jupiter.api.Test;

import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * The controls Kit makes, as they come out on a screen that measures glyphs in whole pixels or in fractions, and
 * the rows and forms it puts them in.
 */
class KitTest {
    private static final String[] SAMPLES = {
            "2026-12-06 02:20",
            "第 1 / 12 页 · 共 1,024 篇",
            "Enter 发送，Shift+Enter 换行",
    };
    /** The darkest a pixel has to be to count as part of a glyph; the faint fringe of an outline does not. */
    private static final int INK = 200;

    @Test
    void aLabelShowsItsWholeTextHoweverTheScreenMeasuresIt() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to draw text");
        new DefaultThemeProvider("flatlaf-light").install();
        for (String sample : SAMPLES) {
            JLabel label = Kit.meta(sample);
            Dimension size = label.getPreferredSize();
            label.setSize(size);
            for (int scale : new int[]{1, 2}) {
                for (Object metrics : new Object[]{RenderingHints.VALUE_FRACTIONALMETRICS_OFF,
                        RenderingHints.VALUE_FRACTIONALMETRICS_ON}) {
                    String at = sample + " at " + scale + "x with " + metrics;
                    int[] shown = ink(image(scale, metrics, label::paint));
                    int[] whole = ink(image(scale, metrics, g -> {
                        g.setFont(label.getFont());
                        g.drawString(sample, 0, size.height);
                    }));
                    assertEquals(whole[0], shown[0], "the text starts where it is put: " + at);
                    assertEquals(whole[1], shown[1], "the last glyph is whole: " + at);
                }
            }
        }
    }

    @Test
    void aLabelKeepsTheWidthItAsksForInAStack() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to lay components out");
        new DefaultThemeProvider("flatlaf-light").install();
        JLabel label = Kit.meta("2026-12-06 02:20");
        JPanel stack = Kit.stack(Kit.text("recall", Font.BOLD, 14, Color.BLACK), Kit.gap(2), label);
        stack.setSize(stack.getPreferredSize());
        stack.doLayout();
        assertEquals(label.getPreferredSize().width, label.getWidth(), "the label is as wide as its text");
    }

    @Test
    void aFieldKeepsItsHeightWhenItsRowHasRoomToSpare() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to lay components out");
        new DefaultThemeProvider("flatlaf-light").install();
        JTextField field = Kit.field("用户名");
        JPanel row = Kit.fieldRow("用户名", field);
        JComponent caption = (JComponent) row.getComponent(0);
        JPanel page = new JPanel(new BorderLayout());
        page.add(row, BorderLayout.CENTER);
        page.setSize(400, row.getPreferredSize().height + 40);
        // Laid out by hand: a container that is not on a display ignores validate().
        page.doLayout();
        row.doLayout();
        assertEquals(field.getPreferredSize().height, field.getHeight(), "the field is as tall as it asks");
        assertEquals(row.getWidth(), field.getWidth(), "and as wide as its row");
        assertEquals(0, field.getY() - caption.getHeight() - UiTheme.px(6), "under its caption, six pixels down");
    }

    @Test
    void aLineOfControlsStartsAndEndsAtTheEdgesOfItsContainer() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to lay components out");
        new DefaultThemeProvider("flatlaf-light").install();
        JPanel line = new JPanel(new Kit.Inline(8));
        JLabel first = Kit.meta("共 7 篇");
        JLabel second = Kit.meta("第 1 / 12 页");
        JLabel hidden = Kit.meta("somewhere else");
        hidden.setVisible(false);
        line.add(first);
        line.add(hidden);
        line.add(second);
        Dimension wanted = line.getPreferredSize();
        line.setSize(wanted.width, wanted.height + 20);
        line.doLayout();
        assertEquals(0, first.getX(), "nothing is left before the first control");
        assertEquals(line.getWidth(), second.getX() + second.getWidth(), "nothing is left after the last");
        assertEquals(UiTheme.px(8), second.getX() - first.getWidth(), "a hidden control leaves no gap");
    }

    @Test
    void aFormIsOnlyAsTallAsItsComplaintNeeds() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to lay components out");
        new DefaultThemeProvider("flatlaf-light").install();
        JDialog dialog = new JDialog((Frame) null);
        try {
            SwingUtilities.invokeAndWait(() -> {
                ProblemLabel problem = complaintForm(dialog, twoLineComplaint());
                // A window is sized where it is always handled, on the event dispatch thread.
                Kit.fit(dialog);
                assertEquals(lineHeight(problem), problem.getHeight(), "the complaint is one line where it lies");
                assertEquals(UiTheme.px(348), problem.getWidth(), "as wide as the form");
            });
            settle(dialog);
            SwingUtilities.invokeAndWait(() -> assertEquals(contentHeight(dialog), roomForContent(dialog),
                    "and the form is only as tall as that leaves it"));
        } finally {
            dialog.dispose();
        }
    }

    @Test
    void aWindowThatKeepsTheHeightItMeasuredFirstIsFittedAllTheSame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "A display is needed to lay components out");
        new DefaultThemeProvider("flatlaf-light").install();
        KeepingFirstSize dialog = new KeepingFirstSize();
        try {
            SwingUtilities.invokeAndWait(() -> {
                complaintForm(dialog, twoLineComplaint());
                // As on macOS when an older size arrives while a pack resizes the window: the window is not told
                // it was sized, keeps the height it measured before it was laid out, and packing it again does nothing.
                dialog.keeping = true;
                dialog.pack();
                dialog.keeping = false;
                dialog.pack();
                assertTrue(roomForContent(dialog) > contentHeight(dialog), "packed twice, the form is too tall");
                Kit.fit(dialog);
                assertEquals(contentHeight(dialog) + dialog.getInsets().top + dialog.getInsets().bottom,
                        dialog.getPreferredSize().height, "and fitting gives the form its height");
            });
            settle(dialog);
            SwingUtilities.invokeAndWait(() -> assertEquals(contentHeight(dialog), roomForContent(dialog),
                    "and the window is only as tall as that leaves it"));
        } finally {
            dialog.dispose();
        }
    }

    /** A dialog that is not invalidated while it keeps a size, as one is not when a pack is told it changed nothing. */
    private static final class KeepingFirstSize extends JDialog {
        private boolean keeping;

        KeepingFirstSize() {
            super((Frame) null);
        }

        @Override
        public void invalidate() {
            if (!keeping) {
                super.invalidate();
            }
        }
    }

    /**
     * A complaint that takes two lines in the width a form that has not been sized yet assumes for it, and one
     * line in the width the form turns out to have.
     */
    private static String twoLineComplaint() {
        String complaint = "用户名「";
        while (WrappedLabel.widthOf(complaint + "」已存在，请换一个", UiTheme.font(Font.PLAIN, 13))
                < UiTheme.px(300)) {
            complaint += "a";
        }
        return complaint + "」已存在，请换一个";
    }

    /**
     * Puts a form in a dialog and complains in it, and gives the line that complains. The form is as wide as one
     * with a button across its foot, which is wider than the complaint is first measured at.
     */
    private static ProblemLabel complaintForm(JDialog dialog, String complaint) {
        ProblemLabel problem = new ProblemLabel();
        JComponent foot = (JComponent) Box.createRigidArea(new Dimension(UiTheme.px(348), 0));
        dialog.setContentPane(Kit.stack(problem, Kit.gap(24), Kit.fieldRow("用户名", Kit.field(null)), Kit.gap(24),
                foot));
        problem.report(complaint);
        return problem;
    }

    /** The height the form in a dialog asks for. */
    private static int contentHeight(JDialog dialog) {
        return dialog.getContentPane().getPreferredSize().height;
    }

    /** The height a dialog leaves for its form, under its title bar. */
    private static int roomForContent(JDialog dialog) {
        Insets insets = dialog.getInsets();
        return dialog.getHeight() - insets.top - insets.bottom;
    }

    /**
     * macOS tells a window the size it was given a moment after it was given it, and an older size in between, so
     * the window is left alone until it has kept the size its content asks for a while. One that never does is
     * given up on after five seconds, and the caller's assertion tells of it.
     */
    private static void settle(JDialog dialog) throws Exception {
        long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        long keptSince = -1;
        while (System.nanoTime() < giveUp) {
            Thread.sleep(20);
            if (!fitted(dialog)) {
                keptSince = -1;
            } else if (keptSince < 0) {
                keptSince = System.nanoTime();
            } else if (System.nanoTime() - keptSince >= TimeUnit.MILLISECONDS.toNanos(250)) {
                return;
            }
        }
    }

    /** Whether the window has the size its content asks for, read where a window is always handled. */
    private static boolean fitted(JDialog dialog) throws Exception {
        boolean[] fitted = new boolean[1];
        SwingUtilities.invokeAndWait(() -> fitted[0] = dialog.getSize().equals(dialog.getPreferredSize()));
        return fitted[0];
    }

    private static int lineHeight(JComponent component) {
        return component.getFontMetrics(component.getFont()).getHeight();
    }

    /** A picture at the given scale and metric setting, with the margin every picture here leaves at its top left. */
    private static BufferedImage image(int scale, Object metrics, Consumer<Graphics2D> drawing) {
        BufferedImage image = new BufferedImage(600 * scale, 60 * scale, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.scale(scale, scale);
        g.translate(10, 10);
        g.setColor(Color.BLACK);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, metrics);
        drawing.accept(g);
        g.dispose();
        return image;
    }

    /** The first and the last column of an image in which a glyph left its mark. */
    private static int[] ink(BufferedImage image) {
        int first = -1;
        int last = -1;
        for (int x = 0; x < image.getWidth(); x++) {
            for (int y = 0; y < image.getHeight(); y++) {
                if ((image.getRGB(x, y) >>> 24) >= INK) {
                    if (first < 0) {
                        first = x;
                    }
                    last = x;
                    break;
                }
            }
        }
        assertTrue(first >= 0, "something was drawn");
        return new int[]{first, last};
    }
}
