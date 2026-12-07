package com.zyproject.ui;

import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JViewport;
import javax.swing.RowSorter;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.border.CompoundBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableModel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.util.Enumeration;
import java.util.List;

/**
 * A table that fills the width of the scroll area around it, gives the spare width to one column, and says
 * something where its rows would be when it has none.
 */
final class DataTable extends JTable {
    private static final int SIDE = 16;
    /** The round mark above the words of an empty table, and the room it needs to be worth showing. */
    private static final int MARK = 48;
    private static final int MARK_ROOM = 260;
    private final TableColumn flexible;
    /** The icon is read from a label, as it is everywhere else, so that it takes the color of that label. */
    private final JLabel through = new JLabel();
    private Icon emptyMark;
    private String emptyTitle = "";
    private String emptyHint = "";

    /**
     * Every column is shown at the preferred width its page gave it, except the one at flexibleColumn, which takes
     * whatever width the others leave and gives back when the window narrows.
     */
    DataTable(TableModel model, int flexibleColumn) {
        super(model);
        flexible = getColumnModel().getColumn(flexibleColumn);
        setAutoCreateRowSorter(true);
        // With the other modes JTable would spread every change in width over all columns, and the page's widths
        // would drift as the window was resized. doLayout below hands the spare width to the flexible one instead.
        setAutoResizeMode(AUTO_RESIZE_OFF);
        setFillsViewportHeight(true);
        setRowHeight(UiTheme.px(40));
        flexible.setPreferredWidth(UiTheme.px(280));
        flexible.setMinWidth(UiTheme.px(200));
        getTableHeader().setDefaultRenderer(new Caption());
    }

    /**
     * JTable leaves a table as wide as the sum of its columns unless it is told otherwise, which leaves an empty
     * strip at the right of the scroll area that neither the rows nor their selection reach.
     */
    @Override
    public boolean getScrollableTracksViewportWidth() {
        return getParent() instanceof JViewport;
    }

    /**
     * What to say in place of rows: a drawing in a round mark above the title, and a hint under it. The mark and
     * the hint may be null or empty, and a title with neither is shown as one quiet line.
     */
    void setEmptyMessage(Icon icon, String title, String hint) {
        emptyMark = icon == null ? null : Icons.enlarged(icon, 1.5f);
        emptyTitle = title == null ? "" : title;
        emptyHint = hint == null ? "" : hint;
        repaint();
    }

    /** The columns beside the flexible one cannot grow or shrink, so it alone receives the width that is spare. */
    @Override
    public void doLayout() {
        for (Enumeration<TableColumn> columns = getColumnModel().getColumns(); columns.hasMoreElements(); ) {
            TableColumn column = columns.nextElement();
            if (column != flexible && column.getMaxWidth() != column.getPreferredWidth()) {
                column.setMinWidth(column.getPreferredWidth());
                column.setMaxWidth(column.getPreferredWidth());
            }
        }
        super.doLayout();
    }

    /** The whole text of a cell that had to be cut short, so that a long title can still be read. */
    @Override
    public String getToolTipText(MouseEvent event) {
        Point point = event.getPoint();
        int row = rowAtPoint(point);
        int column = columnAtPoint(point);
        if (row >= 0 && column >= 0) {
            Object value = getValueAt(row, column);
            String text = value == null ? "" : value.toString();
            FontMetrics metrics = getFontMetrics(getFont());
            TableCellRenderer renderer = getCellRenderer(row, column);
            if (!(renderer instanceof StatusChip.Cell) && metrics.stringWidth(text) > getColumn(column).getWidth()
                    - UiTheme.px(SIDE * 2)) {
                return text;
            }
        }
        return super.getToolTipText(event);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (getRowCount() != 0 || emptyTitle.isEmpty()) {
            return;
        }
        UiTheme.Palette theme = UiTheme.get();
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Font titleFont = UiTheme.font(Font.BOLD, 15);
            Font hintFont = UiTheme.font(Font.PLAIN, 13);
            FontMetrics title = g2.getFontMetrics(titleFont);
            FontMetrics hint = g2.getFontMetrics(hintFont);
            boolean quiet = emptyMark == null && emptyHint.isEmpty();
            // In a short table the mark would crowd the words against the edges, so only the words remain.
            boolean mark = emptyMark != null && getHeight() >= UiTheme.px(MARK_ROOM);
            int belowTheMark = UiTheme.px(14);
            int gap = emptyHint.isEmpty() ? 0 : UiTheme.px(6);
            int block = (mark ? UiTheme.px(MARK) + belowTheMark : 0)
                    + (quiet ? hint.getHeight() : title.getHeight() + gap + (emptyHint.isEmpty() ? 0 : hint.getHeight()));
            int top = (getHeight() - block) / 2;
            if (mark) {
                int size = UiTheme.px(MARK);
                g2.setColor(theme.hover());
                g2.fill(new Ellipse2D.Float((getWidth() - size) / 2f, top, size, size));
                through.setIcon(emptyMark);
                through.setForeground(theme.secondary());
                emptyMark.paintIcon(through, g2, (getWidth() - emptyMark.getIconWidth()) / 2,
                        top + (size - emptyMark.getIconHeight()) / 2);
                top += size + belowTheMark;
            }
            if (quiet) {
                line(g2, hintFont, theme.secondary(), emptyTitle, top);
            } else {
                line(g2, titleFont, theme.text(), emptyTitle, top);
                if (!emptyHint.isEmpty()) {
                    line(g2, hintFont, theme.secondary(), emptyHint, top + title.getHeight() + gap);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    /** One line of text in the middle of the table's width, starting at top. */
    private void line(Graphics2D g, Font font, Color color, String text, int top) {
        FontMetrics metrics = g.getFontMetrics(font);
        g.setFont(font);
        g.setColor(color);
        g.drawString(text, (getWidth() - metrics.stringWidth(text)) / 2f, top + metrics.getAscent());
    }

    /**
     * The caption over a column: small and quiet, starting where the text of the rows below it starts, with the
     * rule that closes the header painted under itself. Swing's own caption is centered and rules a line between
     * every two columns.
     */
    private static final class Caption extends DefaultTableCellRenderer {
        Caption() {
            setHorizontalAlignment(SwingConstants.LEADING);
            // An arrow that shows the order of the rows follows the text instead of leading it.
            setHorizontalTextPosition(SwingConstants.LEADING);
            setIconTextGap(UiTheme.px(4));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused,
                                                       int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            setFont(UiTheme.font(Font.PLAIN, 12));
            setForeground(UiTheme.get().secondary());
            setBorder(new CompoundBorder(new MatteBorder(0, 0, UiTheme.px(1), 0, UiTheme.get().divider()),
                    UiTheme.pad(0, SIDE, 0, SIDE)));
            setIcon(arrowFor(table, column));
            return this;
        }

        /** The arrow of the column the rows are sorted by, pointing the way they go. */
        private static Icon arrowFor(JTable table, int column) {
            RowSorter<?> sorter = table.getRowSorter();
            List<? extends RowSorter.SortKey> keys = sorter == null ? List.of() : sorter.getSortKeys();
            if (keys.isEmpty() || keys.get(0).getColumn() != table.convertColumnIndexToModel(column)) {
                return null;
            }
            return switch (keys.get(0).getSortOrder()) {
                case ASCENDING -> UIManager.getIcon("Table.ascendingSortIcon");
                case DESCENDING -> UIManager.getIcon("Table.descendingSortIcon");
                default -> null;
            };
        }
    }
}
