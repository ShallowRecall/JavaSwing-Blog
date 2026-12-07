package com.zyproject.ui;

import com.zyproject.domain.Comment;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.FlowLayout;
import java.util.List;
import java.util.function.Consumer;

/** The comments of an article as a column of entries, each with its author, time, and text. */
final class CommentList extends Column {
    private final User viewer;
    private final Consumer<Comment> delete;

    CommentList(User viewer, Consumer<Comment> delete) {
        this.viewer = viewer;
        this.delete = delete;
    }

    /** Shows the comments in order; an empty list says so in place of the first one. */
    void show(List<Comment> comments) {
        removeAll();
        if (comments.isEmpty()) {
            JLabel none = Kit.meta("还没有评论，来说两句。");
            none.setBorder(UiTheme.pad(14, 0, 14, 0));
            stack(none);
        }
        for (int index = 0; index < comments.size(); index++) {
            boolean last = index == comments.size() - 1;
            stack(new Entry(comments.get(index), last));
        }
        revalidate();
        repaint();
    }

    private final class Entry extends JPanel {
        Entry(Comment comment, boolean last) {
            setOpaque(false);
            setLayout(new BorderLayout(UiTheme.px(12), 0));
            setBorder(new CompoundBorder(
                    last ? new EmptyBorder(0, 0, 0, 0)
                            : new MatteBorder(0, 0, UiTheme.px(1), 0, UiTheme.get().divider()),
                    UiTheme.pad(14, 0, 14, 0)));

            String author = comment.authorName() == null ? "未知用户" : comment.authorName();
            add(Kit.avatar(author, 30), BorderLayout.WEST);

            JPanel body = new JPanel(new BorderLayout(0, UiTheme.px(2)));
            body.setOpaque(false);
            JPanel head = new JPanel(new BorderLayout());
            head.setOpaque(false);
            // Who wrote it and when, on one line, with the way to remove the comment at the end of that line.
            JPanel who = new JPanel(new FlowLayout(FlowLayout.LEFT, UiTheme.px(8), 0));
            who.setOpaque(false);
            who.add(Kit.text(author, Font.BOLD, 13, UiTheme.get().text()));
            String when = comment.createdAt() == null ? "" : UiSupport.DATE_FORMAT.format(comment.createdAt());
            who.add(Kit.meta(when));
            head.add(who, BorderLayout.WEST);
            body.add(head, BorderLayout.NORTH);
            WrappedLabel text = new WrappedLabel(comment.content(), UiTheme.font(Font.PLAIN, 14));
            text.setForeground(UiTheme.get().text());
            body.add(text, BorderLayout.CENTER);
            add(body, BorderLayout.CENTER);

            if (viewer.hasRole(Role.ADMIN) || comment.authorId() == viewer.id()) {
                JButton remove = Kit.link("删除", UiTheme.get().dangerText());
                remove.addActionListener(event -> confirmDelete(comment));
                head.add(remove, BorderLayout.EAST);
            }
        }
    }

    private void confirmDelete(Comment comment) {
        boolean sure = Dialogs.confirm(this, Dialogs.Mood.CAUTION, Icons.alert(), "删除这条评论？",
                "删除后无法恢复。", Kit.danger(Icons.trash(), "删除"));
        if (sure) {
            delete.accept(comment);
        }
    }
}
