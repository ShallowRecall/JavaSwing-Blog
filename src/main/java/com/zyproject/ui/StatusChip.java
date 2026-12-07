package com.zyproject.ui;

import com.zyproject.domain.ArticleStatus;

import javax.swing.JTable;
import javax.swing.UIManager;
import javax.swing.table.TableCellRenderer;
import java.awt.Color;
import java.awt.Component;

/** An article status as a pill, the same in a table row and in an article's header. */
final class StatusChip extends Pill {
    StatusChip(ArticleStatus status) {
        show(status, null);
    }

    /** Shows a status; a table passes the color of its row so that the pill covers a selection behind it. */
    void show(ArticleStatus status, Color around) {
        UiTheme.Chip colors = UiTheme.get().chips().get(status);
        setColors(UiSupport.statusLabel(status), colors.text(), colors.background());
        setAround(around);
    }

    /** The status column of a table. */
    static final class Cell implements TableCellRenderer {
        private final StatusChip chip = new StatusChip(ArticleStatus.DRAFT);

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus,
                                                       int row, int column) {
            // The table paints the separators of a row under its cells, so an ordinary row shows through the pill.
            chip.show((ArticleStatus) value, selected ? table.getSelectionBackground() : null);
            chip.setBorder(UIManager.getBorder(selected ? "Table.focusSelectedCellHighlightBorder"
                    : focus ? "Table.focusCellHighlightBorder" : "Table.cellNoFocusBorder"));
            return chip;
        }
    }
}
