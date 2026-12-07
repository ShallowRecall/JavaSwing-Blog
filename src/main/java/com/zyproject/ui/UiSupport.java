package com.zyproject.ui;

import com.formdev.flatlaf.util.UIScale;
import com.zyproject.domain.ArticleStatus;
import com.zyproject.domain.ReviewDecision;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;

import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.sql.SQLException;
import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.InvocationTargetException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class UiSupport {
    static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private UiSupport() {
    }

    /**
     * The width a component is about to be laid out in: that of its parent once the parent has been laid out.
     * Components that wrap their text need a width to report their height before their own bounds are known.
     */
    static int widthOf(Container parent, int fallback) {
        return parent != null && parent.getWidth() > 0 ? parent.getWidth() : UIScale.scale(fallback);
    }

    static String statusLabel(ArticleStatus status) {
        return switch (status) {
            case DRAFT -> "草稿";
            case PENDING_REVIEW -> "待审核";
            case PUBLISHED -> "已发布";
            case OFFLINE -> "已下线";
        };
    }

    static String decisionLabel(ReviewDecision decision) {
        return switch (decision) {
            case SUBMITTED -> "已提交";
            case APPROVED -> "已通过";
            case REJECTED -> "已驳回";
            case OFFLINE -> "已下线";
        };
    }

    static String roleLabel(Role role) {
        return switch (role) {
            case ADMIN -> "管理员";
            case AUTHOR -> "作者";
            case READER -> "读者";
        };
    }

    /** The label of the strongest role the user holds. */
    static String roleLabel(User user) {
        if (user.hasRole(Role.ADMIN)) {
            return roleLabel(Role.ADMIN);
        }
        if (user.hasRole(Role.AUTHOR)) {
            return roleLabel(Role.AUTHOR);
        }
        return roleLabel(Role.READER);
    }

    /** Escapes user-written text for a component that renders HTML and keeps its line breaks. */
    static String html(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
    }

    /** The deepest message in the cause chain, which is where service rules and SQL errors are reported. */
    static String rootMessage(Throwable failure) {
        String message = failure.getMessage();
        Throwable cause = failure.getCause();
        for (int depth = 0; cause != null && depth < 10; depth++) {
            if (cause.getMessage() != null) {
                message = cause.getMessage();
            }
            cause = cause.getCause();
        }
        return message == null ? failure.getClass().getSimpleName() : message;
    }

    /**
     * What a failure means and what to do about it, for the causes a person can set right; null for any other.
     * The words the driver and the pool use are looked for at every depth, since each wraps the one below it.
     * What is said precisely is looked for through the whole chain before what covers more: a login that is
     * refused for the way it is made reports a broken connection as well, and only the first can be set right.
     */
    static String explain(Throwable failure) {
        boolean unreachable = false;
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < 10; depth++, cause = cause.getCause()) {
            String message = cause.getMessage() == null ? "" : cause.getMessage();
            String state = cause instanceof SQLException sql ? sql.getSQLState() : null;
            if (message.contains("Access denied for user") || "28000".equals(state)) {
                return "数据库拒绝了连接，用户名或密码不对。请检查 BLOG_DB_USER 和 BLOG_DB_PASSWORD。";
            }
            if (message.contains("Unknown database")) {
                return "配置里的数据库不存在。请检查 BLOG_DB_URL 里的库名。";
            }
            if (message.contains("Public Key Retrieval is not allowed")) {
                return "MySQL 拒绝了这种登录方式。BLOG_DB_URL 里需要加上 allowPublicKeyRetrieval=true。";
            }
            if (cause instanceof UnknownHostException) {
                return "找不到数据库的主机。请检查 BLOG_DB_URL 里的主机名。";
            }
            if (message.contains("Duplicate entry") && message.contains("uq_users_username")) {
                return "这个用户名已经有人用了，请换一个。";
            }
            if (message.contains("Migrations have failed validation")) {
                return "数据库的迁移记录和程序对不上：库里有程序不认识的迁移，或者迁移文件被改过。";
            }
            unreachable |= cause instanceof ConnectException || (state != null && state.startsWith("08"))
                    || message.contains("Connection refused");
            if (message.contains("Connection is not available")) {
                return "数据库没有及时回应。MySQL 可能已经停止，或者正忙；稍等再试一次，不行就重启应用。";
            }
        }
        return unreachable ? "连不上数据库。MySQL 可能没有启动，或者地址、端口不对；启动方法见 README 的"
                + "「Local Database」，地址由 BLOG_DB_URL 决定。" : null;
    }

    /** Whether a database driver is anywhere in what went wrong, since only then can its configuration be at fault. */
    static boolean isDatabaseFailure(Throwable failure) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < 10; depth++, cause = cause.getCause()) {
            if (cause instanceof SQLException) {
                return true;
            }
        }
        return false;
    }

    /** Says what failed, and first what it is and what to do about it when that is one a person can set right. */
    static void showError(Component owner, String title, Throwable failure) {
        String advice = explain(failure);
        Dialogs.tell(owner, Dialogs.Mood.PROBLEM, Icons.alert(), title, advice == null
                ? rootMessage(failure) : advice + "\n\n" + rootMessage(failure));
    }

    /** Runs work on the event dispatch thread and rethrows what it fails with on the calling thread. */
    static void onEventQueue(Runnable work) {
        try {
            SwingUtilities.invokeAndWait(work);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(cause);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Runs work off the event dispatch thread; onSettled runs on that thread after success or failure. */
    static <T> void runAsync(Component owner, String errorTitle, Supplier<T> work, Consumer<T> onSuccess,
                             Runnable onSettled) {
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() {
                return work.get();
            }

            @Override
            protected void done() {
                onSettled.run();
                try {
                    onSuccess.accept(get());
                } catch (Exception failure) {
                    showError(owner, errorTitle, failure);
                }
            }
        }.execute();
    }
}
