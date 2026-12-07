package com.zyproject.ui;

import com.zyproject.domain.Article;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * The form that asks an administrator why an article is being rejected. The reason is what its author reads on the
 * article afterwards, so it is written before anything is changed.
 */
final class RejectionDialog {
    private RejectionDialog() {
    }

    /**
     * Asks for the reason to reject the article and returns it without the spaces around it, or null when the
     * administrator goes back without rejecting it.
     */
    static String ask(Window owner, Article article) {
        String[] reason = new String[1];
        Runnable open = () -> reason[0] = new Form(owner, article).open();
        // The review queue decides on the event dispatch thread itself, where waiting for that thread is refused.
        if (SwingUtilities.isEventDispatchThread()) {
            open.run();
        } else {
            UiSupport.onEventQueue(open);
        }
        return reason[0];
    }

    static final class Form extends JDialog {
        // Declared here and not in RejectionDialog: inside a JDialog the plain name WIDTH would be the one
        // every component inherits from ImageObserver, which is 1.
        private static final int WIDTH = 520;
        private static final int SIDE = 36;
        /** The corner Kit.note rounds the box it draws with, which an outline around that box has to follow. */
        private static final int BOX_ARC = 8;

        final EditorArea reason = new EditorArea("说明哪里需要修改，作者才能改对");
        final ProblemLabel problem = new ProblemLabel();
        final WrappedLabel intro;
        private final JScrollPane box;
        private final JButton reject = Kit.danger(Icons.reject(), "驳回");
        private String answer;

        Form(Window owner, Article article) {
            super(owner, "驳回文章", ModalityType.APPLICATION_MODAL);
            intro = new WrappedLabel(introduction(article), UiTheme.font(Font.PLAIN, 13));
            intro.setForeground(UiTheme.get().secondary());
            box = Kit.note(reason, 6);

            // Leaving the form without a reason, by the button or by Esc, goes back on the rejection.
            Action back = new AbstractAction("取消") {
                @Override
                public void actionPerformed(ActionEvent event) {
                    setVisible(false);
                }
            };
            JButton cancelButton = new JButton(back);
            cancelButton.setFocusable(false);
            reject.addActionListener(event -> submit());
            getRootPane().setDefaultButton(reject);
            getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                    .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancel");
            getRootPane().getActionMap().put("cancel", back);
            // Enter starts a new line in the box, which keeps it for that; with the shortcut a menu item is
            // started by, it sends what was written.
            reason.getInputMap(JComponent.WHEN_FOCUSED).put(
                    KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()),
                    "send");
            reason.getActionMap().put("send", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    submit();
                }
            });
            setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            setIconImages(BrandMark.images());
            setContentPane(buildContent(cancelButton));
            setResizable(false);
            problem.setHint("这段话会显示在作者的文章页上。");
            // The reason is the one thing to write here, so the caret is in the box as soon as the form is up.
            addWindowListener(new WindowAdapter() {
                @Override
                public void windowOpened(WindowEvent event) {
                    reason.requestFocusInWindow();
                }
            });
            Kit.fit(this);
            setLocationRelativeTo(owner);
        }

        private JPanel buildContent(JButton cancel) {
            JPanel page = new JPanel(new BorderLayout(0, UiTheme.px(24)));
            page.setBackground(UiTheme.get().surface());
            page.setBorder(UiTheme.pad(32, SIDE, 28, SIDE));

            page.add(Kit.stack(Kit.title("驳回这篇文章"), Kit.gap(6), intro), BorderLayout.NORTH);

            // The buttons take no keyboard focus, so the way to send from the keyboard is written under the box.
            JPanel writing = new JPanel(new BorderLayout(0, UiTheme.px(6)));
            writing.setOpaque(false);
            writing.add(box, BorderLayout.CENTER);
            writing.add(Kit.meta(sendHint()), BorderLayout.SOUTH);
            // The form is as wide as its widest content, so the row is told the width the box is to have.
            JPanel row = Kit.fieldRow("驳回理由", writing);
            row.setPreferredSize(new Dimension(UiTheme.px(WIDTH - SIDE * 2), row.getPreferredSize().height));
            page.add(Kit.stack(problem, Kit.gap(24), row), BorderLayout.CENTER);

            page.add(Kit.actions(cancel, reject), BorderLayout.SOUTH);
            return page;
        }

        /** Keeps the form open until the reason says something, then gives it back without the spaces around it. */
        private void submit() {
            String written = reason.getText().strip();
            if (written.isEmpty()) {
                problem.report("请写下驳回的理由");
                outlineBox(UiTheme.get().dangerText());
                // A complaint may take another line, which the form has to make room for.
                Kit.fit(this);
                reason.requestFocusInWindow();
                return;
            }
            answer = written;
            setVisible(false);
        }

        /**
         * Outlines the box in the given color. FlatLaf would outline the writing itself, as a square drawn
         * inside the rounded box around it, so the box takes the color instead.
         */
        private void outlineBox(Color color) {
            box.setBorder(Kit.rounded(UiTheme.get().field(), color, BOX_ARC, new Insets(0, 0, 0, 0)));
        }

        /** Blocks until the form is sent with a reason or left without one. */
        private String open() {
            setVisible(true);
            dispose();
            return answer;
        }

        /** The reason the form was sent with, or null while it is still asking and when it was left. */
        String answer() {
            return answer;
        }

        /** What the form says of the article it was opened for: which one it is, and who is to read the reason. */
        private static String introduction(Article article) {
            String author = article.authorName() == null ? "未知作者" : article.authorName();
            return "「" + article.title() + "」由 " + author + " 提交，作者会看到你写下的理由。";
        }

        /** How to send from the keyboard, named after the modifier menu items are started by on this system. */
        private static String sendHint() {
            int shortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
            String modifier = (shortcut & KeyEvent.META_DOWN_MASK) != 0 ? "⌘" : "Ctrl";
            return modifier + "+Enter 提交，Enter 换行";
        }
    }
}
