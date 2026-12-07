package com.zyproject.ui;

import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import java.awt.Color;

/** Renderers for the text columns of the tables. */
final class TableCells {
    private TableCells() {
    }

    /** A column of secondary information, in a quieter color than the titles beside it. */
    static TableCellRenderer muted(Color color) {
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer();
        renderer.setForeground(color);
        renderer.setHorizontalAlignment(SwingConstants.LEFT);
        return renderer;
    }

    /** The identifier column, in the quietest color, with a mark in front so that it reads as a reference. */
    static TableCellRenderer numbered(Color color) {
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override
            public void setValue(Object value) {
                setText(value == null ? "" : "#" + value);
            }
        };
        renderer.setForeground(color);
        renderer.setHorizontalAlignment(SwingConstants.LEFT);
        return renderer;
    }
}
