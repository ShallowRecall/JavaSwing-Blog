package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleQuery;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewDecision;
import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.ModerationService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.util.List;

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
    private final Runnable onChange;
    private final JComboBox<Queue> queue = new JComboBox<>(Queue.values());
    private final ReviewTableModel model = new ReviewTableModel();
    private final JTable table = new JTable(model);
    private final JButton approve = UiSupport.button("通过并发布");
    private final JButton reject = UiSupport.button("驳回");
    private final JButton offline = UiSupport.button("下线");
    private final JLabel status = new JLabel("正在加载…");
    private boolean busy;

    public ReviewPanel(User reviewer, ArticleService articles, ModerationService moderation, Runnable onChange) {
        this.reviewer = reviewer;
        this.articles = articles;
        this.moderation = moderation;
        this.onChange = onChange;
        queue.addActionListener(event -> reload());
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateActions();
            }
        });
        approve.addActionListener(event -> review(ReviewDecision.APPROVED));
        reject.addActionListener(event -> review(ReviewDecision.REJECTED));
        offline.addActionListener(event -> review(ReviewDecision.OFFLINE));

        setLayout(new BorderLayout(0, 10));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        toolbar.add(new JLabel("审核队列"));
        toolbar.add(queue);
        toolbar.add(status);
        toolbar.add(approve);
        toolbar.add(reject);
        toolbar.add(offline);
        add(toolbar, BorderLayout.NORTH);
        table.getColumnModel().getColumn(0).setPreferredWidth(60);
        table.getColumnModel().getColumn(1).setPreferredWidth(320);
        add(UiSupport.table(table), BorderLayout.CENTER);
        updateActions();
        reload();
    }

    public void reload() {
        Queue selected = (Queue) queue.getSelectedItem();
        ArticleQuery query = new ArticleQuery("", null, null, "", selected.status, 1, 100, "created_at", true);
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        UiSupport.runAsync(this, "审核队列加载失败", () -> articles.findPage(query, reviewer).items(), items -> {
            model.setArticles(items);
            status.setText(items.size() + " 篇" + selected.label);
            updateActions();
        }, () -> setCursor(Cursor.getDefaultCursor()));
    }

    private Article selectedArticle() {
        int row = table.getSelectedRow();
        return row < 0 ? null : model.articleAt(table.convertRowIndexToModel(row));
    }

    private void updateActions() {
        Article selected = selectedArticle();
        boolean pending = selected != null && selected.status() == ArticleStatus.PENDING_REVIEW;
        boolean published = selected != null && selected.status() == ArticleStatus.PUBLISHED;
        approve.setEnabled(!busy && pending);
        reject.setEnabled(!busy && pending);
        offline.setEnabled(!busy && published);
    }

    private void review(ReviewDecision decision) {
        Article article = selectedArticle();
        if (article == null) {
            return;
        }
        String reason = "";
        if (decision == ReviewDecision.REJECTED) {
            reason = JOptionPane.showInputDialog(this, "请输入驳回理由", "审核理由",
                    JOptionPane.QUESTION_MESSAGE);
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
        private static final String[] COLUMNS = {"ID", "标题", "作者", "状态", "更新时间"};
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
                case 3 -> UiSupport.statusLabel(article.status());
                case 4 -> article.updatedAt() == null ? "" : UiSupport.DATE_FORMAT.format(article.updatedAt());
                default -> "";
            };
        }
    }
}
