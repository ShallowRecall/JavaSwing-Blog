package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.ImageService;
import com.zyproject.service.LikeService;
import com.zyproject.service.ModerationService;
import com.zyproject.service.TaxonomyService;

import javax.swing.Icon;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

/** Main workspace shared by authors, readers, and administrators. */
public final class MainFrame extends JFrame {
    private final User user;
    private final ArticleListPanel articleList;
    private final ArticleEditorPanel editor;
    private final ReviewPanel review;
    private final CardLayout pages = new CardLayout();
    private final JPanel content = new JPanel(pages);
    private final List<String> pageNames = new ArrayList<>();
    private final List<Sidebar.NavItem> items = new ArrayList<>();

    public MainFrame(User user, ArticleService articles, ModerationService moderation,
                     CommentService comments, LikeService likes, TaxonomyService taxonomy, ImageService images) {
        this.user = user;
        boolean author = user.hasRole(Role.AUTHOR);
        boolean admin = user.hasRole(Role.ADMIN);

        editor = author || admin
                ? new ArticleEditorPanel(user, articles, taxonomy, images, this::refreshData) : null;
        articleList = new ArticleListPanel(user, articles, moderation, comments, likes,
                editor == null ? null : this::editArticle, editor == null ? null : this::writeNewArticle);
        review = admin ? new ReviewPanel(user, articles, moderation, comments, likes, this::editArticle,
                this::refreshData) : null;

        setTitle("JavaSwing Blog");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setIconImages(BrandMark.images());
        // Narrower than this, the table would have to cut its columns instead of its titles.
        setMinimumSize(new Dimension(UiTheme.px(1080), UiTheme.px(620)));
        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        setSize(Math.min(UiTheme.px(1200), screen.width - UiTheme.px(96)),
                Math.min(UiTheme.px(800), screen.height - UiTheme.px(140)));
        setJMenuBar(buildMenu());
        openAboutFromTheApplicationMenu();
        setContentPane(buildContent());
        setLocationRelativeTo(null);
    }

    private JPanel buildContent() {
        Sidebar sidebar = new Sidebar(user);
        addPage(sidebar, "文章", Icons.article(), articleList);
        if (editor != null) {
            addPage(sidebar, "写文章", Icons.edit(), editor);
        }
        if (review != null) {
            addPage(sidebar, "内容审核", Icons.review(), review);
        }
        items.get(0).setSelected(true);

        JPanel root = new JPanel(new BorderLayout());
        root.add(sidebar, BorderLayout.WEST);
        root.add(content, BorderLayout.CENTER);
        return root;
    }

    private void addPage(Sidebar sidebar, String name, Icon icon, JPanel page) {
        content.add(page, name);
        pageNames.add(name);
        items.add(sidebar.addPlace(name, icon, () -> pages.show(content, name)));
    }

    /** The pages this user can open, in the order the sidebar lists them. */
    List<String> pages() {
        return List.copyOf(pageNames);
    }

    /** Brings a page to the front by the name the sidebar shows for it. */
    void showPage(String name) {
        int index = pageNames.indexOf(name);
        if (index >= 0) {
            items.get(index).setSelected(true);
        }
        pages.show(content, name);
    }

    private JMenuBar buildMenu() {
        JMenuBar bar = new JMenuBar();
        JMenu view = new JMenu("视图");
        JMenuItem refresh = new JMenuItem("刷新数据");
        refresh.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_R,
                Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()));
        refresh.addActionListener(event -> refreshData());
        view.add(refresh);
        bar.add(view);

        // Where the system has an About item for the application itself, a Help menu would only repeat it.
        if (!aboutIsInTheApplicationMenu()) {
            JMenu help = new JMenu("帮助");
            JMenuItem about = new JMenuItem("关于");
            about.addActionListener(event -> Dialogs.about(this));
            help.add(about);
            bar.add(help);
        }
        return bar;
    }

    /** macOS names the application in its own menu, which offers About. */
    private static boolean aboutIsInTheApplicationMenu() {
        return !GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported()
                && Desktop.getDesktop().isSupported(Desktop.Action.APP_ABOUT);
    }

    /** Lets that About item open the window that says what the application is. */
    private void openAboutFromTheApplicationMenu() {
        if (aboutIsInTheApplicationMenu()) {
            Runnable register = () -> Desktop.getDesktop().setAboutHandler(event -> Dialogs.about(this));
            // The system calls the handler on the event dispatch thread, where it is also expected to be given.
            if (SwingUtilities.isEventDispatchThread()) {
                register.run();
            } else {
                SwingUtilities.invokeLater(register);
            }
        }
    }

    private void editArticle(Article article) {
        editor.load(article);
        showPage("写文章");
    }

    private void writeNewArticle() {
        editor.reset();
        showPage("写文章");
    }

    private void refreshData() {
        articleList.reload();
        if (review != null) {
            review.reload();
        }
    }
}
