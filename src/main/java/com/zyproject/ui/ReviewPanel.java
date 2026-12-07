package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewDecision;
import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.ModerationService;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;

/** Administrator queue for pending reviews and for taking published articles offline. */
public final class ReviewPanel extends JPanel {
    private enum Queue {
        PENDING("待审核", ArticleStatus.PENDING_REVIEW), PUBLISHED("已发布", ArticleStatus.PUBLISHED);

        private final String label;
        private final ArticleStatus status;

        Queue(String label, ArticleStatus status) {
            this.label = label;
            this.status = status;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final User reviewer;
    private final ArticleService articles;
    private final ModerationService moderation;
    private final CommentService comments;
    private final LikeService likes;
    private final Consumer<Article> editor;
    private final Runnable onChange;
    private final JComboBox<Queue> queue = new JComboBox<>(Queue.values());
    private final ReviewTableModel model = new ReviewTableModel();
    private final DataTable table = new DataTable(model, 1);
    private final JButton open = Kit.secondary(Icons.article(), "查看文章");
    private final JButton approve = Kit.primary(Icons.check(), "通过并发布");
    private final JButton reject = Kit.danger(Icons.reject(), "驳回");
    private final JButton offline = Kit.danger(Icons.offline(), "下线");
    private final JLabel status = Kit.meta(" ");
    private boolean busy;

    public ReviewPanel(User reviewer, ArticleService articles, ModerationService moderation,
                       CommentService comments, LikeService likes, Consumer<Article> editor, Runnable onChange) {
        this.reviewer = reviewer;
        this.articles = articles;
        this.moderation = moderation;
        this.comments = comments;
        this.likes = likes;
        this.editor = editor;
        this.onChange = onChange;
        queue.addActionListener(event -> reload());
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateActions();
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && open.isEnabled()) {
                    open.doClick();
                }
            }
        });
        open.addActionListener(event -> showArticle());
        approve.addActionListener(event -> review(ReviewDecision.APPROVED));
        reject.addActionListener(event -> review(ReviewDecision.REJECTED));
        offline.addActionListener(event -> review(ReviewDecision.OFFLINE));

        setLayout(new BorderLayout(0, 0));
        setBackground(UiTheme.get().surface());
        add(new PageHeader("内容审核", "作者提交的文章在这里等待通过；已发布的文章也可以在这里下线。"),
                BorderLayout.NORTH);
        add(buildBody(), BorderLayout.CENTER);
        updateActions();
        reload();
    }

    /** The queue on show above the table, with the actions that apply to a chosen row at the right. */
    private JPanel buildBody() {
        UiTheme.Palette theme = UiTheme.get();
        JPanel body = new JPanel(new BorderLayout(0, UiTheme.px(12)));
        body.setOpaque(false);
        body.setBorder(UiTheme.pad(20, 32, 16, 32));

        JPanel bar = new JPanel(new BorderLayout(UiTheme.px(16), 0));
        bar.setOpaque(false);
        JPanel filters = new JPanel(new Kit.Inline(12));
        filters.setOpaque(false);
        filters.add(queue);
        filters.add(status);
        bar.add(filters, BorderLayout.WEST);
        JPanel actions = new JPanel(new Kit.Inline(8));
        actions.setOpaque(false);
        actions.add(open);
        actions.add(offline);
        actions.add(reject);
        actions.add(approve);
        bar.add(actions, BorderLayout.EAST);
        body.add(bar, BorderLayout.NORTH);

        column("ID", 76, TableCells.numbered(theme.tertiary()));
        column("作者", 120, TableCells.muted(theme.secondary()));
        column("分类", 120, TableCells.muted(theme.secondary()));
        column("更新时间", 152, TableCells.muted(theme.secondary()));
        body.add(Kit.scroll(table), BorderLayout.CENTER);
        return body;
    }

    private void column(String name, int width, TableCellRenderer renderer) {
        TableColumn column = table.getColumn(name);
        column.setPreferredWidth(UiTheme.px(width));
        column.setCellRenderer(renderer);
    }

    public void reload() {
        Queue selected = (Queue) queue.getSelectedItem();
        ArticleQuery query = new ArticleQuery("", null, null, "", selected.status, 1, 100, "created_at", true);
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        table.setEmptyMessage(null, "正在加载…", "");
        UiSupport.runAsync(this, "审核队列加载失败", () -> articles.findPage(query, reviewer).items(), items -> {
            model.setArticles(items);
            status.setText("共 " + items.size() + " 篇");
            // An empty queue is good news, and the hint says what would bring the next article to it.
            table.setEmptyMessage(Icons.review(), items.isEmpty() ? "没有" + selected.label + "的文章" : "",
                    items.isEmpty() ? (selected == Queue.PENDING ? "作者提交后会出现在这里" : "通过审核后会出现在这里") : "");
            updateActions();
        }, () -> setCursor(Cursor.getDefaultCursor()));
    }

    private Article selectedArticle() {
        int row = table.getSelectedRow();
        return row < 0 ? null : model.articleAt(table.convertRowIndexToModel(row));
    }

    /** A reviewer reads an article before deciding on it, so it opens in the same window readers get. */
    private void showArticle() {
        Article article = selectedArticle();
        if (article == null) {
            return;
        }
        Window owner = SwingUtilities.getWindowAncestor(this);
        new ArticleDetailDialog(owner, reviewer, article, articles, moderation, comments, likes, editor)
                .setVisible(true);
        updateActions();
    }

    /** Only the decisions that apply to the queue on show are offered, and only once a row is chosen. */
    private void updateActions() {
        Queue shown = (Queue) queue.getSelectedItem();
        boolean pending = shown == Queue.PENDING;
        reject.setVisible(pending);
        approve.setVisible(pending);
        offline.setVisible(!pending);
        boolean chosen = selectedArticle() != null;
        open.setEnabled(chosen);
        approve.setEnabled(!busy && chosen);
        reject.setEnabled(!busy && chosen);
        offline.setEnabled(!busy && chosen);
    }

    private void review(ReviewDecision decision) {
        Article article = selectedArticle();
        if (article == null) {
            return;
        }
        String reason = "";
        if (decision == ReviewDecision.REJECTED) {
            reason = RejectionDialog.ask(SwingUtilities.getWindowAncestor(this), article);
            if (reason == null) {
                return;
            }
        }
        busy = true;
        updateActions();
        String explanation = reason.trim();
        UiSupport.runAsync(this, "审核失败",
                () -> moderation.review(reviewer, article.id(), decision, explanation), reviewed -> {
                    reload();
                    onChange.run();
                }, () -> {
                    busy = false;
                    updateActions();
                });
    }

    private static final class ReviewTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"ID", "标题", "作者", "分类", "更新时间"};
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
            return columnIndex == 0 ? Long.class : String.class;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            Article article = articles.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> article.id();
                case 1 -> article.title();
                case 2 -> article.authorName() == null ? "未知作者" : article.authorName();
                case 3 -> article.category() == null ? "未分类" : article.category().name();
                case 4 -> article.updatedAt() == null ? "" : UiSupport.DATE_FORMAT.format(article.updatedAt());
                default -> "";
            };
        }
    }
}
