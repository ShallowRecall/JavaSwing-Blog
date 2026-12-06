package com.zyproject.ui;

import com.zyproject.domain.User;
import com.zyproject.service.AuthService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.util.Arrays;
import java.util.function.Consumer;

/** Login window that keeps password handling and database work off the event dispatch thread. */
public final class LoginFrame extends JFrame {
    private final AuthService authService;
    private final Consumer<User> onLogin;
    private final JTextField username = new JTextField(16);
    private final JPasswordField password = new JPasswordField(16);
    private final JButton login = UiSupport.button("登录");

    public LoginFrame(AuthService authService, Consumer<User> onLogin) {
        this.authService = authService;
        this.onLogin = onLogin;
        setTitle("JavaSwing Blog · 登录");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(440, 300));
        setLocationByPlatform(true);
        setContentPane(buildContent());
        getRootPane().setDefaultButton(login);
    }

    private JPanel buildContent() {
        JPanel page = new JPanel(new BorderLayout(0, 16));
        page.setBorder(BorderFactory.createEmptyBorder(28, 38, 28, 38));
        JPanel header = new JPanel(new BorderLayout(0, 5));
        header.add(new JLabel("欢迎回来"), BorderLayout.NORTH);
        header.add(new JLabel("登录后阅读文章、发表评论；作者和管理员还可以写作与审核"), BorderLayout.CENTER);
        page.add(header, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.add(new JLabel("用户名"), UiSupport.labelConstraints(0));
        form.add(username, UiSupport.fieldConstraints(0));
        form.add(new JLabel("密码"), UiSupport.labelConstraints(1));
        form.add(password, UiSupport.fieldConstraints(1));
        page.add(form, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        login.addActionListener(event -> authenticate());
        actions.add(login);
        page.add(actions, BorderLayout.SOUTH);
        return page;
    }

    private void authenticate() {
        String name = username.getText().trim();
        char[] secret = password.getPassword();
        if (name.isBlank() || secret.length == 0) {
            JOptionPane.showMessageDialog(this, "请输入用户名和密码", "登录失败", JOptionPane.WARNING_MESSAGE);
            return;
        }
        login.setEnabled(false);
        UiSupport.runAsync(this, "无法登录", () -> authService.login(name, secret), result -> {
            if (result.isEmpty()) {
                JOptionPane.showMessageDialog(this, "用户名或密码错误", "登录失败", JOptionPane.ERROR_MESSAGE);
                password.setText("");
                password.requestFocusInWindow();
                return;
            }
            dispose();
            onLogin.accept(result.get());
        }, () -> {
            Arrays.fill(secret, '\0');
            login.setEnabled(true);
        });
    }
}
