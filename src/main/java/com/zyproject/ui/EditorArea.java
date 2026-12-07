package com.zyproject.ui;

import javax.swing.JTextArea;
import javax.swing.text.View;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Insets;

/**
 * Where text is written. A JTextArea has no placeholder of its own, so this one paints it.
 */
class EditorArea extends JTextArea {
    /** The least height in design pixels of an area that grows, which is what a blank sheet is given. */
    private final int leastHeight;
    private final String placeholder;
    private int measuredWidth = -1;

    /** An area of the height it is given, which scrolls inside the box its page puts around it. */
    EditorArea(String placeholder) {
        this(placeholder, 0);
    }

    /**
     * An area as tall as its own text at the width it is given, and never shorter than leastHeight, so that the
     * page it sits on scrolls instead of the area and a short text ends at the foot of that page.
     */
    EditorArea(String placeholder, int leastHeight) {
        this.placeholder = placeholder;
        this.leastHeight = UiTheme.px(leastHeight);
        setLineWrap(true);
        setWrapStyleWord(true);
        setFont(UiTheme.font(Font.PLAIN, 14));
        setOpaque(false);
        setMargin(new Insets(0, 0, 0, 0));
    }

    /** Whether the area follows the length of its text. */
    boolean grows() {
        return leastHeight > 0;
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        super.setBounds(x, y, width, height);
        if (grows() && width > 0 && width != measuredWidth) {
            // The text needs a different height at every width, so the layout is asked for again.
            measuredWidth = width;
            revalidate();
        }
    }

    @Override
    public Dimension getPreferredSize() {
        Insets insets = getInsets();
        if (!grows() || getWidth() <= 0) {
            return super.getPreferredSize();
        }
        View root = getUI().getRootView(this);
        int needed = leastHeight;
        if (root.getViewCount() > 0) {
            View body = root.getView(0);
            body.setSize(Math.max(1, getWidth() - insets.left - insets.right), Integer.MAX_VALUE);
            needed = Math.max(needed, (int) Math.ceil(body.getPreferredSpan(View.Y_AXIS)));
        }
        return new Dimension(getWidth(), needed + insets.top + insets.bottom);
    }

    @Override
    public Dimension getMaximumSize() {
        // A growing area also takes the height its sheet has spare, so that the whole sheet is a place to write.
        return grows() ? new Dimension(Integer.MAX_VALUE, Column.UNBOUNDED) : super.getMaximumSize();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (getText().isEmpty()) {
            Insets insets = getInsets();
            g.setColor(UiTheme.get().tertiary());
            g.drawString(placeholder, insets.left, insets.top + g.getFontMetrics().getAscent());
        }
    }
}
