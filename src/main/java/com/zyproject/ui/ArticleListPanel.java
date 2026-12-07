package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.ModerationService;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;

/** Searchable, paginated article list. Database work is always performed off the event dispatch thread. */
public final class ArticleListPanel extends JPanel {
    private static final int PAGE_SIZE = 20;
    /** How long to wait after a keystroke before searching for what was typed. */
    private static final int SEARCH_DELAY_MILLIS = 250;

    /** The slice of articles the table asks the service for. */
    private enum Scope {
        PUBLISHED("已发布文章"), MINE("我的文章"), ALL("全部文章");

        private final String label;

        Scope(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final User viewer;
    private final ArticleService articles;
    private final ModerationService moderation;
    private final CommentService comments;
    private final LikeService likes;
    private final Consumer<Article> editor;
    private final Runnable newArticle;
    private final JComboBox<Scope> scope = new JComboBox<>();
    private final JTextField keyword = Kit.field(Icons.search(), "搜索标题、内容或标签", 300);
    private final JButton open = Kit.secondary(Icons.article(), "查看详情");
    private final JButton edit = Kit.secondary(Icons.edit(), "编辑");
    private final JButton previous = Kit.iconButton(Icons.chevronLeft(), "上一页");
    private final JButton next = Kit.iconButton(Icons.chevronRight(), "下一页");
    private final JLabel totalLabel = Kit.meta(" ");
    private final JLabel pageLabel = Kit.meta(" ");
    private final JPanel paging = new JPanel(new Kit.Inline(8));
    private final ArticleTableModel model = new ArticleTableModel();
    private final DataTable table = new DataTable(model, 1);
    private final Timer searchTimer = new Timer(SEARCH_DELAY_MILLIS, event -> restart());
    private int page = 1;
    private int totalPages = 1;
    private int requests;

    /**
     * editor opens an article in the editor; it is null for readers, who can read but never write.
     * newArticle opens the editor on a blank article; it is null where editor is.
     */
    public ArticleListPanel(User viewer, ArticleService articles, ModerationService moderation,
                            CommentService comments, LikeService likes, Consumer<Article> editor,
                            Runnable newArticle) {
        this.viewer = viewer;
        this.articles = articles;
        this.moderation = moderation;
        this.comments = comments;
        this.likes = likes;
        this.editor = editor;
        this.newArticle = newArticle;

        boolean author = viewer.hasRole(Role.AUTHOR);
        boolean admin = viewer.hasRole(Role.ADMIN);
        scope.addItem(Scope.PUBLISHED);
        if (author || admin) {
            scope.addItem(Scope.MINE);
        }
        if (admin) {
            scope.addItem(Scope.ALL);
        }
        scope.addActionListener(event -> restart());
        searchTimer.setRepeats(false);
        keyword.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                searchTimer.restart();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                searchTimer.restart();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                searchTimer.restart();
            }
        });
        keyword.addActionListener(event -> restart());
        open.addActionListener(event -> {
            Article selected = selectedArticle();
            if (selected != null) {
                showArticle(selected);
            }
        });
        edit.addActionListener(event -> {
            Article selected = selectedArticle();
            if (selected != null && editor != null) {
                editor.accept(selected);
            }
        });
        previous.addActionListener(event -> turnPage(-1));
        next.addActionListener(event -> turnPage(1));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateActions();
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) {
                    Article selected = selectedArticle();
                    if (selected != null) {
                        showArticle(selected);
                    }
                }
            }
        });

        setLayout(new BorderLayout(0, 0));
        setBackground(UiTheme.get().surface());
        PageHeader header = new PageHeader("文章", description(admin, author));
        if (newArticle != null) {
            JButton write = Kit.primary(Icons.plus(), "写文章");
            write.addActionListener(event -> newArticle.run());
            header.addAction(write);
        }
        add(header, BorderLayout.NORTH);
        add(buildBody(), BorderLayout.CENTER);
        updateActions();
        reload();
    }

    private static String description(boolean admin, boolean author) {
        if (admin) {
            return "站内的每一篇文章，连同作者、状态和最近的修改。";
        }
        if (author) {
            return "已发布的文章，以及你自己的草稿和待审核的文章。";
        }
        return "已发布的文章都在这里，读完后可以点赞或留下评论。";
    }

    /** A bar of filters above the table, and the count and the pager below it. */
    private JComponent buildBody() {
        UiTheme.Palette theme = UiTheme.get();
        JPanel body = new JPanel(new BorderLayout(0, UiTheme.px(12)));
        body.setOpaque(false);
        body.setBorder(UiTheme.pad(20, 32, 16, 32));

        JPanel bar = new JPanel(new BorderLayout(UiTheme.px(16), 0));
        bar.setOpaque(false);
        JPanel filters = new JPanel(new Kit.Inline(12));
        filters.setOpaque(false);
        filters.add(scope);
        filters.add(keyword);
        bar.add(filters, BorderLayout.WEST);
        JPanel actions = new JPanel(new Kit.Inline(8));
        actions.setOpaque(false);
        edit.setVisible(editor != null);
        actions.add(edit);
        actions.add(open);
        bar.add(actions, BorderLayout.EAST);
        body.add(bar, BorderLayout.NORTH);

        column("ID", 76, TableCells.numbered(theme.tertiary()));
        column("作者", 120, TableCells.muted(theme.secondary()));
        column("状态", 104, new StatusChip.Cell());
        column("分类", 120, TableCells.muted(theme.secondary()));
        column("更新时间", 152, TableCells.muted(theme.secondary()));
        body.add(Kit.scroll(table), BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.setBorder(UiTheme.pad(16, 0, 0, 0));
        footer.add(totalLabel, BorderLayout.WEST);
        paging.setOpaque(false);
        paging.add(previous);
        pageLabel.setHorizontalAlignment(SwingConstants.CENTER);
        pageLabel.setPreferredSize(new Dimension(UiTheme.px(88), pageLabel.getPreferredSize().height));
        paging.add(pageLabel);
        paging.add(next);
        // There is no page to turn until the first page of articles has arrived.
        paging.setVisible(false);
        footer.add(paging, BorderLayout.EAST);
        body.add(footer, BorderLayout.SOUTH);
        return body;
    }

    private void column(String name, int width, TableCellRenderer renderer) {
        TableColumn column = table.getColumn(name);
        column.setPreferredWidth(UiTheme.px(width));
        column.setCellRenderer(renderer);
    }

    public void reload() {
        searchTimer.stop();
        int request = ++requests;
        ArticleQuery query = currentQuery();
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        table.setEmptyMessage(null, "正在加载…", "");
        UiSupport.runAsync(this, "加载失败", () -> articles.findPage(query, viewer), result -> {
            if (request != requests) {
                return;
            }
            if (result.page() > result.totalPages()) {
                page = result.totalPages();
                reload();
                return;
            }
            model.setArticles(result.items());
            totalPages = result.totalPages();
            totalLabel.setText("共 " + result.total() + " 篇");
            // With nothing to page through, the count is all there is to say.
            paging.setVisible(result.total() > 0);
            if (result.total() > 0) {
                pageLabel.setText("第 " + result.page() + " / " + totalPages + " 页");
                previous.setEnabled(result.page() > 1);
                next.setEnabled(result.page() < totalPages);
            }
            table.setEmptyMessage(emptyMark(), emptyTitle(), emptyHint());
            updateActions();
        }, () -> {
            if (request == requests) {
                setCursor(Cursor.getDefaultCursor());
            }
        });
    }

    /** A search that found nothing asks for another word; any other empty page is waiting for its first article. */
    private Icon emptyMark() {
        return keyword.getText().isBlank() ? Icons.article() : Icons.search();
    }

    private String emptyTitle() {
        if (!keyword.getText().isBlank()) {
            return "没有找到匹配的文章";
        }
        if (selected() == Scope.MINE) {
            return "你还没有文章";
        }
        return selected() == Scope.ALL ? "站内还没有文章" : "这里还没有文章";
    }

    private String emptyHint() {
        if (!keyword.getText().isBlank()) {
            return "换一个关键词，或者清空搜索框";
        }
        if (selected() == Scope.MINE) {
            return "点击右上角的「写文章」开始第一篇";
        }
        return selected() == Scope.PUBLISHED ? "作者发布文章后，它们会出现在这里"
                : "你自己也可以点击「写文章」写下第一篇";
    }

    private Scope selected() {
        return (Scope) scope.getSelectedItem();
    }

    private void restart() {
        page = 1;
        reload();
    }

    private void turnPage(int step) {
        int target = page + step;
        if (target >= 1 && target <= totalPages) {
            page = target;
            reload();
        }
    }

    private ArticleQuery currentQuery() {
        Scope selected = selected();
        Long authorId = selected == Scope.MINE ? viewer.id() : null;
        ArticleStatus status = selected == Scope.PUBLISHED ? ArticleStatus.PUBLISHED : null;
        return new ArticleQuery(keyword.getText(), authorId, null, "", status, page, PAGE_SIZE, "created_at", true);
    }

    private Article selectedArticle() {
        int row = table.getSelectedRow();
        return row < 0 ? null : model.articleAt(table.convertRowIndexToModel(row));
    }

    /** The actions that need a chosen row wait for one; editing also waits for the right to edit it. */
    private void updateActions() {
        Article selected = selectedArticle();
        open.setEnabled(selected != null);
        edit.setEnabled(selected != null && articles.canEdit(viewer, selected));
    }

    private void showArticle(Article article) {
        Window owner = SwingUtilities.getWindowAncestor(this);
        new ArticleDetailDialog(owner, viewer, article, articles, moderation, comments, likes, editor)
                .setVisible(true);
        updateActions();
    }

    private static final class ArticleTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"ID", "标题", "作者", "状态", "分类", "更新时间"};
        private List<Article> articles = List.of();

        void setArticles(List<Article> articles) {
            this.articles = List.copyOf(articles);
            fireTableDataChanged();
        }

        Article articleAt(int row) {
            return articles.get(row);
        }

        @Override
        public int getRowCount() {
            return articles.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Class<?> getColumnClass(int columnIndex) {
            return switch (columnIndex) {
                case 0 -> Long.class;
                case 3 -> ArticleStatus.class;
                default -> String.class;
            };
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            Article article = articles.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> article.id();
                case 1 -> article.title();
                case 2 -> article.authorName() == null ? "未知作者" : article.authorName();
                case 3 -> article.status();
                case 4 -> article.category() == null ? "未分类" : article.category().name();
                case 5 -> article.updatedAt() == null ? "" : UiSupport.DATE_FORMAT.format(article.updatedAt());
                default -> "";
            };
        }
    }
}
