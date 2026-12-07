package com.zyproject.ui;

import com.zyproject.domain.User;
import com.zyproject.service.AuthService;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.util.Arrays;
import java.util.function.Consumer;

/**
 * Login window that keeps password handling and database work off the event dispatch thread.
 * What is wrong is said beside the form, so nobody has to close a message box to fix it.
 */
public final class LoginFrame extends JFrame {
    private static final int BRAND_WIDTH = 380;
    private static final int FORM_WIDTH = 500;
    private static final int HEIGHT = 540;

    private final AuthService authService;
    private final Consumer<User> onLogin;
    // Each field is named by the caption above it, so neither repeats the name as a placeholder.
    private final JTextField username = Kit.field(null);
    private final JPasswordField password = Kit.secret(null);
    private final ProblemLabel problem = new ProblemLabel();
    private final JButton login = Kit.tall(Kit.primary(Icons.login(), "登录"));

    public LoginFrame(AuthService authService, Consumer<User> onLogin) {
        this.authService = authService;
        this.onLogin = onLogin;
        setTitle("登录 · JavaSwing Blog");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setIconImages(BrandMark.images());
        setResizable(false);
        setContentPane(buildContent());
        getRootPane().setDefaultButton(login);
        pack();
        setLocationRelativeTo(null);
        SwingUtilities.invokeLater(() -> username.requestFocusInWindow());
    }

    private JPanel buildContent() {
        UiTheme.Palette theme = UiTheme.get();
        JPanel page = new JPanel(new BorderLayout(0, 0));
        page.setBackground(theme.surface());
        page.add(new BrandPanel(), BorderLayout.WEST);

        // The line of a complaint keeps its height, so that the fields stay where they are when one is reported.
        problem.reserve();
        JLabel footnote = Kit.text("还没有账号？请联系管理员创建。", Font.PLAIN, 13, theme.secondary());
        footnote.setAlignmentX(Component.CENTER_ALIGNMENT);
        JPanel form = Kit.stack(
                Kit.text("欢迎回来", Font.BOLD, 26, theme.text()),
                Kit.gap(8),
                Kit.meta("登录后阅读文章、发表评论；作者还可以写作。"),
                Kit.gap(16),
                problem,
                Kit.gap(12),
                Kit.fieldRow("用户名", username),
                Kit.gap(16),
                Kit.fieldRow("密码", password),
                Kit.gap(24),
                login,
                Kit.gap(20),
                footnote);
        JPanel side = Kit.centered(form, 0, 80, 0, 80);
        side.setPreferredSize(new Dimension(UiTheme.px(FORM_WIDTH), UiTheme.px(HEIGHT)));
        side.setBackground(theme.surface());
        side.setOpaque(true);
        page.add(side, BorderLayout.CENTER);

        login.addActionListener(event -> authenticate());
        DocumentListener clearing = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                clear();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                clear();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                clear();
            }
        };
        username.getDocument().addDocumentListener(clearing);
        password.getDocument().addDocumentListener(clearing);
        return page;
    }

    private void authenticate() {
        String name = username.getText().trim();
        char[] secret = password.getPassword();
        if (name.isBlank() || secret.length == 0) {
            Arrays.fill(secret, '\0');
            complain(name.isBlank() ? username : password, name.isBlank() ? "请输入用户名" : "请输入密码");
            return;
        }
        login.setEnabled(false);
        login.setText("正在登录…");
        UiSupport.runAsync(this, "无法登录", () -> authService.login(name, secret), result -> {
            if (result.isEmpty()) {
                password.setText("");
                complain(password, "用户名或密码错误");
                return;
            }
            dispose();
            onLogin.accept(result.get());
        }, () -> {
            Arrays.fill(secret, '\0');
            login.setEnabled(true);
            login.setText("登录");
        });
    }

    /** Points at the field to fix and explains why on the line above the fields. */
    private void complain(JComponent field, String message) {
        field.putClientProperty("JComponent.outline", "error");
        problem.report(message);
        field.requestFocusInWindow();
    }

    /** The complaint no longer applies once something is typed. */
    private void clear() {
        username.putClientProperty("JComponent.outline", null);
        password.putClientProperty("JComponent.outline", null);
        problem.report(null);
    }

    /**
     * The left side: the application's mark and name at the top on its color, a line about it at the bottom, and
     * rings fading out behind both.
     */
    private static final class BrandPanel extends JPanel {
        BrandPanel() {
            setLayout(new BorderLayout());
            setBorder(UiTheme.pad(48, 48, 48, 48));
            setPreferredSize(new Dimension(UiTheme.px(BRAND_WIDTH), UiTheme.px(HEIGHT)));

            add(Kit.stack(new JLabel(BrandMark.icon(64)), Kit.gap(20),
                    Kit.text("JavaSwing Blog", Font.BOLD, 22, Color.WHITE)), BorderLayout.NORTH);

            WrappedLabel tagline = new WrappedLabel("写作、阅读与评论，都在一个安静的桌面窗口里。",
                    UiTheme.font(Font.PLAIN, 17));
            tagline.setForeground(new Color(255, 255, 255, 215));
            add(tagline, BorderLayout.SOUTH);
        }

        @Override
        protected void paintComponent(Graphics g) {
            int height = getHeight();
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setPaint(new GradientPaint(0, 0, new Color(0x5B73F2), 0, height, new Color(0x2E45BC)));
                g2.fillRect(0, 0, getWidth(), height);

                g2.setColor(new Color(255, 255, 255, 40));
                g2.setStroke(new BasicStroke(UiTheme.px(1f)));
                double x = getWidth() - UiTheme.px(20);
                double y = height - UiTheme.px(10);
                for (int radius : new int[]{130, 200, 270, 340}) {
                    double edge = UiTheme.px(radius);
                    g2.draw(new Ellipse2D.Double(x - edge, y - edge, edge * 2, edge * 2));
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
