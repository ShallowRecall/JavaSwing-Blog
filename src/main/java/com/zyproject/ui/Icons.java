package com.zyproject.ui;

import com.formdev.flatlaf.util.UIScale;

import javax.swing.Icon;
import javax.swing.UIManager;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;

/**
 * Line icons that are drawn when they are painted, so they stay sharp on HiDPI screens and take the color of the
 * component that shows them. Each icon fits a 16 by 16 box, which FlatLaf's user scale enlarges where it scales the
 * interface itself, and its outline is designed on a 24 unit grid.
 */
final class Icons {
    private static final int SIZE = 16;
    private static final double UNIT = (double) SIZE / 24;
    private static final Stroke STROKE = new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    /** A sheet with a folded corner and lines of text. */
    private static final Icon ARTICLE = icon(
            new Pen().m(15, 2).h(6).corner(4, 2, 4, 6, 2).v(18).corner(4, 20, 6, 20, 2).h(18)
                    .corner(20, 20, 20, 18, 2).v(7).z(),
            new Pen().m(15, 2).v(4).corner(15, 6, 17, 6, 2).h(19),
            new Pen().m(16, 13).h(8),
            new Pen().m(16, 17).h(8),
            new Pen().m(10, 9).h(8));
    /** A square with a pen laid across its open corner. */
    private static final Icon EDIT = icon(
            new Pen().m(12, 3).h(5).corner(3, 3, 3, 5, 2).v(19).corner(3, 21, 5, 21, 2).h(19)
                    .corner(21, 21, 21, 19, 2).v(12),
            new Pen().m(11.34, 15.49).l(20.11, 6.72).arc(18.69, 5.31, 2, 45, -180).l(8.09, 13.09)
                    .corner(8.09, 13.09, 9.5, 14.5, 0.6).l(10.91, 15.91).corner(10.91, 15.91, 12.32, 14.5, 0.6).z());
    /** A clipboard with a tick. */
    private static final Icon REVIEW = icon(
            new Pen().m(16, 4).h(18).corner(20, 4, 20, 6, 2).v(18).corner(20, 20, 18, 20, 2).h(6)
                    .corner(4, 20, 4, 18, 2).v(6).corner(4, 4, 6, 4, 2).h(8),
            new Pen().m(9, 2).h(15).corner(16, 2, 16, 3, 1).v(5).corner(16, 6, 15, 6, 1).h(9)
                    .corner(8, 6, 8, 5, 1).v(3).corner(8, 2, 9, 2, 1).z(),
            new Pen().m(9, 14).l(11, 16).l(15, 12));
    private static final Icon PLUS = icon(
            new Pen().m(5, 12).h(19),
            new Pen().m(12, 5).v(19));
    private static final Icon SEARCH = icon(
            circle(11, 11, 7.5),
            new Pen().m(16.4, 16.4).l(20.6, 20.6));
    private static final Icon CHEVRON_LEFT = icon(new Pen().m(15, 18).l(9, 12).l(15, 6));
    private static final Icon CHEVRON_RIGHT = icon(new Pen().m(9, 18).l(15, 12).l(9, 6));
    /** A hand with the thumb raised. */
    private static final Icon LIKE = icon(
            new Pen().m(6.6, 10.6).v(21.4),
            new Pen().m(15.2, 6.2).l(14.2, 10.3).h(19.3).q(21.2, 10.3, 21.2, 12.6).l(19, 20.2)
                    .q(18.6, 21.6, 17.2, 21.6).h(4.6).q(3, 21.6, 3, 20).v(12).q(3, 10.4, 4.6, 10.4).h(7.2)
                    .q(9, 10.4, 9.8, 8.9).l(13, 2.3).q(15.6, 2.9, 15.2, 6.2).z());
    private static final Icon CHECK = icon(new Pen().m(20, 6.5).l(9.5, 17).l(4, 11.5));
    private static final Icon REJECT = icon(
            new Pen().m(6, 6).l(18, 18),
            new Pen().m(18, 6).l(6, 18));
    /**
     * An eye with a slash through it. The lids and the pupil stop short of the slash so that the lines stay apart
     * at small sizes.
     */
    private static final Icon OFFLINE = icon(
            new Pen().arc(12, 15, 10, 197.4, 27.1),
            new Pen().arc(12, 15, 10, 250.1, 92.5),
            new Pen().arc(12, 9, 10, 17.4, 27),
            new Pen().arc(12, 9, 10, 70, 92.6),
            new Pen().arc(12, 12, 3, 89, 92),
            new Pen().arc(12, 12, 3, 269, 92),
            new Pen().m(3.2, 3.2).l(20.8, 20.8));
    private static final Icon TRASH = icon(
            new Pen().m(3.2, 6).h(20.8),
            new Pen().m(18.6, 6).v(19).corner(18.6, 20.6, 17, 20.6, 1.6).h(7).corner(5.4, 20.6, 5.4, 19, 1.6).v(6),
            new Pen().m(8.4, 6).v(3.8).corner(8.4, 2.4, 9.8, 2.4, 1.4).h(14.2)
                    .corner(15.6, 2.4, 15.6, 3.8, 1.4).v(6),
            new Pen().m(10, 10.5).v(16.2),
            new Pen().m(14, 10.5).v(16.2));
    /** A paper plane pointing to the top right, with the fold from its tip. */
    private static final Icon SEND = icon(
            new Pen().m(21.3, 2.7).l(2.7, 9).l(10.3, 12.6).corner(10.3, 12.6, 14.6, 21.3, 1.6).l(14.6, 21.3).z(),
            new Pen().m(21.3, 2.7).l(11.64, 11.4));
    private static final Icon ALERT = icon(
            circle(12, 12, 9.3),
            new Pen().m(12, 7.4).v(12.9),
            circle(12, 16.3, 0.85).filled());
    /** An arrow entering a door. */
    private static final Icon LOGIN = icon(
            new Pen().m(15.5, 3).h(19).corner(21, 3, 21, 5, 2).v(19).corner(21, 21, 19, 21, 2).h(15.5),
            new Pen().m(9.6, 7.4).l(13.6, 12).l(9.6, 16.6),
            new Pen().m(3.4, 12).h(13.6));
    /** Two arrows chasing each other in a circle. */
    private static final Icon REFRESH = icon(
            new Pen().m(3, 12).arc(12, 12, 9, 180, 135).l(20.6, 8.3),
            new Pen().m(20.6, 3.4).v(8.3).h(15.9),
            new Pen().m(21, 12).arc(12, 12, 9, 0, 135).l(3.4, 15.7),
            new Pen().m(8.1, 15.7).h(3.4).v(20.6));
    /** A framed view with the sun over a hill. */
    private static final Icon IMAGE = icon(
            new Pen().m(5, 3).h(19).corner(21, 3, 21, 5, 2).v(19).corner(21, 21, 19, 21, 2).h(5)
                    .corner(3, 21, 3, 19, 2).v(5).corner(3, 3, 5, 3, 2).z(),
            circle(9, 9, 2),
            new Pen().m(21, 15).l(17.914, 11.914).arc(16.5, 13.328, 2, 315, -90).l(6, 21));
    private static final Icon COMMENT = icon(
            new Pen().m(20.8, 14.6).corner(20.8, 16.6, 18.8, 16.6, 2).h(7.2).l(3.2, 20.4).v(5.2)
                    .corner(3.2, 3.4, 5.2, 3.4, 2).h(18.8).corner(20.8, 3.4, 20.8, 5.4, 2).z());

    private Icons() {
    }

    static Icon article() {
        return ARTICLE;
    }

    static Icon edit() {
        return EDIT;
    }

    static Icon review() {
        return REVIEW;
    }

    static Icon plus() {
        return PLUS;
    }

    static Icon search() {
        return SEARCH;
    }

    static Icon chevronLeft() {
        return CHEVRON_LEFT;
    }

    static Icon chevronRight() {
        return CHEVRON_RIGHT;
    }

    static Icon like() {
        return LIKE;
    }

    static Icon check() {
        return CHECK;
    }

    static Icon reject() {
        return REJECT;
    }

    static Icon offline() {
        return OFFLINE;
    }

    static Icon trash() {
        return TRASH;
    }

    static Icon send() {
        return SEND;
    }

    static Icon alert() {
        return ALERT;
    }

    static Icon login() {
        return LOGIN;
    }

    static Icon refresh() {
        return REFRESH;
    }

    static Icon comment() {
        return COMMENT;
    }

    static Icon image() {
        return IMAGE;
    }

    /** The same drawing in a box factor times as large, for the mark of a page that has nothing to show yet. */
    static Icon enlarged(Icon icon, float factor) {
        return new Icon() {
            @Override
            public int getIconWidth() {
                return Math.round(icon.getIconWidth() * factor);
            }

            @Override
            public int getIconHeight() {
                return Math.round(icon.getIconHeight() * factor);
            }

            @Override
            public void paintIcon(Component component, Graphics g, int x, int y) {
                Graphics2D larger = (Graphics2D) g.create();
                try {
                    larger.translate(x, y);
                    larger.scale(factor, factor);
                    icon.paintIcon(component, larger, 0, 0);
                } finally {
                    larger.dispose();
                }
            }
        };
    }

    /** The icons are shared because they hold no state: the color is read from the component on every paint. */
    private static Icon icon(Pen... outlines) {
        return new Icon() {
            @Override
            public int getIconWidth() {
                return UIScale.scale(SIZE);
            }

            @Override
            public int getIconHeight() {
                return UIScale.scale(SIZE);
            }

            @Override
            public void paintIcon(Component component, Graphics g, int x, int y) {
                Graphics2D pen = (Graphics2D) g.create();
                try {
                    pen.translate(x, y);
                    pen.scale(getIconWidth() / (double) SIZE, getIconHeight() / (double) SIZE);
                    pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    // Straight lines snap to pixel rows on a screen that is not scaled, which keeps them dark.
                    pen.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_DEFAULT);
                    pen.setColor(colorOf(component));
                    pen.setStroke(STROKE);
                    for (Pen outline : outlines) {
                        if (outline.filled) {
                            pen.fill(outline.path);
                        } else {
                            pen.draw(outline.path);
                        }
                    }
                } finally {
                    pen.dispose();
                }
            }
        };
    }

    private static Color colorOf(Component component) {
        Color color;
        if (component == null) {
            color = UIManager.getColor("Label.foreground");
        } else if (component.isEnabled()) {
            color = component.getForeground();
        } else {
            color = UIManager.getColor("Label.disabledForeground");
        }
        if (color == null) {
            color = component == null || component.isEnabled() ? Color.BLACK : Color.GRAY;
        }
        return color;
    }

    private static Pen circle(double centerX, double centerY, double radius) {
        return new Pen().arc(centerX, centerY, radius, 0, 360).z();
    }

    /**
     * Traces one outline on the 24 unit grid, where (0, 0) is the top left corner and y grows downwards, and stores
     * it in the pixels of a 16 by 16 box.
     */
    private static final class Pen {
        private final Path2D.Double path = new Path2D.Double();
        private double lastX;
        private double lastY;
        private boolean filled;

        Pen m(double x, double y) {
            lastX = x;
            lastY = y;
            path.moveTo(x * UNIT, y * UNIT);
            return this;
        }

        Pen l(double x, double y) {
            lastX = x;
            lastY = y;
            path.lineTo(x * UNIT, y * UNIT);
            return this;
        }

        Pen h(double x) {
            return l(x, lastY);
        }

        Pen v(double y) {
            return l(lastX, y);
        }

        /**
         * Rounds the corner at (cx, cy): the line stops short of the corner, bends around it, and continues the same
         * distance toward (ex, ey), which only sets the direction of the line after the corner.
         */
        Pen corner(double cx, double cy, double ex, double ey, double radius) {
            double inX = cx - lastX;
            double inY = cy - lastY;
            double outX = ex - cx;
            double outY = ey - cy;
            double inLength = Math.hypot(inX, inY);
            double outLength = Math.hypot(outX, outY);
            double inUnitX = inX / inLength;
            double inUnitY = inY / inLength;
            double outUnitX = outX / outLength;
            double outUnitY = outY / outLength;
            double cosine = Math.max(-1, Math.min(1, inUnitX * outUnitX + inUnitY * outUnitY));
            double turn = Math.acos(cosine);
            // A corner sharper than 90 degrees needs more run-up; no run-up may pass the neighbouring points.
            double runUp = Math.min(radius * Math.tan(turn / 2), Math.min(inLength, outLength));
            double startX = cx - inUnitX * runUp;
            double startY = cy - inUnitY * runUp;
            // A positive cross product means the path turns clockwise on screen. The arc center lies to the right of
            // the incoming line in that case, and to its left otherwise.
            int clockwise = inUnitX * outUnitY - inUnitY * outUnitX >= 0 ? 1 : -1;
            double centerX = startX + clockwise * -inUnitY * radius;
            double centerY = startY + clockwise * inUnitX * radius;
            path.lineTo(startX * UNIT, startY * UNIT);
            appendArc(centerX, centerY, radius, startX, startY, clockwise * Math.toDegrees(turn));
            lastX = cx + outUnitX * runUp;
            lastY = cy + outUnitY * runUp;
            return this;
        }

        Pen q(double controlX, double controlY, double x, double y) {
            lastX = x;
            lastY = y;
            path.quadTo(controlX * UNIT, controlY * UNIT, x * UNIT, y * UNIT);
            return this;
        }

        /**
         * Appends a circular arc. Angles are in degrees as they read on screen: 0 is at 3 o'clock, 90 at 6 o'clock,
         * and a positive extent runs clockwise.
         */
        Pen arc(double centerX, double centerY, double radius, double start, double extent) {
            double startAngle = Math.toRadians(start);
            double startX = centerX + radius * Math.cos(startAngle);
            double startY = centerY + radius * Math.sin(startAngle);
            if (path.getCurrentPoint() == null) {
                path.moveTo(startX * UNIT, startY * UNIT);
            }
            appendArc(centerX, centerY, radius, startX, startY, extent);
            double end = Math.toRadians(start + extent);
            lastX = centerX + radius * Math.cos(end);
            lastY = centerY + radius * Math.sin(end);
            return this;
        }

        /**
         * Arc2D counts angles as on paper, with the y axis pointing up, which mirrors them on screen: 90 degrees is
         * at the top and a positive extent turns counter-clockwise. The start is therefore read from the first point
         * in that way, and the extent is negated.
         */
        private void appendArc(double centerX, double centerY, double radius, double fromX, double fromY,
                               double extent) {
            double size = 2 * radius * UNIT;
            double start = Math.toDegrees(Math.atan2(centerY - fromY, fromX - centerX));
            path.append(new Arc2D.Double((centerX - radius) * UNIT, (centerY - radius) * UNIT, size, size,
                    start, -extent, Arc2D.OPEN), true);
        }

        Pen z() {
            path.closePath();
            return this;
        }

        /** Fills the outline instead of tracing it, which a dot needs to stay round. */
        Pen filled() {
            filled = true;
            return this;
        }
    }
}
