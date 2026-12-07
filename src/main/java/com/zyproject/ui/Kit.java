package com.zyproject.ui;

import com.formdev.flatlaf.util.UIScale;
import com.zyproject.domain.ArticleStatus;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.JTextField;
import javax.swing.border.Border;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.geom.RoundRectangle2D;

/** Builds the controls every screen shares, so fonts, spacing, and colors are decided in one place. */
final class Kit {
    private Kit() {
    }

    //---- buttons ---------------------------------------------------------------

    /** The action a screen most wants taken: filled with the accent color. */
    static JButton primary(String text) {
        return primary(null, text);
    }

    static JButton primary(Icon icon, String text) {
        return button("primary", icon, text);
    }

    /** An ordinary action. */
    static JButton secondary(String text) {
        return secondary(null, text);
    }

    static JButton secondary(Icon icon, String text) {
        return button(null, icon, text);
    }

    /** An action of little weight, which shows a background only under the pointer. */
    static JButton quiet(String text) {
        return quiet(null, text);
    }

    static JButton quiet(Icon icon, String text) {
        return button("quiet", icon, text);
    }

    /** A word that acts when clicked, such as "删除" at the end of a row; it colors itself only under the pointer. */
    static JButton link(String text, Color color) {
        JButton button = button("quiet", null, text);
        button.setFont(UiTheme.font(Font.PLAIN, 12));
        button.setForeground(color);
        button.setMargin(new Insets(1, 8, 1, 8));
        return button;
    }

    /** An action that removes something or refuses it. */
    static JButton danger(Icon icon, String text) {
        return button("danger", icon, text);
    }

    /** A button with no text, such as a pager arrow. The description is read aloud and shown as a tooltip. */
    static JButton iconButton(Icon icon, String description) {
        JButton button = button(null, icon, null);
        button.setToolTipText(description);
        button.getAccessibleContext().setAccessibleDescription(description);
        return button;
    }

    private static JButton button(String style, Icon icon, String text) {
        JButton button = new JButton(text, icon);
        if (style != null) {
            button.putClientProperty("FlatLaf.styleClass", style);
        }
        if (icon != null) {
            button.setIconTextGap(UiTheme.px(6));
        }
        button.setFocusable(false);
        return button;
    }

    /** A button as tall as the fields around it, for a form's one full-width action. */
    static JButton tall(JButton button) {
        button.setMargin(new Insets(11, 16, 11, 16));
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, button.getPreferredSize().height));
        return button;
    }

    /** The height of an ordinary button and of the fields around it. */
    static int controlHeight() {
        return new JButton("Ag").getPreferredSize().height;
    }

    //---- text ------------------------------------------------------------------

    static JLabel title(String text) {
        return text(text, Font.BOLD, 20, UiTheme.get().text());
    }

    static JLabel heading(String text) {
        return text(text, Font.BOLD, 15, UiTheme.get().text());
    }

    static JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(UiTheme.get().text());
        return label;
    }

    /** A caption or a piece of metadata. */
    static JLabel meta(String text) {
        return text(text, Font.PLAIN, 12, UiTheme.get().secondary());
    }

    static JLabel text(String text, int style, float size, Color color) {
        JLabel label = new Text(text);
        label.setFont(UiTheme.font(style, size));
        label.setForeground(color);
        return label;
    }

    //---- inputs ----------------------------------------------------------------

    static JTextField field(String placeholder) {
        return field(null, placeholder);
    }

    /** A text field; the placeholder says what belongs in it and an icon may sit at its leading end. */
    static JTextField field(Icon leading, String placeholder) {
        JTextField field = new JTextField(20);
        if (placeholder != null) {
            field.putClientProperty("JTextField.placeholderText", placeholder);
        }
        if (leading != null) {
            field.putClientProperty("JTextField.leadingIcon", leading);
        }
        return field;
    }

    /** A text field with the given width in design pixels. */
    static JTextField field(Icon leading, String placeholder, int width) {
        JTextField field = field(leading, placeholder);
        // A field that has columns answers every question about its size with the room they take, and never
        // with the size its caller chose for it. Asked about by none, it takes the one set here.
        int height = field.getPreferredSize().height;
        field.setColumns(0);
        field.setPreferredSize(new Dimension(UiTheme.px(width), height));
        return field;
    }

    static JPasswordField secret() {
        return secret("输入密码");
    }

    static JPasswordField secret(String placeholder) {
        JPasswordField field = new JPasswordField(20);
        if (placeholder != null) {
            field.putClientProperty("JTextField.placeholderText", placeholder);
        }
        return field;
    }

    /** A caption above the input it names; {@link FieldRow} says how the two are placed. */
    static JPanel fieldRow(String caption, JComponent input) {
        JPanel row = new JPanel(new FieldRow());
        row.setOpaque(false);
        JLabel label = label(caption);
        label.setLabelFor(input);
        row.add(label);
        row.add(input);
        return row;
    }

    /**
     * A box to write several lines in that has the look of a field: the area wraps its lines and scrolls inside
     * a rounded outline.
     */
    static JScrollPane note(EditorArea area, int rows) {
        UiTheme.Palette theme = UiTheme.get();
        area.setRows(rows);
        area.setMargin(UIScale.scale(new Insets(8, 12, 8, 12)));
        JScrollPane box = scroll(area, theme.field());
        // The box is painted by its border alone; an opaque scroll pane would show square corners behind it.
        box.setOpaque(false);
        box.getViewport().setOpaque(false);
        // Nor does a strip of the page's color belong inside it once the text has grown enough to scroll.
        box.getVerticalScrollBar().putClientProperty("FlatLaf.style", "track: " + UiTheme.hex(theme.field()));
        box.setBorder(rounded(theme.field(), theme.border(), 8, new Insets(0, 0, 0, 0)));
        return box;
    }

    //---- composition -----------------------------------------------------------

    /**
     * Sizes a window to what it holds, on the event dispatch thread. Text that wraps, such as a form's complaint,
     * is measured at the width it is laid out in, which is known only once the window has had a size: packing
     * lays it out, and it asks for the height of the lines it broke into. Packed once, a form with a one-line
     * complaint is left as tall as if it had two. So the window is packed again until it has the size its content
     * asks for, having forgotten each size it measured before: macOS may hand a window an older size while a pack
     * is resizing it, and AWT then takes the window for unchanged, so that packing it again only gives it the
     * size it measured first.
     */
    static void fit(Window dialog) {
        dialog.pack();
        for (int again = 0; again < 3; again++) {
            dialog.invalidate();
            Dimension wanted = dialog.getPreferredSize();
            if (wanted.equals(dialog.getSize())) {
                return;
            }
            dialog.pack();
        }
    }

    /**
     * Stacks components from the top. Each one starts at the left edge, stretches to the width of the
     * stack, and keeps the height it asks for; {@link #gap} puts space between them.
     */
    static JPanel stack(JComponent... items) {
        JPanel stack = new JPanel();
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stack.setOpaque(false);
        for (JComponent item : items) {
            item.setAlignmentX(Component.LEFT_ALIGNMENT);
            stack.add(item);
        }
        return stack;
    }

    /** Vertical space inside a stack. */
    static JComponent gap(int height) {
        JPanel space = new JPanel();
        space.setOpaque(false);
        space.setPreferredSize(new Dimension(0, UiTheme.px(height)));
        space.setMaximumSize(new Dimension(Integer.MAX_VALUE, UiTheme.px(height)));
        return space;
    }

    /** A hairline rule as wide as the column it is in. */
    static JComponent rule() {
        JPanel line = new JPanel();
        line.setBackground(UiTheme.get().divider());
        line.setPreferredSize(new Dimension(0, UiTheme.px(1)));
        line.setMaximumSize(new Dimension(Integer.MAX_VALUE, UiTheme.px(1)));
        return line;
    }

    /** Centers a stack vertically in the space it is given while letting it span the full width. */
    static JPanel centered(JComponent stack, int top, int left, int bottom, int right) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.weightx = 1;
        constraints.weighty = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.anchor = GridBagConstraints.CENTER;
        constraints.insets = UIScale.scale(new Insets(top, left, bottom, right));
        panel.add(stack, constraints);
        return panel;
    }

    /** A panel that keeps a component at the size it asks for, in the middle of the space it is given. */
    static JPanel middle(JComponent component) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        panel.add(component);
        return panel;
    }

    /**
     * The buttons that answer a form or a message, side by side at the right edge of the window, the last of them
     * ending where the fields above it do. A FlowLayout set to the right leaves its gap after the last button
     * instead, and ends short of the edge.
     */
    static JPanel actions(JButton... buttons) {
        JPanel row = new JPanel(new Inline(8));
        row.setOpaque(false);
        for (JButton button : buttons) {
            row.add(button);
        }
        JPanel actions = new JPanel(new BorderLayout());
        actions.setOpaque(false);
        actions.add(row, BorderLayout.EAST);
        return actions;
    }

    /**
     * Components side by side from the left edge, a gap apart, each keeping the size it asks for and standing in
     * the middle of the row. It is what a FlowLayout does on one line, except that a FlowLayout also leaves its
     * gap before the first component and after the last, which starts a row of filters further in than the table
     * under it and ends a row of buttons short of its edge. In a BorderLayout, WEST starts such a row at the left
     * edge and EAST ends it at the right one.
     */
    static final class Inline implements LayoutManager {
        private final int gap;

        /** gap is the space between two neighbors, in design pixels. */
        Inline(int gap) {
            this.gap = UiTheme.px(gap);
        }

        @Override
        public void addLayoutComponent(String name, Component component) {
        }

        @Override
        public void removeLayoutComponent(Component component) {
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            return sizeOf(parent);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return sizeOf(parent);
        }

        @Override
        public void layoutContainer(Container parent) {
            Insets edges = parent.getInsets();
            int room = parent.getHeight() - edges.top - edges.bottom;
            int x = edges.left;
            boolean leading = true;
            for (Component item : parent.getComponents()) {
                if (!item.isVisible()) {
                    continue;
                }
                if (!leading) {
                    x += gap;
                }
                leading = false;
                Dimension size = item.getPreferredSize();
                item.setBounds(x, edges.top + (room - size.height) / 2, size.width, size.height);
                x += size.width;
            }
        }

        private Dimension sizeOf(Container parent) {
            Insets edges = parent.getInsets();
            int width = 0;
            int height = 0;
            int shown = 0;
            for (Component item : parent.getComponents()) {
                if (!item.isVisible()) {
                    continue;
                }
                Dimension size = item.getPreferredSize();
                width += size.width;
                height = Math.max(height, size.height);
                shown++;
            }
            return new Dimension(edges.left + edges.right + width + gap * Math.max(0, shown - 1),
                    edges.top + edges.bottom + height);
        }
    }

    /**
     * A caption and under it, six pixels down, the input it names. Both are as wide as the row and as tall as they
     * ask, and they stay at the top of a row that is taller, where a BorderLayout would make the input fill the
     * row from edge to edge.
     */
    private static final class FieldRow implements LayoutManager {
        private final int gap = UiTheme.px(6);

        @Override
        public void addLayoutComponent(String name, Component component) {
        }

        @Override
        public void removeLayoutComponent(Component component) {
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            return sizeOf(parent);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return sizeOf(parent);
        }

        @Override
        public void layoutContainer(Container parent) {
            Insets edges = parent.getInsets();
            int width = parent.getWidth() - edges.left - edges.right;
            int y = edges.top;
            boolean first = true;
            for (Component part : parent.getComponents()) {
                if (!part.isVisible()) {
                    continue;
                }
                if (!first) {
                    y += gap;
                }
                first = false;
                int height = part.getPreferredSize().height;
                part.setBounds(edges.left, y, width, height);
                y += height;
            }
        }

        private Dimension sizeOf(Container parent) {
            Insets edges = parent.getInsets();
            int width = 0;
            int height = 0;
            int shown = 0;
            for (Component part : parent.getComponents()) {
                if (!part.isVisible()) {
                    continue;
                }
                Dimension size = part.getPreferredSize();
                width = Math.max(width, size.width);
                height += size.height;
                shown++;
            }
            return new Dimension(edges.left + edges.right + width,
                    edges.top + edges.bottom + height + gap * Math.max(0, shown - 1));
        }
    }

    /** A scroll area without a border, in the color of its page rather than a grey gutter. */
    static JScrollPane scroll(JComponent view) {
        return scroll(view, UiTheme.get().surface());
    }

    static JScrollPane scroll(JComponent view, Color background) {
        JScrollPane scroll = new JScrollPane(view, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setBackground(background);
        scroll.getViewport().setBackground(background);
        scroll.getVerticalScrollBar().setUnitIncrement(UiTheme.px(16));
        return scroll;
    }

    /** Text laid out for reading, at the size used for the body of an article. */
    static ReaderPane reader(String content) {
        ReaderPane pane = new ReaderPane();
        Font font = UiTheme.font(Font.PLAIN, 15);
        pane.setForeground(UiTheme.get().text());
        pane.setText(content == null ? "" : content);
        StyledDocument document = pane.getStyledDocument();
        SimpleAttributeSet paragraph = new SimpleAttributeSet();
        StyleConstants.setLineSpacing(paragraph, 0.55f);
        document.setParagraphAttributes(0, document.getLength(), paragraph, false);
        SimpleAttributeSet letter = new SimpleAttributeSet();
        StyleConstants.setFontFamily(letter, font.getFamily());
        StyleConstants.setFontSize(letter, font.getSize());
        document.setCharacterAttributes(0, document.getLength(), letter, false);
        pane.setCaretPosition(0);
        return pane;
    }

    /** A status as a small rounded label, in the color its meaning is given across the application. */
    static StatusChip statusChip(ArticleStatus status) {
        return new StatusChip(status);
    }

    /** A neutral rounded label for such things as a category or a tag. */
    static Pill pill(String text) {
        return new Pill(text, UiTheme.get().secondary(), UiTheme.get().hover());
    }

    static Avatar avatar(String name, int size) {
        return new Avatar(name, size);
    }

    /** Fills a component with a rounded rectangle, optionally outlined: the writing area uses it as paper. */
    static Border rounded(Color fill, Color outline, int arc, Insets padding) {
        return new RoundedFill(fill, outline, arc, UIScale.scale(padding));
    }

    private static final class RoundedFill implements Border {
        private final Color fill;
        private final Color outline;
        private final int arc;
        private final Insets padding;

        RoundedFill(Color fill, Color outline, int arc, Insets padding) {
            this.fill = fill;
            this.outline = outline;
            this.arc = arc;
            this.padding = padding;
        }

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                float radius = UiTheme.px(arc);
                g2.setColor(fill);
                g2.fill(new RoundRectangle2D.Float(x, y, width, height, radius, radius));
                if (outline != null) {
                    g2.setColor(outline);
                    g2.setStroke(new BasicStroke(UiTheme.px(1f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, width - 1f, height - 1f,
                            Math.max(1, radius - 1), Math.max(1, radius - 1)));
                }
            } finally {
                g2.dispose();
            }
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(padding.top, padding.left, padding.bottom, padding.right);
        }

        @Override
        public boolean isBorderOpaque() {
            return false;
        }
    }

    /**
     * A label wide enough for its text however the screen draws it. FontMetrics, which gives a label its width,
     * counts every glyph in whole pixels, while a screen that draws text with fractional advances, as Windows
     * does with ClearType, ends a word a pixel or two further on, where the label has already been cut off.
     */
    private static final class Text extends JLabel {
        private String measured = "";
        private Font measuredIn;
        private int slack;

        Text(String text) {
            super(text);
        }

        /** The pixels the text may need beyond what FontMetrics counts. */
        private int slack() {
            String text = getText() == null ? "" : getText();
            if (!text.equals(measured) || !getFont().equals(measuredIn)) {
                measured = text;
                measuredIn = getFont();
                slack = Math.max(0, (int) Math.ceil(WrappedLabel.widthOf(text, measuredIn))
                        - getFontMetrics(measuredIn).stringWidth(text));
            }
            return slack;
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            size.width += slack();
            return size;
        }

        @Override
        public Dimension getMinimumSize() {
            Dimension size = super.getMinimumSize();
            size.width += slack();
            return size;
        }

        @Override
        public Dimension getMaximumSize() {
            // A BoxLayout gives an item as much width as it may take, and would otherwise give the text only
            // what FontMetrics counts.
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            int extra = slack();
            int alignment = getHorizontalAlignment();
            if (alignment == LEADING) {
                alignment = getComponentOrientation().isLeftToRight() ? LEFT : RIGHT;
            }
            if (extra == 0 || alignment == LEFT) {
                super.paintComponent(g);
                return;
            }
            // The text is still placed by the width FontMetrics gives it, so it moves over with the room it was
            // given: half of it when it is centered and all of it when it ends at the edge.
            Graphics placed = g.create();
            try {
                placed.translate(alignment == CENTER ? extra / 2 : extra, 0);
                super.paintComponent(placed);
            } finally {
                placed.dispose();
            }
        }
    }
}
