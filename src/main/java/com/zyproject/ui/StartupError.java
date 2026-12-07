package com.zyproject.ui;

/** Reports a startup failure, which happens before any application window exists. */
public final class StartupError {
    private static final String CHECK_CONFIGURATION = "数据库出了问题，请检查数据库配置（BLOG_DB_URL、"
            + "BLOG_DB_USER、BLOG_DB_PASSWORD）。";
    private static final String UNEXPECTED = "程序遇到了没有预料到的问题，下面是它报告的信息。";

    private StartupError() {
    }

    public static void show(Throwable failure) {
        Dialogs.tell(null, Dialogs.Mood.PROBLEM, Icons.alert(), "无法启动应用", message(failure));
    }

    /** Reports another startup task that failed, such as creating the first account, from any thread. */
    public static void showAndWait(String whatFailed, Throwable failure) {
        UiSupport.onEventQueue(() -> Dialogs.tell(null, Dialogs.Mood.PROBLEM, Icons.alert(),
                "JavaSwing Blog · " + whatFailed, message(failure)));
    }

    /**
     * What the window says under its title: what to do when that is known, and then what was reported.
     * The public site prints the same text when it cannot start.
     */
    public static String message(Throwable failure) {
        String advice = UiSupport.explain(failure);
        // The configuration is worth checking only when it was the database that failed.
        String whatToDo = advice != null ? advice
                : UiSupport.isDatabaseFailure(failure) ? CHECK_CONFIGURATION : UNEXPECTED;
        return whatToDo + "\n\n" + UiSupport.rootMessage(failure);
    }
}
