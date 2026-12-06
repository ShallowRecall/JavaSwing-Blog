package com.zyproject.ui;

import com.zyproject.domain.Article;
import com.zyproject.domain.Comment;
import com.zyproject.domain.Role;
import com.zyproject.domain.Tag;
import com.zyproject.domain.User;
import com.zyproject.service.ArticleService;
import com.zyproject.service.CommentService;
import com.zyproject.service.LikeService;
import com.zyproject.service.ModerationService;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Article details with comments, likes, the latest review decision, and a shortcut to the editor. */
final class ArticleDetailDialog extends JDialog {
    private final User viewer;
    private final Article article;
    private final CommentService comments;
    private final LikeService likes;
    private final DefaultListModel<Comment> commentModel = new DefaultListModel<>();
    private final JList<Comment> commentList = new JList<>(commentModel);
    private final JLabel likeLabel = new JLabel("点赞");
    private final JLabel reviewNote = new JLabel();
    private final JButton likeButton = UiSupport.button("点赞");
    private final JButton deleteComment = UiSupport.button("删除评论");
    private final JTextArea commentInput = UiSupport.textArea(3);
    private boolean liked;

    ArticleDetailDialog(Window owner, User viewer, Article article, ArticleService articles,
                        ModerationService moderation, CommentService comments, LikeService likes,
                        Consumer<Article> editor) {
        super(owner, "文章 · " + article.title(), ModalityType.APPLICATION_MODAL);
        this.viewer = viewer;
        this.article = article;
        this.comments = comments;
        this.likes = likes;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(860, 780);
        setLocationRelativeTo(owner);
        setContentPane(buildContent(articles, editor));
        commentList.addListSelectionListener(event -> updateCommentActions());
        loadComments();
        loadLikes();
        loadReviewNote(moderation);
    }

    private JPanel buildContent(ArticleService articles, Consumer<Article> editor) {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));
        root.add(buildHeader(), BorderLayout.NORTH);

        JTextArea content = UiSupport.textArea(12);
        content.setText(article.content());
        content.setEditable(false);
        content.setCaretPosition(0);
        root.add(new JScrollPane(content), BorderLayout.CENTER);
        root.add(buildFooter(articles, editor), BorderLayout.SOUTH);
        return root;
    }

    private JPanel buildHeader() {
        String tags = article.tags().stream().map(Tag::name).collect(Collectors.joining("、"));
        String when = article.updatedAt() == null ? "" : UiSupport.DATE_FORMAT.format(article.updatedAt());
        JPanel header = new JPanel(new GridLayout(0, 1, 0, 4));
        JLabel title = new JLabel(article.title());
        title.setFont(title.getFont().deriveFont(Font.BOLD, 22f));
        header.add(title);
        header.add(new JLabel("作者：" + (article.authorName() == null ? "未知作者" : article.authorName())
                + "      状态：" + UiSupport.statusLabel(article.status()) + "      更新时间：" + when));
        header.add(new JLabel("分类：" + (article.category() == null ? "未分类" : article.category().name())
                + "      标签：" + (tags.isEmpty() ? "无" : tags)));
        header.add(reviewNote);
        return header;
    }

    private JPanel buildFooter(ArticleService articles, Consumer<Article> editor) {
        JPanel footer = new JPanel(new BorderLayout(0, 8));

        JPanel interaction = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        likeButton.addActionListener(event -> toggleLike());
        interaction.add(likeButton);
        interaction.add(likeLabel);
        if (editor != null && articles.canEdit(viewer, article)) {
            JButton edit = UiSupport.button("编辑文章");
            edit.addActionListener(event -> {
                dispose();
                editor.accept(article);
            });
            interaction.add(edit);
        }
        footer.add(interaction, BorderLayout.NORTH);

        commentList.setCellRenderer(new CommentRenderer());
        commentList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        commentList.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        JScrollPane commentScroll = new JScrollPane(commentList);
        commentScroll.setPreferredSize(new Dimension(0, 180));
        footer.add(commentScroll, BorderLayout.CENTER);

        JPanel commentForm = new JPanel(new BorderLayout(8, 0));
        JButton addComment = UiSupport.button("发表评论");
        addComment.addActionListener(event -> addComment());
        deleteComment.addActionListener(event -> deleteComment());
        JPanel commentButtons = new JPanel(new GridLayout(0, 1, 0, 4));
        commentButtons.add(addComment);
        commentButtons.add(deleteComment);
        commentForm.add(new JScrollPane(commentInput), BorderLayout.CENTER);
        commentForm.add(commentButtons, BorderLayout.EAST);
        footer.add(commentForm, BorderLayout.SOUTH);
        return footer;
    }

    private void loadLikes() {
        UiSupport.runAsync(this, "点赞加载失败", this::readLikeState, this::renderLike, () -> {
        });
    }

    private void toggleLike() {
        likeButton.setEnabled(false);
        UiSupport.runAsync(this, "点赞失败", () -> {
            if (liked) {
                likes.unlike(viewer, article.id());
            } else {
                likes.like(viewer, article.id());
            }
            return readLikeState();
        }, this::renderLike, () -> likeButton.setEnabled(true));
    }

    private LikeState readLikeState() {
        return new LikeState(likes.count(article.id()), likes.hasLiked(viewer, article.id()));
    }

    private void renderLike(LikeState current) {
        liked = current.liked();
        likeButton.setText(liked ? "取消点赞" : "点赞");
        likeLabel.setText("点赞 " + current.count());
    }

    private void loadReviewNote(ModerationService moderation) {
        UiSupport.runAsync(this, "审核记录加载失败", () -> moderation.latestDecision(article.id()),
                decision -> {
                    if (decision.isEmpty()) {
                        return;
                    }
                    String when = decision.get().createdAt() == null ? ""
                            : UiSupport.DATE_FORMAT.format(decision.get().createdAt());
                    reviewNote.setText("审核记录：" + UiSupport.decisionLabel(decision.get().decision())
                            + (decision.get().reason().isBlank() ? "" : " · " + decision.get().reason())
                            + (when.isEmpty() ? "" : " · " + when));
                }, () -> {
                });
    }

    private void loadComments() {
        UiSupport.runAsync(this, "评论加载失败", () -> comments.list(article.id()), list -> {
            commentModel.clear();
            for (Comment comment : list) {
                commentModel.addElement(comment);
            }
            updateCommentActions();
        }, this::updateCommentActions);
    }

    private void addComment() {
        String text = commentInput.getText().trim();
        if (text.isBlank()) {
            return;
        }
        commentInput.setEnabled(false);
        UiSupport.runAsync(this, "评论失败", () -> comments.add(viewer, article.id(), text), added -> {
            commentInput.setText("");
            loadComments();
        }, () -> commentInput.setEnabled(true));
    }

    private void deleteComment() {
        Comment selected = commentList.getSelectedValue();
        if (selected == null) {
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this, "确定删除这条评论？", "删除评论",
                JOptionPane.YES_NO_OPTION);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        UiSupport.runAsync(this, "删除失败", () -> comments.delete(viewer, selected),
                removed -> loadComments(), this::updateCommentActions);
    }

    private void updateCommentActions() {
        Comment selected = commentList.getSelectedValue();
        deleteComment.setEnabled(selected != null
                && (viewer.hasRole(Role.ADMIN) || selected.authorId() == viewer.id()));
    }

    private record LikeState(long count, boolean liked) {
    }

    /** Comments render as HTML so that long text wraps instead of stretching the list sideways. */
    private static final class CommentRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            Comment comment = (Comment) value;
            String when = comment.createdAt() == null ? "" : UiSupport.DATE_FORMAT.format(comment.createdAt());
            String author = comment.authorName() == null ? "未知用户" : comment.authorName();
            return super.getListCellRendererComponent(list,
                    "<html><body style='width:560px;padding:4px'><b>" + UiSupport.html(author) + "</b>"
                            + "  <span style='color:#888888'>" + when + "</span><br>"
                            + UiSupport.html(comment.content()) + "</body></html>",
                    index, isSelected, cellHasFocus);
        }
    }
}
