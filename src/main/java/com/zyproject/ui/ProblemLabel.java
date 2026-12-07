package com.zyproject.ui;

import javax.swing.JComponent;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.util.List;

/**
 * A line in a form, which wraps when its text is long. It explains what is wrong in the error color, with a mark in
 * front. A form may give it a hint to show instead while nothing is wrong, or ask it to keep its height, so that a
 * complaint does not move the form; without either it is not visible.
 */
final class ProblemLabel extends JComponent {
    private String hint = "";
    private String message = "";
    private boolean problem;
    private boolean reserved;
    private int measuredWidth = -1;

    ProblemLabel() {
        setFont(UiTheme.font(Font.PLAIN, 13));
        setForeground(UiTheme.get().secondary());
        setVisible(false);
    }

    /** The hint or the problem on show. */
    String getText() {
        return message;
    }

    /** Whether the line is complaining; while it is not, it shows the hint the form gave, if it gave one. */
    boolean complains() {
        return problem;
    }

    /** The text to show while the form has nothing to complain about. */
    void setHint(String text) {
        hint = text == null ? "" : text;
        show(!problem ? hint : message);
    }

    /** Keeps the height of the line while it has nothing to say. */
    void reserve() {
        reserved = true;
        show(message);
    }

    /** Explains what is wrong, or goes back to the hint for null or an empty message. */
    void report(String text) {
        problem = text != null && !text.isEmpty();
        show(problem ? text : hint);
    }

    private void show(String text) {
        message = text;
        setForeground(problem ? UiTheme.get().dangerText() : UiTheme.get().secondary());
        setVisible(reserved || !message.isEmpty());
        revalidate();
        repaint();
    }

    private int mark() {
        return problem ? Icons.alert().getIconWidth() + UiTheme.px(8) : 0;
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
        int width = measuredWidth > 0 ? measuredWidth : UiSupport.widthOf(getParent(), WrappedLabel.FALLBACK_WIDTH);
        int indent = mark();
        int height = Math.max(getFontMetrics(getFont()).getHeight(), indent > 0 ? Icons.alert().getIconHeight() : 0);
        return new Dimension(Math.max(1, width),
                Math.max(height, WrappedLabel.heightOf(message, this, Math.max(1, width - indent))));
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
        int line = metrics.getHeight();
        List<String> lines = WrappedLabel.breakLines(message, getFont(), Math.max(1, getWidth() - mark()));
        int indent = mark();
        g.setColor(getForeground());
        int y = 0;
        for (String text : lines) {
            g.drawString(text, indent, y + metrics.getAscent());
            y += line;
        }
        if (indent > 0) {
            int size = Icons.alert().getIconHeight();
            Icons.alert().paintIcon(this, g, 0, Math.max(0, (line - size) / 2));
        }
    }
}
