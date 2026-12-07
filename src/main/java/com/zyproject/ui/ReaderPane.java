package com.zyproject.ui;

import javax.swing.JTextPane;
import javax.swing.text.View;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Insets;

/**
 * Text laid out for reading: roomy line spacing and room for the paragraph above.
 * It reports the height it needs at the width it is given, so it can sit in a {@link Column}.
 */
final class ReaderPane extends JTextPane {
    private int measuredWidth = -1;

    ReaderPane() {
        setEditable(false);
        setOpaque(false);
        setCursor(Cursor.getDefaultCursor());
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        super.setBounds(x, y, width, height);
        if (width > 0 && width != measuredWidth) {
            // The text needs a different height at every width, so the layout is asked for again.
            measuredWidth = width;
            revalidate();
        }
    }

    @Override
    public Dimension getPreferredSize() {
        int width = measuredWidth > 0 ? measuredWidth : UiSupport.widthOf(getParent(), WrappedLabel.FALLBACK_WIDTH);
        return new Dimension(Math.max(1, width), heightAt(width));
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    private int heightAt(int width) {
        Insets insets = getInsets();
        View root = getUI().getRootView(this);
        if (root.getViewCount() == 0) {
            return Math.max(1, super.getPreferredSize().height);
        }
        View body = root.getView(0);
        body.setSize(Math.max(1, width - insets.left - insets.right), Integer.MAX_VALUE);
        return (int) Math.ceil(body.getPreferredSpan(View.Y_AXIS)) + insets.top + insets.bottom;
    }
}
