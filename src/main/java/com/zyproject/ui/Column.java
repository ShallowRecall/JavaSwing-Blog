package com.zyproject.ui;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * A vertical stack that is exactly as wide as the scroll pane showing it, so its contents wrap instead of scrolling
 * sideways. Each item keeps the height it asks for and is as wide as the column, unless it is given a narrower limit.
 */
class Column extends JPanel implements Scrollable {
    /**
     * Stands for no limit on a height. A BoxLayout adds up the maximums it is given, so Integer.MAX_VALUE
     * would overflow as soon as there is another item in the stack.
     */
    static final int UNBOUNDED = 1 << 24;

    /** The widest each item may be in design pixels. */
    private final Map<JComponent, Integer> limits = new IdentityHashMap<>();
    private boolean toTheBottom;

    Column() {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
    }

    /** Adds a component below the others, stretched to the full width of the column. */
    <T extends JComponent> T stack(T component) {
        return stack(component, 0);
    }

    /** Adds a component below the others, at most maxWidth design pixels wide and centered when there is room. */
    <T extends JComponent> T stack(T component, int maxWidth) {
        limits.put(component, maxWidth);
        component.setAlignmentX(maxWidth > 0 ? Component.CENTER_ALIGNMENT : Component.LEFT_ALIGNMENT);
        add(component);
        return component;
    }

    /** Adds vertical space. */
    void gap(int height) {
        add(Box.createVerticalStrut(UiTheme.px(height)));
    }

    /**
     * Lets the last item have whatever height the scroll pane has spare, so that a sheet of writing reaches the
     * bottom of its window instead of ending in a strip of background.
     */
    void stretchTheLastItem() {
        toTheBottom = true;
    }

    /**
     * A BoxLayout hands spare height to items that are allowed to grow, which would pull them apart in a tall
     * viewport. Each item is therefore held to the height it asks for just before the layout runs, except for a
     * last item that {@link #stretchTheLastItem} allowed the height the column has spare.
     */
    @Override
    public void doLayout() {
        Component[] items = getComponents();
        boolean spare = toTheBottom && getHeight() > getPreferredSize().height;
        for (int index = 0; index < items.length; index++) {
            Component item = items[index];
            Integer limit = limits.get(item);
            if (limit != null) {
                JComponent component = (JComponent) item;
                int widest = limit > 0 ? UiTheme.px(limit) : Integer.MAX_VALUE;
                boolean last = index == items.length - 1;
                int height = component.getPreferredSize().height;
                // Squeezed, a BoxLayout falls back on the least each item would take, which for a rule is the
                // gap of the layout it was born with: larger than the rule itself.
                component.setMinimumSize(new Dimension(component.getMinimumSize().width, height));
                component.setMaximumSize(new Dimension(widest,
                        last && spare ? UNBOUNDED : height));
            }
        }
        super.doLayout();
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return UiTheme.px(16);
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return Math.max(UiTheme.px(16), visibleRect.height - UiTheme.px(48));
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        // As JTable does when it fills its viewport: only while the scroll pane is taller than the column needs.
        return toTheBottom && SwingUtilities.getUnwrappedParent(this) instanceof JViewport parent
                && parent.getHeight() > getPreferredSize().height;
    }
}
