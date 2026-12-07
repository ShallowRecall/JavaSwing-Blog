package com.zyproject.ui;

import com.formdev.flatlaf.util.UIScale;
import com.zyproject.domain.Article;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.Comment;
import com.zyproject.domain.ReviewEvent;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.ModerationService;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.WindowConstants;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.Comparator;
import java.util.function.Consumer;

/**
 * An article as a page to read: the title, who wrote it and where it stands, the text, and below it the likes
 * and the comments. Whoever may change it finds the way to the editor at the top right.
 */
final class ArticleDetailDialog extends JDialog {
    private static final int WIDTH = 900;
    private static final int HEIGHT = 880;
    private static final int SIDE = 56;
    /** The room the box that takes a comment keeps around its button, and the like button beside it. */
    private static final int FOOT = 6;

    private final User viewer;
    private final Article article;
    private final CommentService comments;
    private final LikeService likes;
    private final CommentList commentList;
    private final JLabel commentHeading = Kit.heading("评论");
    private final Notice notice = new Notice();
    private final JButton like = Kit.secondary(Icons.like(), "点赞");
    private final JButton send = Kit.primary(Icons.send(), "发表评论");
    /** The comment being written. Enter sends it and Shift+Enter starts a new line. */
    private final EditorArea commentInput = new EditorArea("写下你的想法…");
    private boolean liked;
    private boolean sending;

    ArticleDetailDialog(Window owner, User viewer, Article article, ArticleService articles,
                        ModerationService moderation, CommentService comments, LikeService likes,
                        Consumer<Article> editor) {
        super(owner, "文章 · " + article.title(), ModalityType.APPLICATION_MODAL);
        this.viewer = viewer;
        this.article = article;
        this.comments = comments;
        this.likes = likes;
        commentList = new CommentList(viewer, this::deleteComment);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setIconImages(BrandMark.images());
        setContentPane(buildContent(articles, editor));
        // Any narrower and the sentence under the comment box runs into the button beside it.
        setMinimumSize(new Dimension(UiTheme.px(560), UiTheme.px(560)));

        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        setSize(Math.min(UiTheme.px(WIDTH), screen.width - UiTheme.px(96)),
                Math.min(UiTheme.px(HEIGHT), screen.height - UiTheme.px(120)));
        setLocationRelativeTo(owner);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        getRootPane().getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                dispose();
            }
        });

        loadComments();
        loadLikes();
        loadReviewNote(moderation);
    }

    private JPanel buildContent(ArticleService articles, Consumer<Article> editor) {
        UiTheme.Palette theme = UiTheme.get();
        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(theme.surface());

        // The title, and for whoever may change the article the way to do it.
        JPanel titleRow = new JPanel(new BorderLayout(UiTheme.px(24), 0));
        titleRow.setOpaque(false);
        WrappedLabel title = WrappedLabel.title(article.title(), UiTheme.font(Font.BOLD, 26));
        title.setForeground(theme.text());
        titleRow.add(title, BorderLayout.CENTER);
        if (editor != null && articles.canEdit(viewer, article)) {
            JButton edit = Kit.secondary(Icons.edit(), "编辑文章");
            edit.addActionListener(event -> {
                dispose();
                editor.accept(article);
            });
            JPanel atTheTitleLine = new JPanel(new Kit.Inline(0));
            atTheTitleLine.setOpaque(false);
            atTheTitleLine.setBorder(UiTheme.pad(5, 0, 0, 0));
            atTheTitleLine.add(edit);
            titleRow.add(atTheTitleLine, BorderLayout.EAST);
        }

        // Who wrote it and when it last changed, and where it stands.
        String author = article.authorName() == null ? "未知作者" : article.authorName();
        JPanel byline = new JPanel(new BorderLayout(UiTheme.px(16), 0));
        byline.setOpaque(false);
        JPanel who = new JPanel(new BorderLayout(UiTheme.px(12), 0));
        who.setOpaque(false);
        who.add(Kit.avatar(author, 40), BorderLayout.WEST);
        String when = article.updatedAt() == null ? "" : UiSupport.DATE_FORMAT.format(article.updatedAt()) + " 更新";
        who.add(Kit.stack(Kit.text(author, Font.BOLD, 14, theme.text()), Kit.gap(2), Kit.meta(when)),
                BorderLayout.CENTER);
        byline.add(who, BorderLayout.WEST);
        byline.add(Kit.statusChip(article.status()), BorderLayout.EAST);

        JPanel taxonomy = new JPanel(new Kit.Inline(8));
        taxonomy.setOpaque(false);
        if (article.category() != null) {
            taxonomy.add(Kit.pill(article.category().name()));
        }
        article.tags().stream().sorted(Comparator.comparing(Tag::name))
                .map(tag -> Kit.pill(tag.name())).forEach(taxonomy::add);

        Column page = new Column();
        page.setBorder(UiTheme.pad(36, SIDE, 32, SIDE));
        page.stack(titleRow);
        page.gap(20);
        page.stack(byline);
        if (taxonomy.getComponentCount() > 0) {
            page.gap(16);
            page.stack(taxonomy);
        }
        page.gap(24);
        page.stack(Kit.rule());
        page.gap(28);
        page.stack(notice);
        page.stack(Kit.reader(article.content()));
        page.gap(48);
        page.stack(Kit.rule());
        page.gap(28);
        page.stack(commentHeading);
        page.gap(4);
        page.stack(commentList);
        root.add(Kit.scroll(page), BorderLayout.CENTER);

        // The one row that stays in reach while the page scrolls: liking and commenting.
        like.addActionListener(event -> toggleLike());
        send.addActionListener(event -> addComment());
        commentInput.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "send");
        commentInput.getActionMap().put("send", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                addComment();
            }
        });

        JPanel footer = new JPanel(new BorderLayout(UiTheme.px(16), 0));
        footer.setOpaque(false);
        footer.setBorder(new CompoundBorder(new MatteBorder(UiTheme.px(1), 0, 0, 0, theme.divider()),
                UiTheme.pad(14, SIDE, 14, SIDE)));
        // Liking is about the article rather than about the comment being written, so it stands beside the box
        // on the line of the button that sends.
        JPanel beside = new JPanel(new GridBagLayout());
        beside.setOpaque(false);
        GridBagConstraints atTheFoot = new GridBagConstraints();
        // The panel is as tall as the box; without a weight the button would stand in the middle of it.
        atTheFoot.weighty = 1;
        atTheFoot.anchor = GridBagConstraints.SOUTHWEST;
        atTheFoot.insets = UIScale.scale(new Insets(0, 0, FOOT, 0));
        beside.add(like, atTheFoot);
        footer.add(beside, BorderLayout.WEST);

        // A box to write in: the text above, and under it how to send and the button that does.
        JPanel composer = new JPanel(new BorderLayout(0, UiTheme.px(4)));
        composer.setOpaque(false);
        JScrollPane box = Kit.note(commentInput, 3);
        // The outline of the whole box is painted once, around the button as well, so the box has none of its own.
        box.setBorder(BorderFactory.createEmptyBorder());
        composer.setBorder(Kit.rounded(theme.field(), theme.border(), 12, new Insets(0, 0, FOOT, FOOT)));
        composer.add(box, BorderLayout.CENTER);

        JPanel under = new JPanel(new BorderLayout());
        under.setOpaque(false);
        under.setBorder(UiTheme.pad(0, 12, 0, FOOT));
        under.add(Kit.meta("Enter 发送，Shift+Enter 换行"), BorderLayout.WEST);
        under.add(send, BorderLayout.EAST);
        composer.add(under, BorderLayout.SOUTH);
        footer.add(composer, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        return root;
    }

    private void loadComments() {
        UiSupport.runAsync(this, "评论加载失败", () -> comments.list(article.id()), list -> {
            commentList.show(list);
            commentHeading.setText("评论 · " + list.size());
        }, () -> {
        });
    }

    private void addComment() {
        String text = commentInput.getText().strip();
        if (text.isEmpty() || sending) {
            return;
        }
        sending = true;
        send.setEnabled(false);
        commentInput.setEditable(false);
        UiSupport.runAsync(this, "评论失败", () -> comments.add(viewer, article.id(), text), added -> {
            commentInput.setText("");
            loadComments();
        }, () -> {
            sending = false;
            send.setEnabled(true);
            commentInput.setEditable(true);
            commentInput.requestFocusInWindow();
        });
    }

    private void deleteComment(Comment comment) {
        UiSupport.runAsync(this, "删除失败", () -> comments.delete(viewer, comment), removed -> loadComments(),
                () -> {
                });
    }

    private void loadLikes() {
        UiSupport.runAsync(this, "点赞加载失败", this::readLikeState, this::renderLike, () -> {
        });
    }

    private void toggleLike() {
        like.setEnabled(false);
        UiSupport.runAsync(this, "点赞失败", () -> {
            if (liked) {
                likes.unlike(viewer, article.id());
            } else {
                likes.like(viewer, article.id());
            }
            return readLikeState();
        }, this::renderLike, () -> like.setEnabled(true));
    }

    private LikeState readLikeState() {
        return new LikeState(likes.count(article.id()), likes.hasLiked(viewer, article.id()));
    }

    /** A liked article is shown by the button staying filled with the tint of the accent. */
    private void renderLike(LikeState current) {
        UiTheme.Palette theme = UiTheme.get();
        liked = current.liked();
        like.setText((liked ? "已点赞 " : "点赞 ") + current.count());
        like.putClientProperty("FlatLaf.style", liked ? String.join("; ",
                "background: " + UiTheme.hex(theme.selected()),
                "hoverBackground: " + UiTheme.hex(theme.pressed()),
                "pressedBackground: " + UiTheme.hex(theme.pressed()),
                "focusedBackground: " + UiTheme.hex(theme.selected()),
                "borderColor: " + UiTheme.hex(theme.accent()),
                "hoverBorderColor: " + UiTheme.hex(theme.accent()),
                "pressedBorderColor: " + UiTheme.hex(theme.accentPressed()),
                "focusedBorderColor: " + UiTheme.hex(theme.accent()),
                "foreground: " + UiTheme.hex(theme.accentText())) : null);
    }

    /** What the latest review said, for the author to act on. A published article has nothing left to tell. */
    private void loadReviewNote(ModerationService moderation) {
        UiSupport.runAsync(this, "审核记录加载失败", () -> moderation.latestDecision(article.id()), latest -> {
            if (latest.isPresent()) {
                ReviewEvent review = latest.get();
                String when = review.createdAt() == null ? ""
                        : " · " + UiSupport.DATE_FORMAT.format(review.createdAt());
                String reason = review.reason().isBlank() ? "" : "：" + review.reason();
                switch (review.decision()) {
                    case REJECTED -> notice.show("审核驳回" + reason + when, true);
                    case OFFLINE -> notice.show("文章已下线" + reason + when, true);
                    case SUBMITTED -> notice.show("已提交审核，正在等待管理员处理" + when, false);
                    case APPROVED -> {
                        // Nothing is left to do about an approval.
                    }
                }
            } else if (article.status() == ArticleStatus.DRAFT) {
                notice.show("这是一篇草稿，其他人读不到它。写好后提交审核，通过后就会发布。", false);
            }
        }, () -> {
        });
    }

    private record LikeState(long count, boolean liked) {
    }

    /** A tinted box with a sentence in it, which is not shown at all while it has nothing to say. */
    private static final class Notice extends JPanel {
        private final JLabel mark = new JLabel(Icons.alert());
        private final WrappedLabel sentence = new WrappedLabel();

        Notice() {
            // The box is painted by its border alone; the margin under it belongs to the page.
            setOpaque(false);
            setLayout(new BorderLayout(UiTheme.px(10), 0));
            sentence.setFont(UiTheme.font(Font.PLAIN, 13));
            add(mark, BorderLayout.WEST);
            add(sentence, BorderLayout.CENTER);
            setVisible(false);
        }

        /** Says the sentence; a refusal takes the warning colors, anything else the quieter ones. */
        void show(String text, boolean refusal) {
            UiTheme.Palette theme = UiTheme.get();
            UiTheme.Notice warning = theme.notices();
            Color[] colors = refusal
                    ? new Color[]{warning.background(), warning.text()}
                    : new Color[]{theme.hover(), theme.secondary()};
            // The margin under the box appears with it, so the text below keeps its distance.
            setBorder(new CompoundBorder(new EmptyBorder(0, 0, UiTheme.px(24), 0),
                    Kit.rounded(colors[0], null, 10, new Insets(12, 16, 12, 16))));
            mark.setForeground(colors[1]);
            sentence.setForeground(colors[1]);
            sentence.setText(text);
            setVisible(true);
        }
    }
}
