package com.zyproject.ui;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.WindowConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.Arrays;

/** The form that creates the first accounts when AdminBootstrap runs without a terminal, as from an IDE. */
public final class AccountPrompt {
    private AccountPrompt() {
    }

    /** The operator's answer. The caller owns the password and wipes it once it has been hashed. */
    public record Answer(String username, char[] password, Role role) {
    }

    /** Opens the form with the last username and the problem that made it reopen; returns null when cancelled. */
    public static Answer ask(String username, String problem) {
        Answer[] answer = new Answer[1];
        UiSupport.onEventQueue(() -> answer[0] = new Form(username, problem).open());
        return answer[0];
    }

    /** The form reopens without the passwords, which are discarded with every attempt. */
    public static String takenName(String username) {
        return "用户名「" + username + "」已存在，请换一个并重新输入密码";
    }

    /** Reports a created account. This path may have no console to print to. */
    public static void announce(User created) {
        String name = "“" + created.username() + "”";
        Dialogs.tell(null, Dialogs.Mood.NOTICE, Icons.check(), "账号已创建",
                "已创建" + UiSupport.roleLabel(created) + " " + name + "（ID " + created.id() + "），现在可以用它登录。");
    }

    /** Returns why the input cannot become an account, or null when it can. */
    static String problemWith(String username, char[] password, char[] confirmation) {
        if (username == null || username.isBlank()) {
            return "请输入用户名";
        }
        if (password == null || password.length == 0) {
            return "请输入密码";
        }
        if (!Arrays.equals(password, confirmation)) {
            return "两次输入的密码不一致";
        }
        return null;
    }

    /** Kept above other windows so it is seen even when an IDE that stays in front launched the process. */
    static final class Form extends JDialog {
        private static final int WIDTH = 420;
        private static final int SIDE = 36;

        final JTextField username = Kit.field(null);
        final JPasswordField password = Kit.secret(null);
        final JPasswordField confirmation = Kit.secret(null);
        final JComboBox<Role> role = new JComboBox<>(Role.values());
        final ProblemLabel problem = new ProblemLabel();
        private final JButton create = Kit.primary("创建");
        private Answer answer;

        Form(String username, String problem) {
            super((Frame) null, "创建账号", ModalityType.APPLICATION_MODAL);
            this.username.setText(username == null ? "" : username);
            for (JComponent field : new JComponent[]{this.username, this.password, this.confirmation, this.role}) {
                field.setPreferredSize(new Dimension(UiTheme.px(WIDTH - SIDE * 2), field.getPreferredSize().height));
            }
            role.setRenderer(new DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                              boolean selected, boolean cellHasFocus) {
                    return super.getListCellRendererComponent(list, UiSupport.roleLabel((Role) value), index, selected,
                            cellHasFocus);
                }
            });

            Action cancel = new AbstractAction("取消") {
                @Override
                public void actionPerformed(ActionEvent event) {
                    setVisible(false);
                }
            };
            JButton cancelButton = new JButton(cancel);
            cancelButton.setFocusable(false);
            create.addActionListener(event -> submit());
            getRootPane().setDefaultButton(create);
            getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                    .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancel");
            getRootPane().getActionMap().put("cancel", cancel);
            setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            setIconImages(BrandMark.images());
            setContentPane(buildContent(cancelButton));
            setResizable(false);
            this.problem.setHint("第一个账号请选择「管理员」。");
            // The form comes back for one reason, a name that is taken, which is said at the field to change.
            if (problem != null) {
                this.username.putClientProperty("JComponent.outline", "error");
            }
            for (JTextField field : new JTextField[]{this.username, this.password, this.confirmation}) {
                forgetWhenEdited(field);
            }
            report(problem);
            setAlwaysOnTop(true);
            setLocationRelativeTo(null);
        }

        /** Blocks until the operator creates an account or cancels. */
        Answer open() {
            setVisible(true);
            password.setText("");
            confirmation.setText("");
            dispose();
            return answer;
        }

        Answer answer() {
            return answer;
        }

        private JPanel buildContent(JButton cancel) {
            JPanel page = new JPanel(new BorderLayout(0, UiTheme.px(24)));
            page.setBackground(UiTheme.get().surface());
            page.setBorder(UiTheme.pad(32, SIDE, 28, SIDE));

            WrappedLabel intro = new WrappedLabel("还没有人能登录这个博客。先创建一个账号。",
                    UiTheme.font(Font.PLAIN, 13));
            intro.setForeground(UiTheme.get().secondary());
            page.add(Kit.stack(new JLabel(BrandMark.icon(40)), Kit.gap(18), Kit.title("创建账号"), Kit.gap(6),
                    intro), BorderLayout.NORTH);

            page.add(Kit.stack(
                    this.problem,
                    Kit.gap(24),
                    Kit.fieldRow("用户名", username),
                    Kit.gap(16),
                    Kit.fieldRow("密码", password),
                    Kit.gap(16),
                    Kit.fieldRow("确认密码", confirmation),
                    Kit.gap(16),
                    Kit.fieldRow("角色", role)), BorderLayout.CENTER);

            page.add(Kit.actions(cancel, create), BorderLayout.SOUTH);
            return page;
        }

        private void submit() {
            char[] secret = password.getPassword();
            char[] repeated = confirmation.getPassword();
            String name = username.getText().trim();
            String issue = problemWith(name, secret, repeated);
            Arrays.fill(repeated, '\0');
            if (issue != null) {
                Arrays.fill(secret, '\0');
                JComponent culprit = name.isBlank() ? username : secret.length == 0 ? password : confirmation;
                for (JComponent field : new JComponent[]{username, password, confirmation}) {
                    field.putClientProperty("JComponent.outline", null);
                }
                culprit.putClientProperty("JComponent.outline", "error");
                report(issue);
                culprit.requestFocusInWindow();
                return;
            }
            answer = new Answer(name, secret, (Role) role.getSelectedItem());
            setVisible(false);
        }

        private void report(String issue) {
            problem.report(issue);
            Kit.fit(this);
        }

        /**
         * What was wrong with a field is forgotten as soon as something is typed in it; the complaint above the
         * fields stays until the next attempt.
         */
        private static void forgetWhenEdited(JTextField field) {
            field.getDocument().addDocumentListener(new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent event) {
                    forget();
                }

                @Override
                public void removeUpdate(DocumentEvent event) {
                    forget();
                }

                @Override
                public void changedUpdate(DocumentEvent event) {
                    forget();
                }

                private void forget() {
                    field.putClientProperty("JComponent.outline", null);
                }
            });
        }
    }
}
