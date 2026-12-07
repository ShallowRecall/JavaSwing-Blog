package com.zyproject.ui;

import javax.swing.JComponent;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;

/** A round initial that stands in for a portrait. */
final class Avatar extends JComponent {
    private final int edge;
    private final String initial;

    Avatar(String name, int size) {
        edge = UiTheme.px(size);
        initial = name == null || name.isBlank() ? "?" : name.strip().substring(0, 1).toUpperCase();
        setFont(UiTheme.font(Font.BOLD, size * 0.44f));
        setOpaque(false);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(edge, edge);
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
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(UiTheme.get().selected());
            g2.fill(new Ellipse2D.Float(0, 0, edge, edge));
            FontMetrics metrics = g2.getFontMetrics();
            g2.setColor(UiTheme.get().accentText());
            g2.drawString(initial, (edge - metrics.stringWidth(initial)) / 2f,
                    (edge - metrics.getHeight()) / 2f + metrics.getAscent());
        } finally {
            g2.dispose();
        }
    }
}
