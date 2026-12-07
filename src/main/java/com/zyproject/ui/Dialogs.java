package com.zyproject.ui;

import javax.swing.AbstractAction;
import javax.swing.Box;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * The small windows of the application, which take the place of the message boxes of the look and feel: a
 * question with two answers, a message to read, and the About box. Each shows a mark in the color of how serious
 * it is above a title and a sentence or two, and closes with Esc as well as with its buttons.
 */
final class Dialogs {
    /** How serious what a window says is, which gives its mark its color. */
    enum Mood {
        /** Something was done. */
        NOTICE,
        /** Something would be lost. */
        CAUTION,
        /** Something went wrong. */
        PROBLEM
    }

    /**
     * As wide, and with the same margins, as the form that creates an account, so that the small windows agree.
     * It is not named WIDTH: inside the windows below, which are components, the plain name WIDTH is the one
     * every component inherits from ImageObserver, whose value is 1.
     */
    private static final int SHEET_WIDTH = 420;
    private static final int SHEET_SIDE = 36;
    /** The height a long message takes before the rest of it is reached by scrolling. */
    private static final int MESSAGE_HEIGHT = 240;

    private Dialogs() {
    }

    /**
     * Asks whether to go ahead with something that cannot be undone, and returns true only when the action's own
     * button was used. The cancel button, Enter, Esc, and the close box all answer no.
     */
    static boolean confirm(Component owner, Mood mood, Icon icon, String title, String text, JButton action) {
        boolean[] agreed = new boolean[1];
        show(() -> agreed[0] = new Sheet(owner, title, mood, icon, text, action).open());
        return agreed[0];
    }

    /** Shows a message until it is dismissed. A window without an owner is kept above the others. */
    static void tell(Component owner, Mood mood, Icon icon, String title, String text) {
        show(() -> new Sheet(owner, title, mood, icon, text, null).open());
    }

    /** Says what the application is and which version of it is running. */
    static void about(Component owner) {
        show(() -> new About(owner).open());
    }

    /** Opens a window on the event dispatch thread. A listener is already on it, where waiting for it is refused. */
    private static void show(Runnable open) {
        if (SwingUtilities.isEventDispatchThread()) {
            open.run();
        } else {
            UiSupport.onEventQueue(open);
        }
    }

    /**
     * A button the keyboard can reach, since a dialog has to be answerable without a pointer while the buttons of
     * the main windows take no focus. The one the keyboard is on is outlined in a color of its own.
     */
    private static JButton reachable(JButton button) {
        button.setFocusable(true);
        UiTheme.Palette theme = UiTheme.get();
        Object kind = button.getClientProperty("FlatLaf.styleClass");
        Color outline = "primary".equals(kind) ? theme.onAccent()
                : "danger".equals(kind) ? theme.dangerText() : theme.accent();
        button.putClientProperty("FlatLaf.style", "innerFocusWidth: 2; focusColor: " + UiTheme.hex(outline));
        return button;
    }

    /** What the small windows share: the application's icon, closing with Esc, and being kept above an IDE. */
    private abstract static class SmallDialog extends JDialog {
        SmallDialog(Component owner, String title) {
            super(windowOf(owner), title, modalityOf(owner));
            setIconImages(BrandMark.images());
            setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            setResizable(false);
            // Without an owner the window is kept above the others, where an IDE that stays in front can not hide it.
            setAlwaysOnTop(getOwner() == null);
            JRootPane root = getRootPane();
            root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                    .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
            root.getActionMap().put("close", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    setVisible(false);
                }
            });
        }

        /** Shows the window over its owner, or in the middle of the screen without one, until it is closed. */
        boolean open() {
            pack();
            setLocationRelativeTo(getOwner());
            setVisible(true);
            dispose();
            return answer();
        }

        /** What the window was closed with. */
        abstract boolean answer();

        /** Asks for the keyboard as soon as the window is up, which is also what answers it by default. */
        void startOn(JButton button) {
            addWindowListener(new WindowAdapter() {
                @Override
                public void windowOpened(WindowEvent event) {
                    button.requestFocusInWindow();
                }
            });
        }

        private static Window windowOf(Component owner) {
            return owner == null ? null : SwingUtilities.getWindowAncestor(owner);
        }

        /** A window without an owner blocks every window, since there is none it could belong to. */
        private static ModalityType modalityOf(Component owner) {
            return windowOf(owner) == null ? ModalityType.APPLICATION_MODAL : ModalityType.DOCUMENT_MODAL;
        }
    }

    /**
     * A mark, a title, a message, and the buttons that answer it. Enter is the safe answer wherever the keyboard is.
     */
    static final class Sheet extends SmallDialog {
        private boolean agreed;

        /** With an action the window asks whether to go ahead; without one it has only something to say. */
        Sheet(Component owner, String title, Mood mood, Icon icon, String text, JButton action) {
            super(owner, title);
            JButton yes = reachable(action == null ? Kit.primary("好") : action);
            // To a question the filled button is the way back; what cannot be undone is the one that stands back.
            JButton no = action == null ? null : reachable(Kit.primary("取消"));
            yes.addActionListener(event -> {
                agreed = true;
                setVisible(false);
            });
            if (no != null) {
                no.addActionListener(event -> setVisible(false));
            }
            getRootPane().setDefaultButton(no == null ? yes : no);
            setContentPane(buildContent(mood, icon, text, yes, no));
            // A question opens with the keyboard on the way back.
            startOn(no == null ? yes : no);
        }

        @Override
        boolean answer() {
            return agreed;
        }

        private JPanel buildContent(Mood mood, Icon icon, String text, JButton yes, JButton no) {
            JPanel page = new JPanel(new BorderLayout(0, UiTheme.px(24)));
            page.setBackground(UiTheme.get().surface());
            page.setBorder(UiTheme.pad(32, SHEET_SIDE, 28, SHEET_SIDE));

            JPanel head = Kit.stack(new Mark(mood, icon), Kit.gap(18), Kit.title(getTitle()), Kit.gap(6));
            // However short the message, the window is as wide as a long one needs it to be.
            head.setPreferredSize(
                    new Dimension(UiTheme.px(SHEET_WIDTH - SHEET_SIDE * 2), head.getPreferredSize().height));
            page.add(head, BorderLayout.NORTH);

            Message message = new Message(text);
            JScrollPane body = Kit.scroll(message);
            int height = Math.min(UiTheme.px(MESSAGE_HEIGHT), message.getPreferredSize().height);
            body.setPreferredSize(new Dimension(UiTheme.px(SHEET_WIDTH - SHEET_SIDE * 2), height));
            body.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
            page.add(body, BorderLayout.CENTER);

            page.add(no == null ? Kit.actions(yes) : Kit.actions(no, yes), BorderLayout.SOUTH);
            return page;
        }
    }

    /** A round mark in the tint of a mood, with the drawing of what the window says in the ink that goes with it. */
    private static final class Mark extends JComponent {
        private static final int SIZE = 40;
        private final Icon icon;

        Mark(Mood mood, Icon drawing) {
            UiTheme.Palette theme = UiTheme.get();
            setBackground(switch (mood) {
                case NOTICE -> theme.selected();
                case CAUTION -> theme.notices().background();
                case PROBLEM -> theme.dangerHover();
            });
            setForeground(switch (mood) {
                case NOTICE -> theme.accentText();
                case CAUTION -> theme.notices().text();
                case PROBLEM -> theme.dangerText();
            });
            icon = Icons.enlarged(drawing, 1.25f);
            Dimension size = new Dimension(UiTheme.px(SIZE), UiTheme.px(SIZE));
            setPreferredSize(size);
            setMinimumSize(size);
            setMaximumSize(size);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getBackground());
                g2.fill(new Ellipse2D.Float(0, 0, getWidth(), getHeight()));
                icon.paintIcon(this, g2, (getWidth() - icon.getIconWidth()) / 2,
                        (getHeight() - icon.getIconHeight()) / 2);
            } finally {
                g2.dispose();
            }
        }
    }

    /**
     * The text of a message, wrapped to the width of its window. Where a stretch has no break in it, as the
     * address of a database in an error has none, it is cut where the line ends instead of running past the edge.
     */
    static final class Message extends JComponent implements Scrollable {
        /** A one-pixel image is the cheapest way to measure text in whole pixels, the way WrappedLabel does. */
        private static final Graphics2D SCRATCH =
                new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();

        private final String text;
        private int measuredWidth = -1;

        Message(String text) {
            this.text = text == null ? "" : text;
            setFont(UiTheme.font(Font.PLAIN, 13));
            setForeground(UiTheme.get().secondary());
            setOpaque(false);
        }

        @Override
        public void setBounds(int x, int y, int width, int height) {
            super.setBounds(x, y, width, height);
            if (width > 0 && width != measuredWidth) {
                measuredWidth = width;
                revalidate();
            }
        }

        @Override
        public Dimension getPreferredSize() {
            int width = measuredWidth > 0 ? measuredWidth : UiTheme.px(SHEET_WIDTH - SHEET_SIDE * 2);
            return new Dimension(width, linesAt(width).size() * getFontMetrics(getFont()).getHeight());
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
            int y = 0;
            g.setColor(getForeground());
            for (String line : linesAt(getWidth())) {
                g.drawString(line, 0, y + metrics.getAscent());
                y += metrics.getHeight();
            }
        }

        /** The lines of the text in a width: where a sentence breaks, and inside what has no break in it. */
        List<String> linesAt(int width) {
            List<String> lines = new ArrayList<>();
            Font font = getFont();
            FontMetrics whole = SCRATCH.getFontMetrics(font);
            for (String line : WrappedLabel.breakLines(text, font, width)) {
                int start = 0;
                while (start < line.length() && !fits(line.substring(start), font, whole, width)) {
                    int end = start + 1;
                    while (end < line.length() && fits(line.substring(start, end + 1), font, whole, width)) {
                        end++;
                    }
                    lines.add(line.substring(start, end));
                    start = end;
                }
                // An empty line is the space between two paragraphs; a line that was cut whole leaves nothing.
                if (line.isEmpty() || start < line.length()) {
                    lines.add(line.substring(start));
                }
            }
            return lines;
        }

        /** Whether a stretch is drawn within the width, whether its glyphs are given whole pixels or fractions. */
        private static boolean fits(String piece, Font font, FontMetrics whole, int width) {
            return WrappedLabel.widthOf(piece, font) <= width && whole.stringWidth(piece) <= width;
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return getFontMetrics(getFont()).getHeight();
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            // A page at a time, in whole lines, so that the line a page starts on is never cut in two.
            int line = getFontMetrics(getFont()).getHeight();
            return Math.max(line, visibleRect.height / line * line);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /** The window that says what the application is; what it shows sits in the middle of it. */
    static final class About extends SmallDialog {
        About(Component owner) {
            super(owner, "关于 JavaSwing Blog");
            JButton close = reachable(Kit.primary("关闭"));
            close.addActionListener(event -> setVisible(false));
            getRootPane().setDefaultButton(close);
            setContentPane(buildContent(close));
            startOn(close);
        }

        @Override
        boolean answer() {
            return true;
        }

        private JPanel buildContent(JButton close) {
            JPanel page = new JPanel(new BorderLayout(0, UiTheme.px(28)));
            page.setBackground(UiTheme.get().surface());
            page.setBorder(UiTheme.pad(40, SHEET_SIDE, 32, SHEET_SIDE));

            Box column = Box.createVerticalBox();
            column.add(centered(new JLabel(BrandMark.icon(64))));
            column.add(Box.createVerticalStrut(UiTheme.px(20)));
            column.add(centered(Kit.title("JavaSwing Blog")));
            column.add(Box.createVerticalStrut(UiTheme.px(6)));
            column.add(centered(Kit.text("写作、阅读与评论，都在一个安静的桌面窗口里。", Font.PLAIN, 13,
                    UiTheme.get().secondary())));
            column.add(Box.createVerticalStrut(UiTheme.px(16)));
            // The version is in the manifest of the jar; from a folder of classes there is none to show.
            String version = Dialogs.class.getPackage().getImplementationVersion();
            if (version != null && !version.isBlank()) {
                column.add(centered(Kit.meta("版本 " + version)));
                column.add(Box.createVerticalStrut(UiTheme.px(2)));
            }
            column.add(centered(Kit.meta("JDK 17 · Swing · FlatLaf")));

            JPanel middle = Kit.middle(column);
            middle.setPreferredSize(
                    new Dimension(UiTheme.px(SHEET_WIDTH - SHEET_SIDE * 2), middle.getPreferredSize().height));
            page.add(middle, BorderLayout.CENTER);
            page.add(Kit.middle(close), BorderLayout.SOUTH);
            return page;
        }

        /** Puts an item in the middle of the column and keeps it at the size it asks for. */
        private static JComponent centered(JComponent item) {
            item.setAlignmentX(Component.CENTER_ALIGNMENT);
            item.setMaximumSize(item.getPreferredSize());
            return item;
        }
    }
}
