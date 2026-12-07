package com.zyproject.ui;

import javax.swing.JOptionPane;

/** Reports a startup failure, which happens before any application window exists. */
public final class StartupError {
    private static final String CHECK_CONFIGURATION =
            "，请检查数据库配置（BLOG_DB_URL、BLOG_DB_USER、BLOG_DB_PASSWORD）。\n\n";

    private StartupError() {
    }

    public static void show(Throwable failure) {
        show("JavaSwing Blog 启动失败", "无法启动应用", failure);
    }

    /** Reports another startup task that failed, such as creating the first account, from any thread. */
    public static void showAndWait(String whatFailed, Throwable failure) {
        UiSupport.onEventQueue(() -> show("JavaSwing Blog · " + whatFailed, whatFailed, failure));
    }

    private static void show(String title, String whatFailed, Throwable failure) {
        JOptionPane.showMessageDialog(null, whatFailed + CHECK_CONFIGURATION + UiSupport.rootMessage(failure),
                title, JOptionPane.ERROR_MESSAGE);
    }
}
