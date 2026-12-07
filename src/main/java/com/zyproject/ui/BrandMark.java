package com.zyproject.ui;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** The application's mark, a pen nib on a rounded tile. It is drawn, so it is crisp at every size and needs no asset files. */
final class BrandMark {
    private static final Color TILE_TOP = new Color(0x5B73F2);
    private static final Color TILE_BOTTOM = new Color(0x2E45BC);
    private static final Color INK = new Color(0x3450C4);

    private BrandMark() {
    }

    /** The mark as an icon with the given edge length in design pixels. */
    static Icon icon(int size) {
        int edge = UiTheme.px(size);
        return new Icon() {
            @Override
            public int getIconWidth() {
                return edge;
            }

            @Override
            public int getIconHeight() {
                return edge;
            }

            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                BrandMark.paint(g, x, y, edge);
            }
        };
    }

    /** Window icons from title bar to dock size, each rendered at its own pixel size. */
    static List<Image> images() {
        List<Image> images = new ArrayList<>();
        for (int size : new int[]{16, 24, 32, 48, 64, 128, 256, 512}) {
            images.add(image(size));
        }
        return List.copyOf(images);
    }

    static BufferedImage image(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            paint(g, 0, 0, size);
        } finally {
            g.dispose();
        }
        return image;
    }

    static void paint(Graphics graphics, int x, int y, int size) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.translate(x, y);
            g.scale(size / 64.0, size / 64.0);

            g.setPaint(new java.awt.GradientPaint(0, 0, TILE_TOP, 64, 64, TILE_BOTTOM));
            g.fill(new RoundRectangle2D.Float(0, 0, 64, 64, 17, 17));

            Path2D nib = new Path2D.Float();
            nib.moveTo(32, 54);
            nib.lineTo(17.5f, 38.5f);
            nib.curveTo(10, 30, 13, 15, 32, 10);
            nib.curveTo(51, 15, 54, 30, 46.5f, 38.5f);
            nib.closePath();
            g.setColor(Color.WHITE);
            g.fill(nib);

            g.setColor(INK);
            g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Float(32, 55, 32, 31.5f));
            g.fill(new Ellipse2D.Float(28.2f, 23.2f, 7.6f, 7.6f));
        } finally {
            g.dispose();
        }
    }
}
