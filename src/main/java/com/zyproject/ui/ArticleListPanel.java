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

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;

/** Searchable, paginated article list. Database work is always performed off the event dispatch thread. */
public final class ArticleListPanel extends JPanel {
    private static final int PAGE_SIZE = 20;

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
    private final CommentService comments;
    private final LikeService likes;
    private final ModerationService moderation;
    private final Consumer<Article> editor;
    private final JComboBox<Scope> scope = new JComboBox<>();
    private final JTextField keyword = new JTextField(22);
    private final JButton search = UiSupport.button("搜索");
    private final JButton open = UiSupport.button("查看详情");
    private final JButton edit = UiSupport.button("编辑");
    private final JButton previous = UiSupport.button("上一页");
    private final JButton next = UiSupport.button("下一页");
    private final JLabel pageLabel = new JLabel();
    private final ArticleTableModel model = new ArticleTableModel();
    private final JTable table = new JTable(model);
    private int page = 1;
    private int totalPages = 1;
    private int requests;

    /** editor is null for readers, who can read articles but never open the editor. */
    public ArticleListPanel(User viewer, ArticleService articles, ModerationService moderation,
                            CommentService comments, LikeService likes, Consumer<Article> editor) {
        this.viewer = viewer;
        this.articles = articles;
        this.comments = comments;
        this.likes = likes;
        this.moderation = moderation;
        this.editor = editor;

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
        keyword.addActionListener(event -> restart());
        search.addActionListener(event -> restart());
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
        previous.addActionListener(event -> {
            if (page > 1) {
                page--;
                reload();
            }
        });
        next.addActionListener(event -> {
            if (page < totalPages) {
                page++;
                reload();
            }
        });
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

        setLayout(new BorderLayout(0, 10));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        add(buildToolbar(), BorderLayout.NORTH);
        table.getColumnModel().getColumn(0).setPreferredWidth(60);
        table.getColumnModel().getColumn(1).setPreferredWidth(300);
        table.getColumnModel().getColumn(2).setPreferredWidth(110);
        table.getColumnModel().getColumn(3).setPreferredWidth(90);
        add(UiSupport.table(table), BorderLayout.CENTER);
        add(buildPaging(), BorderLayout.SOUTH);
        previous.setEnabled(false);
        next.setEnabled(false);
        pageLabel.setHorizontalAlignment(SwingConstants.CENTER);
        reload();
    }

    private JPanel buildToolbar() {
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        toolbar.add(scope);
        toolbar.add(new JLabel("搜索"));
        toolbar.add(keyword);
        toolbar.add(search);
        toolbar.add(open);
        toolbar.add(edit);
        return toolbar;
    }

    private JPanel buildPaging() {
        JPanel paging = new JPanel(new BorderLayout(8, 0));
        paging.add(previous, BorderLayout.WEST);
        paging.add(pageLabel, BorderLayout.CENTER);
        paging.add(next, BorderLayout.EAST);
        return paging;
    }

    public void reload() {
        int request = ++requests;
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        ArticleQuery query = currentQuery();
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
            pageLabel.setText("第 " + result.page() + " / " + totalPages + " 页（共 " + result.total() + " 篇）");
            previous.setEnabled(result.page() > 1);
            next.setEnabled(result.page() < totalPages);
            updateActions();
        }, () -> {
            if (request == requests) {
                setCursor(Cursor.getDefaultCursor());
            }
        });
    }

    private void restart() {
        page = 1;
        reload();
    }

    private ArticleQuery currentQuery() {
        Scope selected = (Scope) scope.getSelectedItem();
        Long authorId = selected == Scope.MINE ? viewer.id() : null;
        ArticleStatus status = selected == Scope.PUBLISHED ? ArticleStatus.PUBLISHED : null;
        return new ArticleQuery(keyword.getText(), authorId, null, "", status, page, PAGE_SIZE, "created_at", true);
    }

    private Article selectedArticle() {
        int row = table.getSelectedRow();
        return row < 0 ? null : model.articleAt(table.convertRowIndexToModel(row));
    }

    private void updateActions() {
        Article selected = selectedArticle();
        open.setEnabled(selected != null);
        edit.setEnabled(editor != null && selected != null && articles.canEdit(viewer, selected));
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
                case 4 -> article.category() == null ? "未分类" : article.category().name();
                case 5 -> article.updatedAt() == null ? "" : UiSupport.DATE_FORMAT.format(article.updatedAt());
                default -> "";
            };
        }
    }
}
