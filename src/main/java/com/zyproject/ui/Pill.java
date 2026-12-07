package com.zyproject.ui;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/** A small rounded label with a short text, used for a status, a category, or a tag. */
class Pill extends JComponent {
    private static final int HEIGHT = 22;
    private static final int PADDING = 8;

    private String label = "";
    private Color textColor;
    private Color fill;
    private Color around;

    Pill() {
        setOpaque(false);
        setFont(UiTheme.font(Font.PLAIN, 12));
    }

    Pill(String label, Color textColor, Color fill) {
        this();
        setColors(label, textColor, fill);
    }

    void setColors(String label, Color textColor, Color fill) {
        this.label = label == null ? "" : label;
        this.textColor = textColor;
        this.fill = fill;
        repaint();
    }

    /** The color of what is behind the pill, which it paints first; null leaves that to whatever is already there. */
    void setAround(Color around) {
        this.around = around;
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics metrics = getFontMetrics(getFont());
        return new Dimension(metrics.stringWidth(label) + UiTheme.px(PADDING * 2), UiTheme.px(HEIGHT));
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (around != null) {
            g.setColor(around);
            g.fillRect(0, 0, getWidth(), getHeight());
        }
        int size = UiTheme.px(HEIGHT);
        int top = (getHeight() - size) / 2;
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fill);
            g2.fill(new RoundRectangle2D.Float(getInsets().left, top, getPreferredSize().width, size, size, size));
            g2.setColor(textColor);
            g2.setFont(getFont());
            FontMetrics metrics = g2.getFontMetrics();
            g2.drawString(label, getInsets().left + UiTheme.px(PADDING),
                    top + (size - metrics.getHeight()) / 2f + metrics.getAscent());
        } finally {
            g2.dispose();
        }
    }
}
