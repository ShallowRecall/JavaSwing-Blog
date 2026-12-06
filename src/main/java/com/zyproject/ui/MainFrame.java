package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.ModerationService;
import com.zyproject.service.TaxonomyService;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import java.awt.BorderLayout;
import java.awt.Dimension;

/** Main workspace shared by authors, readers, and administrators. */
public final class MainFrame extends JFrame {
    private final User user;
    private final ArticleListPanel articleList;
    private final ArticleEditorPanel editor;
    private final ReviewPanel review;
    private final JTabbedPane tabs = new JTabbedPane();

    public MainFrame(User user, ArticleService articles, ModerationService moderation,
                     CommentService comments, LikeService likes, TaxonomyService taxonomy) {
        this.user = user;
        boolean author = user.hasRole(Role.AUTHOR);
        boolean admin = user.hasRole(Role.ADMIN);

        editor = author || admin ? new ArticleEditorPanel(user, articles, taxonomy, this::refreshData) : null;
        articleList = new ArticleListPanel(user, articles, moderation, comments, likes,
                editor == null ? null : this::editArticle);
        review = admin ? new ReviewPanel(user, articles, moderation, this::refreshData) : null;

        setTitle("JavaSwing Blog · " + user.username());
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1024, 700));
        setLocationByPlatform(true);
        setJMenuBar(buildMenu());
        setContentPane(buildContent());
    }

    private JPanel buildContent() {
        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        root.add(new JLabel("  " + roleLabel() + " · " + user.username()), BorderLayout.NORTH);
        tabs.addTab("文章", articleList);
        if (editor != null) {
            tabs.addTab("写文章", editor);
        }
        if (review != null) {
            tabs.addTab("内容审核", review);
        }
        root.add(tabs, BorderLayout.CENTER);
        return root;
    }

    private JMenuBar buildMenu() {
        JMenuBar bar = new JMenuBar();
        JMenu view = new JMenu("视图");
        JMenuItem refresh = new JMenuItem("刷新数据");
        refresh.addActionListener(event -> refreshData());
        view.add(refresh);
        bar.add(view);

        JMenu help = new JMenu("帮助");
        JMenuItem about = new JMenuItem("关于");
        about.addActionListener(event -> JOptionPane.showMessageDialog(this,
                "JavaSwing Blog\nJDK 17 · Swing · FlatLaf", "关于", JOptionPane.INFORMATION_MESSAGE));
        help.add(about);
        bar.add(help);
        return bar;
    }

    private void editArticle(Article article) {
        editor.load(article);
        tabs.setSelectedComponent(editor);
    }

    private void refreshData() {
        articleList.reload();
        if (review != null) {
            review.reload();
        }
    }

    private String roleLabel() {
        if (user.hasRole(Role.ADMIN)) {
            return "管理员";
        }
        if (user.hasRole(Role.AUTHOR)) {
            return "作者";
        }
        return "读者";
    }
}
