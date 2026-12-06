package com.zyproject.ui;

import javax.swing.JOptionPane;

/** Reports a startup failure, which happens before any application window exists. */
public final class StartupError {
    private StartupError() {
    }

    public static void show(Throwable failure) {
        JOptionPane.showMessageDialog(null,
                "无法启动应用，请检查数据库配置（BLOG_DB_URL、BLOG_DB_USER、BLOG_DB_PASSWORD）。\n\n"
                        + UiSupport.rootMessage(failure),
                "JavaSwing Blog 启动失败", JOptionPane.ERROR_MESSAGE);
    }
}
