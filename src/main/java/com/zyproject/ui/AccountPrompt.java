package com.zyproject.ui;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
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
        return "用户名 '" + username + "' 已存在，请换一个用户名并重新输入密码";
    }

    /** Reports a created account. This path may have no console to print to. */
    public static void announce(User created) {
        UiSupport.onEventQueue(() -> {
            JOptionPane message = new JOptionPane(
                    "已创建" + UiSupport.roleLabel(created) + " '" + created.username() + "'（ID " + created.id() + "）",
                    JOptionPane.INFORMATION_MESSAGE);
            JDialog dialog = message.createDialog((Component) null, "JavaSwing Blog · 创建账号");
            dialog.setAlwaysOnTop(true);
            dialog.setLocationRelativeTo(null);
            dialog.setVisible(true);
            dialog.dispose();
        });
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
        final JTextField username = new JTextField(16);
        final JPasswordField password = new JPasswordField(16);
        final JPasswordField confirmation = new JPasswordField(16);
        final JComboBox<Role> role = new JComboBox<>(Role.values());
        final JLabel problem = new JLabel();
        private final JButton create = UiSupport.button("创建");
        private Answer answer;

        Form(String username, String problem) {
            super((Frame) null, "创建账号", ModalityType.APPLICATION_MODAL);
            this.username.setText(username == null ? "" : username);
            showProblem(problem);
            Color red = UIManager.getColor("Actions.Red");
            this.problem.setForeground(red == null ? Color.RED : red);
            role.setRenderer(new DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                              boolean selected, boolean cellHasFocus) {
                    return super.getListCellRendererComponent(list,
                            value + "（" + UiSupport.roleLabel((Role) value) + "）", index, selected, cellHasFocus);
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
            setContentPane(buildContent(cancelButton));
            setResizable(false);
            pack();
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
            JPanel page = new JPanel(new BorderLayout(0, 14));
            page.setBorder(BorderFactory.createEmptyBorder(22, 28, 20, 28));

            JPanel header = new JPanel(new GridLayout(0, 1, 0, 5));
            JLabel title = new JLabel("创建账号");
            title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
            header.add(title);
            header.add(new JLabel("为数据库添加一个登录账号，密码只以 BCrypt 哈希保存"));
            page.add(header, BorderLayout.NORTH);

            JPanel form = new JPanel(new GridBagLayout());
            int row = 0;
            form.add(problem, spanning(row++));
            form.add(new JLabel("用户名"), UiSupport.labelConstraints(row));
            form.add(username, UiSupport.fieldConstraints(row++));
            form.add(new JLabel("密码"), UiSupport.labelConstraints(row));
            form.add(password, UiSupport.fieldConstraints(row++));
            form.add(new JLabel("确认密码"), UiSupport.labelConstraints(row));
            form.add(confirmation, UiSupport.fieldConstraints(row++));
            form.add(new JLabel("角色"), UiSupport.labelConstraints(row));
            form.add(role, UiSupport.fieldConstraints(row++));
            form.add(new JLabel("第一个账号请选择 ADMIN"), spanning(row));
            page.add(form, BorderLayout.CENTER);

            JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
            actions.add(cancel);
            actions.add(create);
            page.add(actions, BorderLayout.SOUTH);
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
                showProblem(issue);
                pack();
                return;
            }
            answer = new Answer(name, secret, (Role) role.getSelectedItem());
            setVisible(false);
        }

        private void showProblem(String text) {
            problem.setText(text == null ? "" : text);
            problem.setVisible(!problem.getText().isEmpty());
        }

        /** A constraint for a message row that uses the full width of the form. */
        private static GridBagConstraints spanning(int row) {
            GridBagConstraints constraints = UiSupport.fieldConstraints(row);
            constraints.gridx = 0;
            constraints.gridwidth = 2;
            return constraints;
        }
    }
}
